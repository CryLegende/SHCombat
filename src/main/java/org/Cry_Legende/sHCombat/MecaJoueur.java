package org.Cry_Legende.sHCombat;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.socle.Dons;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ce qui tient au joueur : vitesse d'attaque (attribut posé à l'arrivée, au changement de monde et d'objet en main, et
 * vérifié à chaque coup ; remis à 4 au départ et à l'arrêt : le fichier du joueur garde toujours la valeur du jeu), délai entre deux coups,
 * régénération par la nourriture, main secondaire, et le retrait des lignes « OCM Damage: » laissées sur des outils.
 */
final class MecaJoueur implements Listener {

    private static final int EMPLACEMENT_SECONDAIRE = 40;
    private static final String ANCIENNE_INFOBULLE = "OCM Damage:";

    private final SHCombat plugin;

    /** Vitesses de régénération du joueur avant le module, et celles posées par lui. */
    private static final class Vitesses {
        final int origineSaturee;
        final int origineNormale;
        int poseeSaturee;
        int poseeNormale;
        boolean saturee = true;
        boolean normale = true;

        Vitesses(int saturee, int normale) {
            this.origineSaturee = saturee;
            this.origineNormale = normale;
            this.poseeSaturee = saturee;
            this.poseeNormale = normale;
        }
    }

    private record Soin(EntityRegainHealthEvent event, float fatigue) {
    }

    private final Map<UUID, Vitesses> vitesses = new ConcurrentHashMap<>();
    private final Map<UUID, Soin> soins = new ConcurrentHashMap<>();
    /** Tick du dernier soin donné (mode « depuis le dernier soin »). */
    private final Map<UUID, Integer> derniersSoins = new ConcurrentHashMap<>();

    MecaJoueur(SHCombat plugin) {
        this.plugin = plugin;
    }

    private Mecaniques mec() {
        return this.plugin.mecaniques();
    }

    // ---- Arrivée, départ, monde ----

