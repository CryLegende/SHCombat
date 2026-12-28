package org.Cry_Legende.sHCombat;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Objets interdits que les joueurs ont déjà ({@code fabrication.retirer}) : pris à la connexion, à l'ouverture d'un vrai
 * coffre, à la fermeture de toute fenêtre, au ramassage et au clic avec l'objet en main. Un menu de plugin n'est jamais
 * touché : ses icônes ne sont pas des objets de joueur. Chaque objet pris est noté dans objets-retires.txt, écrit comme
 * dans /minecraft:give, pour pouvoir être rendu.
 */
final class MecaRetrait implements Listener {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SHCombat plugin;
    private final Path journal;

    MecaRetrait(SHCombat plugin) {
        this.plugin = plugin;
        this.journal = plugin.getDataFolder().toPath().resolve("objets-retires.txt");
    }

    /** Après un chargement : les joueurs déjà là. */
    void appliquerPartout() {
        for (Player joueur : this.plugin.getServer().getOnlinePlayers()) {
            plusTard(joueur, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void arrivee(PlayerJoinEvent e) {
        // deux secondes : les pages d'inventaire du joueur sont posées
        plusTard(e.getPlayer(), 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void ouverture(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player joueur)) {
            return;
        }
        Regles r = regles(joueur);
        if (r == null) {
            return;
        }
        Inventory coffre = e.getInventory();
        if (vraiCoffre(coffre)) {
            Location lieu = coffre.getLocation();
            noter(joueur, prendre(coffre, r), coffre.getType() == InventoryType.ENDER_CHEST ? "coffre de l'End"
                    : lieu == null ? "coffre" : "coffre " + lieu.getWorld().getName() + " " + lieu.getBlockX() + " "
                    + lieu.getBlockY() + " " + lieu.getBlockZ());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void fermeture(InventoryCloseEvent e) {
        // au tick suivant : l'objet tenu par la souris est revenu dans l'inventaire
        if (e.getPlayer() instanceof Player joueur && regles(joueur) != null) {
            plusTard(joueur, 1L);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void ramassage(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player joueur)) {
            return;
        }
        Regles r = regles(joueur);
        ItemStack objet = e.getItem().getItemStack();
        if (r != null && interdit(objet, r)) {
            e.setCancelled(true);
            e.getItem().remove();
            noter(joueur, List.of(objet), "au sol");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void clic(PlayerInteractEvent e) {
        Regles r = e.getItem() == null ? null : regles(e.getPlayer());
        if (r != null && interdit(e.getItem(), r)) {
            e.setCancelled(true);
            passer(e.getPlayer());
        }
    }

    private void plusTard(Player joueur, long ticks) {
        joueur.getScheduler().runDelayed(this.plugin, tache -> passer(joueur), null, ticks);
    }

    /** Tout ce que le joueur porte, et son coffre de l'End. */
    private void passer(Player joueur) {
        Regles r = regles(joueur);
        if (r == null) {
            return;
        }
        noter(joueur, prendre(joueur.getInventory(), r), "inventaire");
        noter(joueur, prendre(joueur.getEnderChest(), r), "coffre de l'End");
    }

    /** Règles du monde du joueur si elles retirent quelque chose, sinon null. Le créatif garde ses objets. */
    private Regles regles(HumanEntity joueur) {
        Regles r = this.plugin.mecaniques().regles(joueur);
        return r != null && r.fabrication && r.fabricationRetirer && joueur.getGameMode() != GameMode.CREATIVE ? r : null;
    }

    private boolean interdit(ItemStack objet, Regles r) {
        return objet != null && r.fabricationInterdite(objet.getType()) && !this.plugin.blocageTemporaire(objet);
    }

    private static boolean vraiCoffre(Inventory inventaire) {
        InventoryHolder porteur = inventaire.getHolder(false);
        return inventaire.getType() == InventoryType.ENDER_CHEST || porteur instanceof BlockInventoryHolder
                || porteur instanceof DoubleChest || porteur instanceof Entity && !(porteur instanceof HumanEntity);
    }

    private List<ItemStack> prendre(Inventory inventaire, Regles r) {
        List<ItemStack> pris = new ArrayList<>(0);
        for (int i = 0, n = inventaire.getSize(); i < n; i++) {
            ItemStack objet = inventaire.getItem(i);
            if (objet == null) {
                continue;
            }
            if (interdit(objet, r)) {
                pris.add(objet.clone());
                inventaire.setItem(i, null);
            } else if (vider(objet, r, pris)) {
                inventaire.setItem(i, objet);
            }
        }
        return pris;
    }

    /** Boîte de Shulker ou sacoche : son contenu aussi. @return vrai si l'objet a changé */
    private boolean vider(ItemStack objet, Regles r, List<ItemStack> pris) {
        int avant = pris.size();
        ItemContainerContents boite = objet.getData(DataComponentTypes.CONTAINER);
        if (boite != null) {
            List<ItemStack> reste = trier(boite.contents(), r, pris, true);
            if (pris.size() > avant) {
                objet.setData(DataComponentTypes.CONTAINER, ItemContainerContents.containerContents(reste));
            }
        }
        BundleContents sacoche = objet.getData(DataComponentTypes.BUNDLE_CONTENTS);
        if (sacoche != null) {
            int debut = pris.size();
            List<ItemStack> reste = trier(sacoche.contents(), r, pris, false);
            if (pris.size() > debut) {
                objet.setData(DataComponentTypes.BUNDLE_CONTENTS, BundleContents.bundleContents(reste));
            }
        }
        return pris.size() > avant;
    }

    private List<ItemStack> trier(List<ItemStack> contenu, Regles r, List<ItemStack> pris, boolean garderPlaces) {
        List<ItemStack> reste = new ArrayList<>(contenu.size());
        for (ItemStack objet : contenu) {
            if (interdit(objet, r)) {
                pris.add(objet.clone());
                if (garderPlaces) {
                    reste.add(ItemStack.empty());
                }
            } else {
                ItemStack copie = objet.clone();
                vider(copie, r, pris);
                reste.add(copie);
            }
        }
        return reste;
    }

    private void noter(Player joueur, List<ItemStack> pris, String lieu) {
        if (pris.isEmpty()) {
            return;
        }
        this.plugin.textes().envoyerObjet(joueur, "mecaniques.retrait", pris.getFirst());
        StringBuilder lignes = new StringBuilder();
        String debut = DATE.format(LocalDateTime.now()) + " | " + joueur.getName() + " | " + joueur.getUniqueId() + " | " + lieu + " | ";
        for (ItemStack objet : pris) {
            lignes.append(debut).append(objet.getAmount()).append(" | ").append(objet.getType().getKey())
                    .append(objet.hasItemMeta() ? objet.getItemMeta().getAsComponentString() : "").append('\n');
        }
        this.plugin.getLogger().info(joueur.getName() + " : " + pris.size() + " objet(s) retiré(s) (" + lieu + "), noté(s) dans objets-retires.txt");
        this.plugin.getServer().getAsyncScheduler().runNow(this.plugin, tache -> ecrire(lignes.toString()));
    }

    private synchronized void ecrire(String lignes) {
        try {
            Files.writeString(this.journal, lignes, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            this.plugin.getLogger().warning("objets-retires.txt non écrit (" + e.getMessage() + ") :\n" + lignes);
        }
    }
}
