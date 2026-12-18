package org.Cry_Legende.sHCombat;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocage à l'épée : un clic droit avec une épée met un bouclier temporaire (marqué) dans la main secondaire et le lève ;
 * l'objet de la main secondaire est rendu quand le joueur cesse de bloquer, après 'delai-ticks', ou dès qu'il change
 * d'objet, de monde, part, meurt, jette un bouclier ou touche à sa main secondaire. Le coup bloqué passe par la règle du
 * bouclier.
 */
final class MecaBlocage implements Listener {

    private final SHCombat plugin;
    private final NamespacedKey marque;

    private static final class Etat {
        final ItemStack range;
        volatile int rendreAu;
        volatile int verifierAu;
        volatile boolean tache;

        Etat(ItemStack range) {
            this.range = range;
        }
    }

    private final Map<UUID, Etat> etats = new ConcurrentHashMap<>();
    /** Un clic droit sur une entité arrive deux fois (interact et interact_at) : un seul blocage. */
    private final Map<UUID, Long> derniersClicsEntite = new ConcurrentHashMap<>();

    MecaBlocage(SHCombat plugin) {
        this.plugin = plugin;
        this.marque = new NamespacedKey(plugin, "bouclier_temporaire");
    }

    private static boolean epee(Material m) {
        return m.name().endsWith("_SWORD");
    }