    @EventHandler(priority = EventPriority.HIGH)
    public void arrivee(PlayerJoinEvent e) {
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        vitesseAttaque(joueur, r, joueur.getInventory().getItemInMainHand());
        if (r != null && r.delai) {
            joueur.setMaximumNoDamageTicks(r.delaiJoueurs);
        }
        regeneration(joueur, r);
        if (mec().actif) {
            MecaDegats.accorderFaiblesse(joueur, r);
            nettoyer(joueur.getInventory());
            nettoyer(joueur.getEnderChest());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void depart(PlayerQuitEvent e) {
        Player joueur = e.getPlayer();
        rendre(joueur);
        this.plugin.oublierMecaniques(joueur.getUniqueId());
    }

    /** Valeurs du jeu remises sur le joueur (départ, arrêt du plugin) : son fichier ne garde rien du module. */
    void rendre(Player joueur) {
        poserVitesse(joueur, Regles.VITESSE_JEU);
        joueur.setMaximumNoDamageTicks(Regles.DELAI_JEU);
        relacherRegeneration(joueur);
        this.soins.remove(joueur.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void monde(PlayerChangedWorldEvent e) {
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        vitesseAttaque(joueur, r, joueur.getInventory().getItemInMainHand());
        joueur.setMaximumNoDamageTicks(r != null && r.delai ? r.delaiJoueurs : Regles.DELAI_JEU);
        regeneration(joueur, r);
        if (mec().actif) {
            MecaDegats.accorderFaiblesse(joueur, r);
        }
        if (r != null && r.mainSecondaire) {
            PlayerInventory inv = joueur.getInventory();
            ItemStack secondaire = inv.getItemInOffHand();
            if (r.mainSecondaireRefuse(secondaire.getType())) {
                this.plugin.textes().envoyer(joueur, "mecaniques.main-secondaire");
                inv.setItemInOffHand(new ItemStack(Material.AIR));
                Dons.donner(joueur, secondaire);
            }
        }
    }

    @EventHandler
    public void reapparition(PlayerRespawnEvent e) {
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        joueur.setMaximumNoDamageTicks(r != null && r.delai ? r.delaiJoueurs : Regles.DELAI_JEU);
        joueur.getScheduler().run(this.plugin, t -> regeneration(joueur, mec().regles(joueur)), null);
    }

    @EventHandler
    public void mort(PlayerDeathEvent e) {
        relacherRegeneration(e.getEntity());
    }

    // ---- Vitesse d'attaque ----

    @EventHandler(priority = EventPriority.HIGHEST)
    public void objetEnMain(PlayerItemHeldEvent e) {
        Player joueur = e.getPlayer();
        ItemStack objet = e.isCancelled() ? joueur.getInventory().getItemInMainHand() : joueur.getInventory().getItem(e.getNewSlot());
        vitesseAttaque(joueur, mec().regles(joueur), objet);
        if (!e.isCancelled() && objet != null && MecaDegats.arme(objet.getType())) {
            nettoyer(objet);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void echangeMains(PlayerSwapHandItemsEvent e) {
        Player joueur = e.getPlayer();
        Regles r = mec().regles(joueur);
        vitesseAttaque(joueur, r, e.isCancelled() ? joueur.getInventory().getItemInMainHand() : e.getMainHandItem());
        if (!e.isCancelled() && r != null && r.mainSecondaire && r.mainSecondaireRefuse(e.getOffHandItem().getType())) {
            e.setCancelled(true);
            this.plugin.textes().envoyer(joueur, "mecaniques.main-secondaire");
        }
    }

    /** L'objet de la case tenue a changé sans changer de case : clic dans l'inventaire, objet ramassé, pile finie. */
    @EventHandler
    public void caseChangee(PlayerInventorySlotChangeEvent e) {
        Player joueur = e.getPlayer();
        if (e.getSlot() == joueur.getInventory().getHeldItemSlot()) {
            vitesseAttaque(joueur, mec().regles(joueur), e.getNewItemStack());
        }
    }

    /**
     * Juste avant le calcul du coup : la vitesse est celle de l'objet vraiment en main. Une masse glissée dans la case tenue
     * dans le même tick frapperait sinon à pleine force à chaque clic, avec la vitesse de l'objet d'avant.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void avantCoup(PrePlayerAttackEntityEvent e) {
        Player joueur = e.getPlayer();
        vitesseAttaque(joueur, mec().regles(joueur), joueur.getInventory().getItemInMainHand());
    }

    private void vitesseAttaque(Player joueur, Regles r, ItemStack enMain) {
        if (!mec().actif) {
            return;
        }
        double voulue = r != null && r.vitesse ? r.vitesseBase(enMain == null ? null : enMain.getType()) : Regles.VITESSE_JEU;
        poserVitesse(joueur, voulue);
    }

    private static void poserVitesse(Player joueur, double valeur) {
        AttributeInstance a = joueur.getAttribute(Attribute.ATTACK_SPEED);
        if (a != null && a.getBaseValue() != valeur) {
            a.setBaseValue(valeur);
        }
    }

    // ---- Délai entre deux coups des créatures ----

    @EventHandler
    public void apparition(CreatureSpawnEvent e) {
        Regles r = mec().regles(e.getEntity());
        if (r != null && r.delai) {
            e.getEntity().setMaximumNoDamageTicks(r.delaiMonstres);
        }
    }

    /** Une créature relue avec son chunk a retrouvé le délai du jeu : il n'est pas enregistré avec elle. */
    @EventHandler
    public void chargement(EntitiesLoadEvent e) {
        Regles r = mec().regles(e.getWorld());
        if (r == null || !r.delai) {
            return;
        }
        for (Entity entite : e.getEntities()) {
            if (entite instanceof LivingEntity vivant && !(vivant instanceof Player)) {
                vivant.setMaximumNoDamageTicks(r.delaiMonstres);
            }
        }
    }

    @EventHandler
    public void teleportation(EntityTeleportEvent e) {
        if (!(e.getEntity() instanceof LivingEntity vivant) || e.getTo() == null) {
            return;
        }
        World de = e.getFrom().getWorld();
        World vers = e.getTo().getWorld();
        if (de == null || vers == null || de.getUID().equals(vers.getUID()) || !mec().actif) {
            return;
        }
        Regles r = mec().regles(vers);
        vivant.setMaximumNoDamageTicks(r != null && r.delai ? r.delaiMonstres : Regles.DELAI_JEU);
    }

    /** Au démarrage et au rechargement : chaque entité vivante déjà là reçoit le délai de son monde. */
    void appliquerPartout() {
        Mecaniques mec = mec();
        for (World monde : Bukkit.getWorlds()) {
            Regles r = mec.regles(monde);
            for (LivingEntity vivant : monde.getLivingEntities()) {
                if (vivant instanceof Player joueur) {
                    if (!mec.actif) {
                        rendre(joueur);  // coupé par un rechargement : les joueurs déjà là retrouvent la vitesse et les délais du jeu
                        continue;
                    }
                    Regles rj = mec.regles(joueur);
                    joueur.setMaximumNoDamageTicks(rj != null && rj.delai ? rj.delaiJoueurs : Regles.DELAI_JEU);
                    vitesseAttaque(joueur, rj, joueur.getInventory().getItemInMainHand());
                    regeneration(joueur, rj);
                    MecaDegats.accorderFaiblesse(joueur, rj);
                } else {
                    vivant.setMaximumNoDamageTicks(r != null && r.delai ? r.delaiMonstres : Regles.DELAI_JEU);
                    if (MecaDegats.FAIBLESSE_RAMENEE) {
                        MecaDegats.accorderFaiblesse(vivant, r);
                    }
                }
            }
        }
    }

    // ---- Régénération ----

    private void regeneration(Player joueur, Regles r) {
        if (r == null || !r.regen || r.regenDepuisDernierSoin || joueur.isDead()) {
            relacherRegeneration(joueur);
            return;
        }
        int saturee = joueur.getSaturatedRegenRate();
        int normale = joueur.getUnsaturatedRegenRate();
        Vitesses v = this.vitesses.computeIfAbsent(joueur.getUniqueId(), id -> new Vitesses(saturee, normale));
        synchronized (v) {
            if (saturee != v.poseeSaturee) {
                v.saturee = false;
            }
            if (v.saturee) {
                joueur.setSaturatedRegenRate(r.regenTicks);
                v.poseeSaturee = r.regenTicks;
            }
            if (normale != v.poseeNormale) {
                v.normale = false;
            }
            if (v.normale) {
                joueur.setUnsaturatedRegenRate(r.regenTicks);
                v.poseeNormale = r.regenTicks;
            }
        }
    }

    private void relacherRegeneration(Player joueur) {
        Vitesses v = this.vitesses.remove(joueur.getUniqueId());
        if (v == null) {
            return;
        }
        synchronized (v) {
            if (v.saturee && joueur.getSaturatedRegenRate() == v.poseeSaturee) {
                joueur.setSaturatedRegenRate(v.origineSaturee);
            }
            if (v.normale && joueur.getUnsaturatedRegenRate() == v.poseeNormale) {
                joueur.setUnsaturatedRegenRate(v.origineNormale);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void soin(EntityRegainHealthEvent e) {
        if (e.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED || !(e.getEntity() instanceof Player joueur)) {
            return;
        }
        Regles r = mec().regles(joueur);
        if (r == null || !r.regen) {
            return;
        }
        if (r.regenDepuisDernierSoin) {
            soinDepuisDernier(e, joueur, r);
            return;
        }
        regeneration(joueur, r);
        if (!e.isCancelled()) {
            e.setAmount(r.regenSoin);
        }
        this.soins.put(joueur.getUniqueId(), new Soin(e, r.regenFatigue));
    }

    /**
     * Le soin du jeu est remplacé par le sien : 'soin' points dès que 'intervalle-ms' sont passées depuis le dernier
     * soin (le jeu propose un soin toutes les demi-secondes quand la saturation est pleine), 'fatigue' d'épuisement
     * pour un soin donné, aucun pour un soin refusé.
     */
    private void soinDepuisDernier(EntityRegainHealthEvent e, Player joueur, Regles r) {
        if (e.isCancelled()) {
            return;
        }
        e.setCancelled(true);
        UUID id = joueur.getUniqueId();
        int maintenant = Bukkit.getCurrentTick();
        Integer dernier = this.derniersSoins.get(id);
        if (dernier != null && maintenant - dernier < r.regenTicks) {
            this.soins.put(id, new Soin(null, 0));
            return;
        }
        AttributeInstance max = joueur.getAttribute(Attribute.MAX_HEALTH);
        double vieMax = max == null ? 20 : max.getValue();
        double vie = joueur.getHealth();
        if (vie < vieMax) {
            joueur.setHealth(Math.max(0, Math.min(vie + (int) r.regenSoin, vieMax)));
            this.derniersSoins.put(id, maintenant);
        }
        this.soins.put(id, new Soin(null, r.regenFatigue));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void fatigue(EntityExhaustionEvent e) {
        if (e.getExhaustionReason() != EntityExhaustionEvent.ExhaustionReason.REGEN || this.soins.isEmpty()) {
            return;
        }
        Soin s = this.soins.remove(e.getEntity().getUniqueId());
        if (s != null) {
            e.setExhaustion(s.event != null && s.event.isCancelled() ? 0 : s.fatigue);
        }
    }

    // ---- Main secondaire ----

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void clic(InventoryClickEvent e) {
        ItemStack courant = e.getCurrentItem();
        if (courant != null && MecaDegats.arme(courant.getType())) {
            nettoyer(courant);
        }
        HumanEntity joueur = e.getWhoClicked();
        Regles r = mec().regles(joueur);
        if (r == null || !r.mainSecondaire) {
            return;
        }
        ClickType type = e.getClick();
        if (type == ClickType.SWAP_OFFHAND) {
            e.setResult(Event.Result.DENY);
            this.plugin.textes().envoyer(joueur, "mecaniques.main-secondaire");
            return;
        }
        Inventory clique = e.getClickedInventory();
        if (clique == null || clique.getType() != InventoryType.PLAYER || e.getInventory().getType() != InventoryType.CRAFTING) {
            return;
        }
        if (courant != null && courant.getType() == Material.SHIELD && r.mainSecondaireRefuse(courant.getType())
                && e.getSlot() != EMPLACEMENT_SECONDAIRE && e.isShiftClick()) {
            e.setResult(Event.Result.DENY);
            this.plugin.textes().envoyer(joueur, "mecaniques.main-secondaire");
        }
        if (e.getSlot() == EMPLACEMENT_SECONDAIRE) {
            boolean refuse = false;
            if (type == ClickType.NUMBER_KEY) {
                ItemStack touche = clique.getItem(e.getHotbarButton());
                refuse = touche != null && r.mainSecondaireRefuse(touche.getType());
            }
            ItemStack curseur = e.getCursor();
            if (refuse || r.mainSecondaireRefuse(curseur.getType())) {
                e.setResult(Event.Result.DENY);
                this.plugin.textes().envoyer(joueur, "mecaniques.main-secondaire");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void glisser(InventoryDragEvent e) {
        Regles r = mec().regles(e.getWhoClicked());
        if (r == null || !r.mainSecondaire || e.getInventory().getType() != InventoryType.CRAFTING
                || !e.getInventorySlots().contains(EMPLACEMENT_SECONDAIRE)) {
            return;
        }
        if (r.mainSecondaireRefuse(e.getOldCursor().getType())) {
            e.setResult(Event.Result.DENY);
            this.plugin.textes().envoyer(e.getWhoClicked(), "mecaniques.main-secondaire");
        }
    }

    // ---- Lignes « OCM Damage: » laissées sur des outils ----

    private static void nettoyer(Inventory inventaire) {
        for (ItemStack objet : inventaire.getContents()) {
            if (objet != null && MecaDegats.arme(objet.getType())) {
                nettoyer(objet);
            }
        }
    }

    /** Retire de la description d'un outil les lignes « OCM Damage: … » d'une ancienne infobulle de dégâts. */
    static void nettoyer(ItemStack objet) {
        if (!objet.hasData(DataComponentTypes.LORE)) {
            return;
        }
        ItemLore description = objet.getData(DataComponentTypes.LORE);
        if (description == null) {
            return;
        }
        List<Component> lignes = description.lines();
        List<Component> gardees = new ArrayList<>(lignes.size());
        for (Component ligne : lignes) {
            if (!PlainTextComponentSerializer.plainText().serialize(ligne).startsWith(ANCIENNE_INFOBULLE)) {
                gardees.add(ligne);
            }
        }
        if (gardees.size() == lignes.size()) {
            return;
        }
        if (gardees.isEmpty()) {
            objet.unsetData(DataComponentTypes.LORE);
        } else {
            objet.setData(DataComponentTypes.LORE, ItemLore.lore(gardees));
        }
    }

    void oublier(UUID id) {
        this.vitesses.remove(id);
        this.soins.remove(id);
        this.derniersSoins.remove(id);
    }

    void vider() {
        this.vitesses.clear();
        this.soins.clear();
        this.derniersSoins.clear();
    }
}
