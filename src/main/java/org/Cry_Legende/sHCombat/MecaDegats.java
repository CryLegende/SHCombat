package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * Dégâts des coups à l'ancienne. Le coup du jeu est défait étape par étape (enchantements, critique, recharge,
 * potions), chaque mécanique change sa part (dégâts de l'outil, tranchant, force, faiblesse, critique), puis le coup
 * est refait dans l'ordre du jeu. Pendant l'invulnérabilité qui suit un coup, seul l'écart avec le coup précédent
 * passe ; ce coup précédent est gardé ici et remis à 0 côté jeu au tick suivant, pour que même un coup plus faible soit
 * vu. Suivent le bouclier (blocage partiel), l'armure à l'ancienne et l'usure de l'armure.
 * <p>
 * Tout l'état est dans des tables concurrentes : les coups arrivent en même temps sur plusieurs fils de région.
 */
@SuppressWarnings("deprecation")
final class MecaDegats implements Listener {

    /** Dégâts de base du jeu de chaque outil (attribut du joueur compris). */
    private static final Map<Material, Float> DEGATS_JEU = degatsJeu();
    /** Épées, haches, pioches, pelles, houes, trident et masse. */
    private static final Set<Material> ARMES = armes();
    /** Bonus de la faiblesse rendu par le module quand le jeu ne garde pas le niveau 0 d'une potion. */
    static final NamespacedKey CLE_FAIBLESSE = NamespacedKey.minecraft("5cf9f56c-7b95-4d39-9e1f-7c0b4c84f26c");
    private static final double BONUS_FAIBLESSE = 4.0;
    /** Le jeu ramène-t-il à 0 un niveau d'effet négatif (faiblesse « niveau 0 » des potions anciennes) ? */
    static final boolean FAIBLESSE_RAMENEE = faiblesseRamenee();
    private static final Field FONCTIONS = fonctions();

    private final SHCombat plugin;

    private record Retenu(double degats, long sequence, long expire) {
    }

    private record Attente(double degats, long sequence) {
    }

    private record Pieces(List<ItemStack> pieces, int tick) {
    }

    /** Dernier coup accepté par entité, pour l'écart pendant l'invulnérabilité. */
    private final Map<UUID, Retenu> retenus = new ConcurrentHashMap<>();
    /** Coups en cours de traitement (de LOWEST à MONITOR, même fil). */
    private final Map<EntityDamageEvent, Attente> enAttente = new ConcurrentHashMap<>();
    /** Coups d'un projectile à 0.0001 (recul seul) : le bouclier ne les réduit pas. */
    private final Set<EntityDamageEvent> egratignures = ConcurrentHashMap.newKeySet();
    private final AtomicLong sequence = new AtomicLong();
    /** Armure d'un joueur dont le coup a été entièrement bloqué au bouclier, ce tick : pas d'usure. */
    private final Map<UUID, Pieces> bloques = new ConcurrentHashMap<>();
    /** Armure d'un joueur touché par une explosion ce tick : usure du jeu. */
    private final Map<UUID, Pieces> explosions = new ConcurrentHashMap<>();
    private volatile boolean avertiBouclier;

    MecaDegats(SHCombat plugin) {
        this.plugin = plugin;
    }

    private Mecaniques mec() {
        return this.plugin.mecaniques();
    }

    private static int tick() {
        return Bukkit.getCurrentTick();
    }

    // ---- Coups : un seul passage en LOWEST, dans l'ordre des mécaniques ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void degats(EntityDamageEvent event) {
        Mecaniques mec = mec();
        if (!mec.actif) {
            return;
        }
        Entity cible = event.getEntity();
        EntityDamageByEntityEvent coup = event instanceof EntityDamageByEntityEvent e ? e : null;

        // 1. boule de neige, œuf, perle : un coup minuscule, pour le recul
        if (coup != null && !event.isCancelled()) {
            projectile(mec, coup);
        }
        // 2. balayage de l'épée coupé
        if (coup != null && event.getCause() == DamageCause.ENTITY_SWEEP_ATTACK && coup.getDamager() instanceof Player) {
            Regles r = mec.regles(coup.getDamager(), cible);
            if (r != null && r.balayageCoupe) {
                event.setCancelled(true);
            }
        }
        // 3. le coup refait à l'ancienne
        Regles regles = mec.regles(cible);
        if (!event.isCancelled() && regles != null && regles.calculDegats && !Mecaniques.horsLigne(cible)) {
            if (coup == null) {
                autreDegat(event);
            } else {
                coup(mec, coup);
            }
        }
        // 4. bouclier
        if (coup != null && cible instanceof Player joueur && joueur.isOnline()) {
            Regles r = mec.regles(joueur);
            if (r != null && r.bouclier) {
                bouclier(coup, joueur, r);
            }
        }
        // 5. armure
        if (!event.isCancelled() && cible instanceof LivingEntity vivant && !Mecaniques.horsLigne(cible)) {
            Regles r = mec.regles(vivant);
            if (r != null && r.armure) {
                Map<DamageModifier, Double> mods = new EnumMap<>(DamageModifier.class);
                for (DamageModifier m : DamageModifier.values()) {
                    if (event.isApplicable(m)) {
                        mods.put(m, event.getDamage(m));
                    }
                }
                Armure.calculer(vivant, mods, event, r.armureHasard);
                mods.forEach(event::setDamage);
            }
        }
    }

    private void projectile(Mecaniques mec, EntityDamageByEntityEvent e) {
        EntityType type = e.getDamager().getType();
        if (type != EntityType.SNOWBALL && type != EntityType.EGG && type != EntityType.ENDER_PEARL) {
            return;
        }
        Regles r = mec.regles(e.getDamager(), e.getEntity());
        if (r == null || !r.projectiles || e.getDamage() != 0.0) {
            return;
        }
        Double degats = r.degatsProjectile(type);
        if (degats == null) {
            return;
        }
        e.setDamage(degats);
        if (degats == 0.0001) {
            this.egratignures.add(e);
        }
        if (e.isApplicable(DamageModifier.ABSORPTION)) {
            e.setDamage(DamageModifier.ABSORPTION, 0);
        }
    }

    /** Dégât sans attaquant (chute, feu, cactus…) : seulement l'écart pendant l'invulnérabilité. */
    private void autreDegat(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity vivant)) {
            return;
        }
        remettreDernier(vivant);
        double avant = event.getDamage();
        double degats = ecart(vivant, event, avant);
        if (degats < 0) {
            degats = 0;
        }
        if (degats != avant) {
            event.setDamage(degats);
        }
    }

    private void coup(Mecaniques mec, EntityDamageByEntityEvent event) {
        Entity attaquant = event.getDamager();
        Entity cible = event.getEntity();
        if (!(attaquant instanceof LivingEntity vivant)) {
            // projectile : rien à refaire côté attaque
            if (cible instanceof LivingEntity c) {
                remettreDernier(c);
            }
            return;
        }
        boolean humain = attaquant instanceof HumanEntity;
        float recharge = humain ? ((HumanEntity) attaquant).getAttackCooldown() : 1.0f;
        boolean balayage = event.getCause() == DamageCause.ENTITY_SWEEP_ATTACK;

        double brut = event.getDamage();
        if (cible instanceof LivingEntity c && (float) c.getNoDamageTicks() > (float) c.getMaximumNoDamageTicks() / 2.0F) {
            brut += c.getLastDamage();
        }
        EntityEquipment equipement = vivant.getEquipment();
        ItemStack arme = equipement == null ? null : equipement.getItemInMainHand();
        if (arme == null) {
            arme = new ItemStack(Material.AIR);
        }

        double base;
        double tranchant = 0;
        int niveauTranchant = 0;
        double critique = 1;
        boolean critique18 = false;
        int niveauForce = 0;
        double modifForce = 0;
        boolean faiblesse = false;
        int niveauFaiblesse = 0;
        double modifFaiblesse = 0;
        if (balayage) {
            base = brut;
        } else {
            niveauTranchant = arme.getEnchantmentLevel(Enchantment.SHARPNESS);
            tranchant = tranchantNouveau(niveauTranchant);
            if (humain) {
                tranchant *= recharge;
            }
            double temp = brut - tranchant;
            if (attaquant instanceof Player p && critique18(p)) {
                critique18 = true;
                if (recharge > 0.9F && !p.isSprinting()) {
                    critique = mec.critiqueServeur(p.getWorld());
                    if (!Double.isFinite(critique) || critique <= 0) {
                        if (cible instanceof LivingEntity c) {
                            remettreDernier(c);
                        }
                        return;
                    }
                    temp /= critique;
                }
            }
            if (humain) {
                temp /= 0.2F + recharge * recharge * 0.8F;
            }
            PotionEffect force = vivant.getPotionEffect(PotionEffectType.STRENGTH);
            niveauForce = force == null ? 0 : force.getAmplifier() + 1;
            modifForce = niveauForce > 0 ? 3 : 0;
            PotionEffect faible = vivant.getPotionEffect(PotionEffectType.WEAKNESS);
            if (faible != null && faible.getAmplifier() >= -1) {
                faiblesse = true;
                niveauFaiblesse = Math.min(faible.getAmplifier() + 1, 1);
            }
            modifFaiblesse = niveauFaiblesse * -4;
            boolean compensee = aBonusFaiblesse(vivant);
            base = temp - (compensee ? 0 : modifFaiblesse) - (modifForce * niveauForce);
        }

        if (cible instanceof LivingEntity c) {
            remettreDernier(c);
        }

        boolean forceMult = false;
        boolean forceAdd = true;
        boolean faiblesseMult = false;
        if (!balayage) {
            // dégâts de l'outil et tranchant (règles de l'attaquant)
            Regles ro = mec.regles(attaquant);
            if (ro != null && ro.outils && event.getCause() != DamageCause.THORNS && ARMES.contains(arme.getType())) {
                double voulu = ro.degatsOutil(arme.getType());
                if (voulu > 0) {
                    Float attendu = DEGATS_JEU.get(arme.getType());
                    boolean garde = true;
                    if (humain) {
                        double ajuste = voulu;
                        if (attendu != null) {
                            double diff = base - attendu;
                            if (arme.getType() == Material.MACE) {
                                ajuste += diff;
                            } else if (Math.abs(diff) > 0.0001) {
                                if (Math.abs(brut - attendu) > 0.0001 || brut <= 0) {
                                    garde = false;
                                } else {
                                    ajuste *= base / brut;
                                }
                            }
                        }
                        if (garde) {
                            base = ajuste;
                        }
                    } else if (attendu != null) {
                        base = base + (voulu - attendu);
                    } else {
                        garde = false;
                    }
                    if (garde) {
                        tranchant = ro.tranchantAncien ? tranchantAncien(niveauTranchant) : tranchantNouveau(niveauTranchant);
                    }
                }
            }
            Regles rc = mec.regles(attaquant, cible);
            if (rc != null && rc.potions) {
                if (faiblesse) {
                    faiblesseMult = rc.faiblesseMultiplicateur;
                    modifFaiblesse = rc.faiblesseModificateur;
                    niveauFaiblesse = 1;
                }
                if (modifForce > 0) {
                    forceMult = rc.forceMultiplicateur;
                    forceAdd = rc.forceAddition;
                    modifForce = rc.forceModificateur;
                }
            }
            if (rc != null && rc.critiques) {
                boolean estCritique = critique18 || (attaquant instanceof HumanEntity h && critique18(h));
                if (estCritique) {
                    critique = rc.critMultiplicateur;
                }
            }
        }

        double degats = base;
        if (!balayage) {
            double faibl = modifFaiblesse * niveauFaiblesse;
            double ajoutFaiblesse = faiblesseMult ? degats * faibl : faibl;
            double forc = modifForce * niveauForce;
            if (!forceMult) {
                degats += forc;
            } else if (forceAdd) {
                degats *= forc + 1;
            } else {
                degats *= forc;
            }
            degats += ajoutFaiblesse;
            if (humain) {
                degats *= 0.2F + recharge * recharge * 0.8F;
            }
            degats *= critique;
            double enchantements = tranchant;
            if (humain) {
                enchantements *= recharge;
            }
            degats += enchantements;
        }
        if (cible instanceof LivingEntity c) {
            degats = ecart(c, event, degats);
        }
        if (degats < 0) {
            degats = 0;
        }
        event.setDamage(degats);
    }

    private static double tranchantNouveau(int niveau) {
        return niveau >= 1 ? 1 + (niveau - 1) * 0.5 : 0;
    }

    private static double tranchantAncien(int niveau) {
        return niveau >= 1 ? niveau * 1.25 : 0;
    }

    /** Coup critique comme avant 1.9 : en chute, en l'air, ni à une échelle, ni dans l'eau, ni aveuglé, ni monté. */
    static boolean critique18(HumanEntity h) {
        return h.getFallDistance() > 0.0F && !h.isOnGround() && !h.isClimbing() && !h.isInWater()
                && !h.hasPotionEffect(PotionEffectType.BLINDNESS) && !h.isInsideVehicle();
    }

    // ---- Invulnérabilité : écart avec le coup précédent ----

    private Double dernier(LivingEntity c) {
        Retenu r = this.retenus.get(c.getUniqueId());
        if (r == null) {
            return null;
        }
        if (r.expire <= tick()) {
            this.retenus.remove(c.getUniqueId(), r);
            return null;
        }
        return r.degats;
    }

    private long expiration(LivingEntity c, Retenu existant) {
        long candidat = tick() + (long) Math.max(20, c.getMaximumNoDamageTicks());
        return existant == null ? candidat : Math.max(existant.expire, candidat);
    }

    private void remettreDernier(LivingEntity c) {
        Double d = dernier(c);
        if (d == null) {
            return;
        }
        c.setLastDamage(d);
        this.retenus.compute(c.getUniqueId(), (id, r) -> new Retenu(d, r == null ? -1 : r.sequence, expiration(c, r)));
    }

    private double ecart(LivingEntity c, EntityDamageEvent event, double degats) {
        if (Armure.etiquette(Armure.type(event), "bypasses_cooldown", false)) {
            return degats;
        }
        double nouveauDernier = Math.max(0, degats);
        if ((float) c.getNoDamageTicks() > (float) c.getMaximumNoDamageTicks() / 2.0F) {
            Double garde = dernier(c);
            double precedent = garde != null ? garde : c.getLastDamage();
            if (degats <= precedent) {
                event.setDamage(0);
                event.setCancelled(true);
                this.retenus.compute(c.getUniqueId(), (id, r) -> new Retenu(precedent, r == null ? -1 : r.sequence, expiration(c, r)));
                return 0;
            }
            degats -= precedent;
        }
        this.enAttente.put(event, new Attente(nouveauDernier, this.sequence.incrementAndGet()));
        return degats;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void apres(EntityDamageEvent event) {
        if (!this.egratignures.isEmpty()) {
            this.egratignures.remove(event);
        }
        Attente attente = this.enAttente.isEmpty() ? null : this.enAttente.remove(event);
        Entity cible = event.getEntity();
        if (!(cible instanceof LivingEntity c)) {
            return;
        }
        if (attente != null && !event.isCancelled()) {
            this.retenus.compute(c.getUniqueId(), (id, r) -> r == null || attente.sequence > r.sequence
                    ? new Retenu(attente.degats, attente.sequence, expiration(c, r)) : r);
        }
        if (event instanceof EntityDamageByEntityEvent) {
            if (this.retenus.containsKey(c.getUniqueId())) {
                c.getScheduler().runDelayed(this.plugin, t -> c.setLastDamage(0), null, 1L);
            }
        } else if (!event.isCancelled()) {
            if ((float) c.getNoDamageTicks() > (float) c.getMaximumNoDamageTicks() / 2.0F
                    && this.retenus.containsKey(c.getUniqueId())) {
                return;
            }
            this.retenus.remove(c.getUniqueId());
        }
    }

    /** Ménage des coups retenus expirés (tâche de chaque seconde). */
    void menage() {
        int t = tick();
        this.retenus.values().removeIf(r -> r.expire <= t);
        this.bloques.values().removeIf(p -> p.tick != t);
        this.explosions.values().removeIf(p -> p.tick != t);
    }

    void oublier(UUID id) {
        this.bloques.remove(id);
        this.explosions.remove(id);
    }

    void vider() {
        this.retenus.clear();
        this.enAttente.clear();
        this.egratignures.clear();
        this.bloques.clear();
        this.explosions.clear();
    }

    // ---- Bouclier : blocage partiel ----

    private void bouclier(EntityDamageByEntityEvent e, Player joueur, Regles r) {
        double base = e.getDamage(DamageModifier.BASE) + e.getDamage(DamageModifier.HARD_HAT);
        double blocage = e.getDamage(DamageModifier.BLOCKING);
        if (!(base > 0 && blocage < 0)) {
            return;
        }
        double reduction = 0;
        boolean egratignure = this.egratignures.contains(e) && (base == 0.0001 || base == (double) 0.0001f);
        if (!egratignure) {
            boolean projectile = Armure.etiquette(Armure.type(e), "is_projectile", e.getCause() == DamageCause.PROJECTILE);
            int montant = projectile ? r.bouclierProjectilesMontant : r.bouclierCoupsMontant;
            int pourcent = projectile ? r.bouclierProjectilesPourcent : r.bouclierCoupsPourcent;
            reduction = (base - montant) * (pourcent / 100.0);
        }
        if (!remplacerBlocage(e, -reduction)) {
            if (!this.avertiBouclier) {
                this.avertiBouclier = true;
                this.plugin.getLogger().warning("Bouclier : défenses du serveur impossibles à recalculer, blocage du jeu gardé.");
            }
            return;
        }
        if (base - reduction <= 0) {
            this.bloques.put(joueur.getUniqueId(), new Pieces(pieces(joueur), tick()));
        }
    }

    /**
     * Change le blocage et recalcule les défenses qui suivent avec les fonctions du serveur (le jeu ne les recalcule
     * pas seul après un changement de BLOCKING). Les changements faits par d'autres plugins sont gardés.
     */
    @SuppressWarnings("unchecked")
    private static boolean remplacerBlocage(EntityDamageEvent e, double blocage) {
        if (!e.isApplicable(DamageModifier.BLOCKING) || !Double.isFinite(blocage) || FONCTIONS == null) {
            return false;
        }
        Map<DamageModifier, Double> nouveaux = new EnumMap<>(DamageModifier.class);
        try {
            Map<DamageModifier, ? extends Function<? super Double, Double>> fonctions =
                    (Map<DamageModifier, ? extends Function<? super Double, Double>>) FONCTIONS.get(e);
            double ancienReste = 0;
            double nouveauReste = 0;
            boolean apres = false;
            for (DamageModifier m : DamageModifier.values()) {
                if (!e.isApplicable(m)) {
                    continue;
                }
                double ancien = e.getDamage(m);
                double valeur;
                if (m == DamageModifier.BLOCKING) {
                    valeur = blocage;
                } else if (apres) {
                    Function<? super Double, Double> f = fonctions.get(m);
                    if (f == null) {
                        return false;
                    }
                    valeur = ancien + f.apply(nouveauReste) - f.apply(ancienReste);
                } else {
                    valeur = ancien;
                }
                if (!Double.isFinite(valeur)) {
                    return false;
                }
                nouveaux.put(m, valeur);
                ancienReste += ancien;
                nouveauReste += valeur;
                if (m == DamageModifier.BLOCKING) {
                    apres = true;
                }
            }
        } catch (IllegalAccessException | RuntimeException ex) {
            return false;
        }
        nouveaux.forEach(e::setDamage);
        return true;
    }

    private static Field fonctions() {
        try {
            Field f = EntityDamageEvent.class.getDeclaredField("modifierFunctions");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    // ---- Trident lancé ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void tridentLance(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Trident trident)) {
            return;
        }
        Mecaniques mec = mec();
        ProjectileSource tireur = trident.getShooter();
        Regles r = tireur instanceof HumanEntity h ? mec.regles(h) : mec.regles(trident);
        if (r != null && r.outils && r.tridentLance > 0) {
            event.setDamage(r.tridentLance);
        }
    }

    // ---- Usure de l'armure et armure épargnée par un blocage total ----

    @EventHandler(priority = EventPriority.LOWEST)
    public void usure(PlayerItemDamageEvent e) {
        Player joueur = e.getPlayer();
        if (!joueur.isOnline()) {
            return;
        }
        Regles r = mec().regles(joueur);
        if (r == null) {
            return;
        }
        ItemStack objet = e.getItem();
        UUID id = joueur.getUniqueId();
        if (r.bouclier && retirerPiece(this.bloques, id, objet)) {
            e.setCancelled(true);
        }
        if (!r.usure) {
            return;
        }
        Material type = objet.getType();
        boolean portee = false;
        for (ItemStack piece : joueur.getInventory().getArmorContents()) {
            if (piece != null && piece.getType() == type && type != Material.ELYTRA) {
                portee = true;
                break;
            }
        }
        if (!portee) {
            return;
        }
        if (this.explosions.containsKey(id) && retirerPiece(this.explosions, id, objet)) {
            return;
        }
        int usure = r.usureValeur;
        int chance = 60 + (40 / (objet.getEnchantmentLevel(Enchantment.UNBREAKING) + 1));
        if (ThreadLocalRandom.current().nextInt(100) >= chance) {
            usure = 0;
        }
        e.setDamage(usure);
    }

    /** Retire de la liste du joueur (si elle date de ce tick) les pièces égales à {@code objet} ; vrai s'il y en avait. */
    private static boolean retirerPiece(Map<UUID, Pieces> table, UUID id, ItemStack objet) {
        Pieces p = table.get(id);
        if (p == null) {
            return false;
        }
        if (p.tick != tick()) {
            table.remove(id, p);
            return false;
        }
        synchronized (p) {
            return p.pieces.removeIf(piece -> piece.equals(objet));
        }
    }

    private static List<ItemStack> pieces(Player joueur) {
        List<ItemStack> liste = new ArrayList<>(4);
        for (ItemStack piece : joueur.getInventory().getArmorContents()) {
            if (piece != null) {
                liste.add(piece);
            }
        }
        return liste;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void explosion(EntityDamageEvent e) {
        if (e.isCancelled() || !(e.getEntity() instanceof Player joueur)) {
            return;
        }
        DamageCause cause = e.getCause();
        if (cause != DamageCause.BLOCK_EXPLOSION && cause != DamageCause.ENTITY_EXPLOSION) {
            return;
        }
        if (!mec().actif) {
            return;
        }
        this.explosions.put(joueur.getUniqueId(), new Pieces(pieces(joueur), tick()));
    }

    // ---- Faiblesse des potions anciennes ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void effet(EntityPotionEffectEvent e) {
        if (!FAIBLESSE_RAMENEE) {
            return;
        }
        PotionEffect nouveau = e.getNewEffect();
        PotionEffect ancien = e.getOldEffect();
        PotionEffectType type = nouveau != null ? nouveau.getType() : ancien != null ? ancien.getType() : null;
        if (type != PotionEffectType.WEAKNESS || !(e.getEntity() instanceof LivingEntity vivant)) {
            return;
        }
        if (Mecaniques.horsLigne(vivant)) {
            retirerBonusFaiblesse(vivant);
            return;
        }
        Regles r = mec().regles(vivant);
        if (r == null || !r.potions) {
            retirerBonusFaiblesse(vivant);
            return;
        }
        if (nouveau != null && nouveau.getAmplifier() >= 0) {
            poserBonusFaiblesse(vivant);
        } else {
            retirerBonusFaiblesse(vivant);
        }
    }

    /** Remet le bonus de faiblesse d'une entité d'accord avec ses règles (arrivée, changement de monde). */
    static void accorderFaiblesse(LivingEntity vivant, Regles r) {
        if (!FAIBLESSE_RAMENEE || r == null || !r.potions) {
            retirerBonusFaiblesse(vivant);
            return;
        }
        PotionEffect faible = vivant.getPotionEffect(PotionEffectType.WEAKNESS);
        if (faible != null && faible.getAmplifier() >= 0) {
            poserBonusFaiblesse(vivant);
        } else {
            retirerBonusFaiblesse(vivant);
        }
    }

    static boolean aBonusFaiblesse(LivingEntity vivant) {
        AttributeInstance a = vivant.getAttribute(Attribute.ATTACK_DAMAGE);
        return a != null && a.getModifier(CLE_FAIBLESSE) != null;
    }

    private static void poserBonusFaiblesse(LivingEntity vivant) {
        AttributeInstance a = vivant.getAttribute(Attribute.ATTACK_DAMAGE);
        if (a != null && a.getModifier(CLE_FAIBLESSE) == null) {
            a.addModifier(new AttributeModifier(CLE_FAIBLESSE, BONUS_FAIBLESSE, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    static void retirerBonusFaiblesse(LivingEntity vivant) {
        AttributeInstance a = vivant.getAttribute(Attribute.ATTACK_DAMAGE);
        if (a != null && a.getModifier(CLE_FAIBLESSE) != null) {
            a.removeModifier(CLE_FAIBLESSE);
        }
    }

    private static boolean faiblesseRamenee() {
        try {
            ItemStack potion = new ItemStack(Material.POTION);
            PotionMeta meta = (PotionMeta) potion.getItemMeta();
            if (meta == null) {
                return false;
            }
            meta.addCustomEffect(new PotionEffect(PotionEffectType.WEAKNESS, 20, -1), true);
            potion.setItemMeta(meta);
            PotionMeta relu = (PotionMeta) potion.getItemMeta();
            if (relu == null) {
                return false;
            }
            for (PotionEffect e : relu.getCustomEffects()) {
                if (e.getType() == PotionEffectType.WEAKNESS) {
                    return e.getAmplifier() != -1;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- Tables ----

    private static Map<Material, Float> degatsJeu() {
        Map<Material, Float> m = new EnumMap<>(Material.class);
        Object[][] t = {
                {"WOODEN", 4f, 2.5f, 2f, 7f}, {"GOLDEN", 4f, 2.5f, 2f, 7f}, {"STONE", 5f, 3.5f, 3f, 9f},
                {"COPPER", 5f, 3.5f, 3f, 9f}, {"IRON", 6f, 4.5f, 4f, 9f}, {"DIAMOND", 7f, 5.5f, 5f, 9f},
                {"NETHERITE", 8f, 6.5f, 6f, 10f}};
        for (Object[] l : t) {
            String mat = (String) l[0];
            mettre(m, mat + "_SWORD", (Float) l[1]);
            mettre(m, mat + "_SHOVEL", (Float) l[2]);
            mettre(m, mat + "_PICKAXE", (Float) l[3]);
            mettre(m, mat + "_AXE", (Float) l[4]);
            mettre(m, mat + "_HOE", 1f);
        }
        m.put(Material.TRIDENT, 8f);
        m.put(Material.MACE, 6f);
        return Collections.unmodifiableMap(m);
    }

    private static void mettre(Map<Material, Float> m, String nom, float v) {
        Material mat = Material.getMaterial(nom);
        if (mat != null) {
            m.put(mat, v);
        }
    }

    private static Set<Material> armes() {
        Set<Material> s = EnumSet.noneOf(Material.class);
        for (Material m : Material.values()) {
            if (m.isLegacy()) {
                continue;
            }
            String n = m.name();
            if (n.equals("TRIDENT") || n.equals("MACE") || n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_PICKAXE")
                    || n.endsWith("_SPADE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE")) {
                s.add(m);
            }
        }
        return Collections.unmodifiableSet(s);
    }

    static boolean arme(Material m) {
        return ARMES.contains(m);
    }
}