    private Regles regles(Player p) {
        Regles r = this.plugin.mecaniques().regles(p);
        return r != null && r.blocage ? r : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void clicDroit(PlayerInteractEvent e) {
        Action action = e.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) {
            return;
        }
        if (action == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) {
            return;
        }
        if (e.isBlockInHand()) {
            return;
        }
        Regles r = regles(e.getPlayer());
        if (r != null) {
            bloquer(e.getPlayer(), r);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void clicEntite(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player p = e.getPlayer();
        Regles r = regles(p);
        if (r == null) {
            return;
        }
        long maintenant = System.nanoTime();
        Long avant = this.derniersClicsEntite.put(p.getUniqueId(), maintenant);
        if (avant != null && maintenant - avant < 50_000_000L) {
            return;
        }
        bloquer(p, r);
    }

    private void bloquer(Player p, Regles r) {
        PlayerInventory inv = p.getInventory();
        if (!epee(inv.getItemInMainHand().getType())) {
            return;
        }
        UUID id = p.getUniqueId();
        if (!bloque(p)) {
            if (inv.getItemInOffHand().getType() == Material.SHIELD) {
                return;
            }
            this.etats.putIfAbsent(id, new Etat(inv.getItemInOffHand()));
            inv.setItemInOffHand(bouclier());
            p.updateInventory();
            p.startUsingItem(EquipmentSlot.OFF_HAND);
        }
        Etat etat = this.etats.get(id);
        if (etat == null) {
            return;
        }
        int maintenant = org.bukkit.Bukkit.getCurrentTick();
        etat.rendreAu = maintenant + Math.max(0, r.blocageDelai);
        etat.verifierAu = maintenant + 10;
        if (!etat.tache) {
            etat.tache = true;
            p.getScheduler().runAtFixedRate(this.plugin, t -> {
                Etat courant = this.etats.get(id);
                if (courant != etat || !p.isOnline()) {
                    t.cancel();
                    return;
                }
                int tick = org.bukkit.Bukkit.getCurrentTick();
                if (tick >= etat.verifierAu) {
                    if (!bloque(p)) {
                        rendre(p, true);
                        t.cancel();
                        return;
                    }
                    etat.verifierAu += 2;
                }
                if (tick >= etat.rendreAu) {
                    if (bloque(p)) {
                        etat.rendreAu = tick + Math.max(0, r.blocageDelai);
                    } else {
                        rendre(p, true);
                        t.cancel();
                    }
                }
            }, () -> this.etats.remove(id), 1L, 1L);
        }
    }

    private ItemStack bouclier() {
        ItemStack b = new ItemStack(Material.SHIELD);
        ItemMeta meta = b.getItemMeta();
        meta.getPersistentDataContainer().set(this.marque, PersistentDataType.BYTE, (byte) 1);
        b.setItemMeta(meta);
        return b;
    }

    private boolean temporaire(ItemStack objet) {
        return objet != null && objet.getType() == Material.SHIELD
                && objet.getPersistentDataContainer().has(this.marque, PersistentDataType.BYTE);
    }

    /** Le joueur bloque, ou commence à lever son bouclier. */
    private static boolean bloque(Player p) {
        return p.getInventory().getItemInOffHand().getType() == Material.SHIELD && (p.isBlocking() || p.isHandRaised());
    }

    /** Rend l'objet range ; sans {@code force}, attend que le joueur cesse de bloquer. */
    private void rendre(Player p, boolean force) {
        Etat etat = this.etats.get(p.getUniqueId());
        if (etat == null || (!force && bloque(p))) {
            return;
        }
        if (this.etats.remove(p.getUniqueId(), etat)) {
            p.getInventory().setItemInOffHand(etat.range);
        }
    }

    @EventHandler
    public void objetEnMain(PlayerItemHeldEvent e) {
        rendre(e.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void monde(PlayerChangedWorldEvent e) {
        rendre(e.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void arrivee(PlayerJoinEvent e) {
        // bouclier temporaire resté d'une session coupée net : retiré
        Player p = e.getPlayer();
        if (temporaire(p.getInventory().getItemInOffHand())) {
            p.getInventory().setItemInOffHand(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void depart(PlayerQuitEvent e) {
        rendre(e.getPlayer(), true);
        this.derniersClicsEntite.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void mort(PlayerDeathEvent e) {
        Player p = e.getEntity();
        boolean marque = temporaire(p.getInventory().getItemInOffHand());
        Etat etat = this.etats.remove(p.getUniqueId());
        if (etat == null) {
            return;
        }
        ItemStack range = etat.range;
        if (e.getKeepInventory()) {
            p.getInventory().setItemInOffHand(range);
            return;
        }
        List<ItemStack> objets = e.getDrops();
        int i = -1;
        for (int k = 0; k < objets.size(); k++) {
            if (temporaire(objets.get(k))) {
                i = k;
                break;
            }
        }
        if (i < 0 && marque) {
            for (int k = 0; k < objets.size(); k++) {
                if (objets.get(k) != null && objets.get(k).getType() == Material.SHIELD) {
                    i = k;
                    break;
                }
            }
        }
        boolean vide = range == null || range.getType() == Material.AIR;
        if (i >= 0) {
            if (vide) {
                objets.remove(i);
            } else {
                objets.set(i, range);
            }
        } else if (!vide) {
            objets.add(range);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void echangeMains(PlayerSwapHandItemsEvent e) {
        if (this.etats.containsKey(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void clic(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !this.etats.containsKey(p.getUniqueId())) {
            return;
        }
        boolean mainSecondaire = e.getClickedInventory() != null && e.getClickedInventory().getType() == InventoryType.PLAYER
                && e.getSlot() == 40 && e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.SHIELD;
        if (e.getClick() == ClickType.SWAP_OFFHAND || mainSecondaire) {
            e.setCancelled(true);
            rendre(p, true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void jeter(PlayerDropItemEvent e) {
        Item objet = e.getItemDrop();
        if (this.etats.containsKey(e.getPlayer().getUniqueId()) && objet.getItemStack().getType() == Material.SHIELD) {
            rendre(e.getPlayer(), true);
        }
    }

    /** Arrêt du plugin : chaque joueur retrouve sa main secondaire. */
    void vider() {
        for (UUID id : this.etats.keySet()) {
            Entity e = this.plugin.getServer().getEntity(id);
            if (e instanceof Player p) {
                rendre(p, true);
            }
        }
        this.etats.clear();
        this.derniersClicsEntite.clear();
    }
}
