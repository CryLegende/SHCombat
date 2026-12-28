package org.Cry_Legende.sHCombat;

import io.papermc.paper.event.player.PlayerPurchaseEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BrewingStand;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Objets : pommes dorées (délai, effets d'avant), durée des potions bues et jetées, fruit de chorus (faim), perles
 * sans délai du jeu (délai du serveur à la place), alambic toujours plein de poudre, objets interdits, canne à
 * pêche lancée comme avant.
 */
final class MecaObjets implements Listener {

    private static final Set<PotionEffectType> EFFETS_POMME = Set.of(PotionEffectType.ABSORPTION, PotionEffectType.REGENERATION);
    private static final Set<PotionEffectType> EFFETS_POMME_ENCHANTEE = Set.of(PotionEffectType.ABSORPTION,
            PotionEffectType.REGENERATION, PotionEffectType.FIRE_RESISTANCE, PotionEffectType.RESISTANCE);
    /** Gravité de l'hameçon du jeu (26.x). */
    private static final double GRAVITE_HAMECON = 0.03;

    private final SHCombat plugin;

    /** Dernière pomme mangée : [normale, enchantée], en secondes. */
    private final Map<UUID, long[]> pommes = new ConcurrentHashMap<>();
    /** Dernière perle lancée, en secondes. */
    private final Map<UUID, Long> perles = new ConcurrentHashMap<>();
    /** Dernier refus d'un objet interdit, en millisecondes. */
    private final Map<UUID, Long> refus = new ConcurrentHashMap<>();
    /** La perle lancée par le module lui-même ne repasse pas par ici. */
    private final ThreadLocal<Boolean> lancement = ThreadLocal.withInitial(() -> false);

    MecaObjets(SHCombat plugin) {
        this.plugin = plugin;
    }

    private Mecaniques mec() {
        return this.plugin.mecaniques();
    }

    // ---- Pommes dorées ----

    @EventHandler(priority = EventPriority.HIGH)
    public void pommeEnchanteeFabriquee(PrepareItemCraftEvent e) {
        ItemStack resultat = e.getInventory().getResult();
        if (resultat == null || resultat.getType() != Material.ENCHANTED_GOLDEN_APPLE || e.getInventory().getViewers().isEmpty()) {
            return;
        }
        Regles r = mec().regles(e.getInventory().getViewers().get(0));
        if (r == null || !r.pommes || r.pommeSansConflit) {
            return;
        }
        if (!r.pommeEnchanteeFabrication) {
            e.getInventory().setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void manger(PlayerItemConsumeEvent e) {
        ItemStack objet = e.getItem();
        Material type = objet.getType();
        if (type == Material.POTION) {
            Regles r = mec().regles(e.getPlayer());
            if (r != null && r.potions && ajusterPotion(objet, false, r)) {
                e.setItem(objet);
            }
            return;
        }
        if (type != Material.GOLDEN_APPLE && type != Material.ENCHANTED_GOLDEN_APPLE) {
            return;
        }
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        if (r == null || !r.pommes) {
            return;
        }
        boolean enchantee = type == Material.ENCHANTED_GOLDEN_APPLE;
        long maintenant = System.currentTimeMillis() / 1000;
        long[] derniers = this.pommes.computeIfAbsent(joueur.getUniqueId(), id -> new long[]{-1, -1});
        synchronized (derniers) {
            long delai = enchantee ? r.pommeEnchanteeDelai : r.pommeDelai;
            long dernier = r.pommeDelaiPartage ? Math.max(derniers[0], derniers[1]) : derniers[enchantee ? 1 : 0];
            if (dernier >= 0 && maintenant - dernier < delai) {
                this.plugin.textes().envoyer(joueur, enchantee ? "mecaniques.pomme-enchantee-delai" : "mecaniques.pomme-delai",
                        "{secondes}", String.valueOf(delai - (maintenant - dernier)));
                e.setCancelled(true);
                return;
            }
            derniers[enchantee ? 1 : 0] = maintenant;
        }
        if (!r.pommeEffetsAnciens) {
            return;
        }
        Collection<PotionEffect> avant = joueur.getActivePotionEffects();
        List<PotionEffect> nouveaux = enchantee ? r.pommeEnchanteeEffets : r.pommeEffets;
        Set<PotionEffectType> duJeu = enchantee ? EFFETS_POMME_ENCHANTEE : EFFETS_POMME;
        joueur.getScheduler().runDelayed(this.plugin, t -> {
            for (PotionEffect actif : joueur.getActivePotionEffects()) {
                if (duJeu.contains(actif.getType())) {
                    joueur.removePotionEffect(actif.getType());
                }
            }
            joueur.addPotionEffects(avant);
            for (PotionEffect nouveau : nouveaux) {
                PotionEffect present = joueur.getPotionEffect(nouveau.getType());
                if (present == null || nouveau.getAmplifier() > present.getAmplifier()
                        || (nouveau.getAmplifier() == present.getAmplifier() && nouveau.getDuration() > present.getDuration())) {
                    joueur.addPotionEffect(nouveau);
                }
            }
        }, null, 1L);
    }

    // ---- Potions ----

    /** Seule la potion en vol est changée : celle qui reste en main (lancer refusé, clic sur un coffre) garde son nom et sa pile. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void lancerPotion(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof ThrownPotion potion) || !(potion.getShooter() instanceof Player joueur)) {
            return;
        }
        Regles r = mec().regles(joueur);
        ItemStack objet = potion.getItem();
        if (r != null && r.potions && ajusterPotion(objet, true, r)) {
            potion.setItem(objet);
        }
    }

    /** Durée de la potion selon la liste (effets mis en effets propres, potion de base vidée en eau). */
    private static boolean ajusterPotion(ItemStack objet, boolean jetee, Regles r) {
        if (!(objet.getItemMeta() instanceof PotionMeta meta)) {
            return false;
        }
        PotionType type = meta.getBasePotionType();
        if (type == null) {
            return false;
        }
        int duree = r.dureePotion(type, jetee);
        if (duree < 0) {
            return false;
        }
        int amplificateur = type.name().startsWith("STRONG_") ? 1 : 0;
        if (type == PotionType.WEAKNESS || type == PotionType.LONG_WEAKNESS) {
            // niveau 0 : la faiblesse n'empêche plus les coups faibles d'être vus
            amplificateur = -1;
        }
        for (PotionEffect effet : type.getPotionEffects()) {
            meta.addCustomEffect(new PotionEffect(effet.getType(), duree, amplificateur), false);
        }
        meta.setBasePotionType(PotionType.WATER);
        objet.setItemMeta(meta);
        return true;
    }

    // ---- Fruit de chorus ----

    @EventHandler
    public void chorus(PlayerItemConsumeEvent e) {
        if (e.getItem().getType() != Material.CHORUS_FRUIT) {
            return;
        }
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        if (r == null || !r.chorus) {
            return;
        }
        if (r.chorusInterdit) {
            e.setCancelled(true);
            return;
        }
        int faimAvant = joueur.getFoodLevel();
        float saturationAvant = joueur.getSaturation();
        int faim = r.chorusFaim;
        double saturation = r.chorusSaturation;
        joueur.getScheduler().runDelayed(this.plugin, t -> {
            int nouvelleFaim = Math.min(faim + faimAvant, 20);
            joueur.setFoodLevel(nouvelleFaim);
            joueur.setSaturation(Math.min((float) (saturation + saturationAvant), nouvelleFaim));
        }, null, 2L);
    }

    /**
     * Téléportation du fruit de chorus : 0 = refusée, 8 = celle du jeu, sinon un endroit sûr tiré dans ce rayon (16
     * essais ; sans endroit sûr, celle du jeu).
     */
    @EventHandler
    public void chorusTeleportation(PlayerTeleportEvent e) {
        // téléportation donnée par un objet consommé : en jeu, seul le fruit de chorus en donne une
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) {
            return;
        }
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        if (r == null || !r.chorus) {
            return;
        }
        double distance = r.chorusDistance;
        if (distance == 8) {
            return;
        }
        if (distance <= 0) {
            e.setCancelled(true);
            return;
        }
        Location vers = e.getTo();
        if (vers == null || vers.getWorld() == null) {
            return;
        }
        int hauteurMax = vers.getWorld().getMaxHeight();
        Location origine = joueur.getLocation();
        World monde = origine.getWorld();
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        for (int i = 0; i < 16; i++) {
            double x = origine.getX() + (hasard.nextDouble() - 0.5D) * 2 * distance;
            double y = Math.max(0, Math.min(hauteurMax - 1, origine.getY() + hasard.nextInt(Math.max(1, (int) Math.ceil(distance)))));
            double z = origine.getZ() + (hasard.nextDouble() - 0.5D) * 2 * distance;
            Location essai = new Location(monde, x, y, z);
            if (!monde.getWorldBorder().isInside(essai)) {
                continue;
            }
            Block pieds = essai.getBlock();
            if (pieds.isPassable() && pieds.getRelative(BlockFace.UP).isPassable() && pieds.getRelative(BlockFace.DOWN).getType().isSolid()) {
                e.setTo(essai);
                return;
            }
        }
    }

    // ---- Perles ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void perle(ProjectileLaunchEvent e) {
        if (e.isCancelled() || this.lancement.get()) {
            return;
        }
        Projectile projectile = e.getEntity();
        if (!(projectile instanceof EnderPearl) || !(projectile.getShooter() instanceof Player joueur)) {
            return;
        }
        Regles r = mec().regles(joueur);
        if (r == null || !r.perles) {
            return;
        }
        e.setCancelled(true);
        UUID id = joueur.getUniqueId();
        if (r.perlesDelai > 0) {
            long maintenant = System.currentTimeMillis() / 1000;
            Long dernier = this.perles.get(id);
            if (dernier != null) {
                long ecoule = maintenant - dernier;
                if (ecoule < r.perlesDelai) {
                    this.plugin.textes().envoyer(joueur, "mecaniques.perle-delai", "{temps}", String.valueOf(r.perlesDelai - ecoule));
                    return;
                }
                this.perles.remove(id);
            }
            this.perles.put(id, maintenant);
        }
        EnderPearl perle;
        this.lancement.set(true);
        try {
            perle = joueur.launchProjectile(EnderPearl.class);
        } finally {
            this.lancement.set(false);
        }
        perle.setVelocity(joueur.getEyeLocation().getDirection().multiply(2));
        if (joueur.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        PlayerInventory inv = joueur.getInventory();
        ItemStack main = inv.getItemInMainHand();
        ItemStack pile = main.getType() == Material.ENDER_PEARL ? main
                : inv.getItemInOffHand().getType() == Material.ENDER_PEARL ? inv.getItemInOffHand() : null;
        if (pile != null) {
            pile.setAmount(pile.getAmount() - 1);
        }
    }

    // ---- Alambic ----

    @EventHandler
    public void alambic(InventoryOpenEvent e) {
        if (!(e.getInventory() instanceof BrewerInventory inventaire)) {
            return;
        }
        Regles r = mec().regles(e.getPlayer());
        if (r == null || !r.alambic) {
            return;
        }
        BrewingStand alambic = inventaire.getHolder();
        if (alambic != null) {
            alambic.setFuelLevel(20);
            alambic.update();
        }
    }

    // ---- Objets interdits : établi, fabricateur, villageois ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void fabrication(PrepareItemCraftEvent e) {
        List<HumanEntity> joueurs = e.getViewers();
        if (joueurs.isEmpty()) {
            return;
        }
        CraftingInventory inv = e.getInventory();
        ItemStack resultat = inv.getResult();
        if (!interdit(joueurs.get(0).getWorld(), resultat) || dejaPossede(resultat, inv.getMatrix())) {
            return;
        }
        inv.setResult(null);
        for (HumanEntity j : joueurs) {
            refus(j, resultat);
        }
    }

    /** Le fabricateur (crafter) ne passe pas par l'établi : personne devant, rien à dire, il garde ses ingrédients. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fabricateur(CrafterCraftEvent e) {
        if (interdit(e.getBlock().getWorld(), e.getResult())) {
            e.setCancelled(true);
        }
    }

    /** Un villageois n'apprend plus à vendre l'objet. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void offreApprise(VillagerAcquireTradeEvent e) {
        if (interdit(e.getEntity().getWorld(), e.getRecipe().getResult())) {
            e.setCancelled(true);
        }
    }

    /** Celui qui le vendait déjà ne le donne plus. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void achat(PlayerPurchaseEvent e) {
        if (interdit(e.getPlayer().getWorld(), e.getTrade().getResult())) {
            e.setCancelled(true);
            refus(e.getPlayer(), e.getTrade().getResult());
        }
    }

    private boolean interdit(World monde, ItemStack objet) {
        if (objet == null) {
            return false;
        }
        Regles r = mec().regles(monde);
        return r != null && r.fabrication && r.fabricationInterdite(objet.getType());
    }

    /** Décorer ou réparer un objet qu'on a déjà n'en donne pas un de plus. */
    static boolean dejaPossede(ItemStack resultat, ItemStack[] grille) {
        int avant = 0;
        for (ItemStack objet : grille) {
            if (objet != null && objet.getType() == resultat.getType()) {
                avant++;
            }
        }
        return avant >= resultat.getAmount();
    }

    /** La grille se relit à chaque objet posé : une ligne toutes les cinq secondes au plus. */
    private void refus(HumanEntity joueur, ItemStack objet) {
        long maintenant = System.currentTimeMillis();
        Long dernier = this.refus.get(joueur.getUniqueId());
        if (dernier == null || maintenant - dernier >= 5000) {
            this.refus.put(joueur.getUniqueId(), maintenant);
            this.plugin.textes().envoyerObjet(joueur, "mecaniques.fabrication", objet);
        }
    }

    // ---- Canne à pêche ----

    @EventHandler(ignoreCancelled = true)
    public void canne(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.FISHING) {
            return;
        }
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        if (r == null || !r.canne) {
            return;
        }
        FishHook hamecon = e.getHook();
        Location l = joueur.getLocation();
        double lacet = l.getYaw();
        double tangage = l.getPitch();
        float vitesseMax = 0.4F;
        double vx = -Math.sin(lacet / 180.0F * (float) Math.PI) * Math.cos(tangage / 180.0F * (float) Math.PI) * vitesseMax;
        double vz = Math.cos(lacet / 180.0F * (float) Math.PI) * Math.cos(tangage / 180.0F * (float) Math.PI) * vitesseMax;
        double vy = -Math.sin(tangage / 180.0F * (float) Math.PI) * vitesseMax;
        double longueur = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        vx /= longueur;
        vy /= longueur;
        vz /= longueur;
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        vx += hasard.nextGaussian() * 0.007499999832361937D;
        vy += hasard.nextGaussian() * 0.007499999832361937D;
        vz += hasard.nextGaussian() * 0.007499999832361937D;
        vx *= 1.5;
        vy *= 1.5;
        vz *= 1.5;
        hamecon.setVelocity(new Vector(vx, vy, vz));
        double gravite = r.canneGravite;
        if (Math.abs(gravite - GRAVITE_HAMECON) < 1e-8) {
            return;
        }
        double correction = gravite - GRAVITE_HAMECON;
        int[] vu = {hamecon.getTicksLived()};
        hamecon.getScheduler().runAtFixedRate(this.plugin, t -> {
            Regles rr = mec().regles(joueur);
            if (!hamecon.isValid() || hamecon.isOnGround() || !hamecon.hasGravity() || !joueur.isOnline()
                    || rr == null || !rr.canne || hamecon.getHookedEntity() != null) {
                t.cancel();
                return;
            }
            int age = hamecon.getTicksLived();
            if (age == vu[0]) {
                return;
            }
            vu[0] = age;
            if (!hamecon.isInWater()) {
                Vector v = hamecon.getVelocity();
                v.setY(v.getY() - correction);
                hamecon.setVelocity(v);
            }
        }, null, 1L, 1L);
    }

    void oublier(UUID id) {
        this.pommes.remove(id);
        this.perles.remove(id);
        this.refus.remove(id);
    }

    void vider() {
        this.pommes.clear();
        this.perles.clear();
        this.refus.clear();
    }
}
