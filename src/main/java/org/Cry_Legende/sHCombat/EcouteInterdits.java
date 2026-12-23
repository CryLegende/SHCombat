package org.Cry_Legende.sHCombat;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.PotionContents;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Interdits pendant le combat. Chaque gestionnaire commence par chercher le joueur dans la table des combats : pour un
 * joueur hors combat, rien d'autre n'est fait.
 */
final class EcouteInterdits implements Listener {

    private final SHCombat plugin;

    EcouteInterdits(SHCombat plugin) {
        this.plugin = plugin;
    }

    private boolean enCombat(Player joueur) {
        return this.plugin.combats().combat(joueur.getUniqueId()) != null;
    }

    private boolean rappel(Player joueur, Rappels.Sorte sorte) {
        return this.plugin.rappels().peutEnvoyer(joueur.getUniqueId(), sorte, this.plugin.reglages().rappelNanos);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void commande(PlayerCommandPreprocessEvent event) {
        Player joueur = event.getPlayer();
        if (!enCombat(joueur) || this.plugin.reglages().commandesPermises.permise(event.getMessage())) {
            return;
        }
        event.setCancelled(true);
        String commande = CommandesPermises.nom(event.getMessage());
        if (this.plugin.rappels().peutRefuser(joueur.getUniqueId(), commande, this.plugin.reglages().rafaleNanos)) {
            this.plugin.textes().envoyer(joueur, "refus.commande", "{commande}", commande);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void vol(PlayerToggleFlightEvent event) {
        Player joueur = event.getPlayer();
        if (!event.isFlying() || !this.plugin.reglages().couperVol || !enCombat(joueur)) {
            return;
        }
        event.setCancelled(true);
        if (rappel(joueur, Rappels.Sorte.VOL)) {
            this.plugin.textes().envoyer(joueur, "refus.vol");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void chute(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof Player joueur
                && this.plugin.combats().chuteProtegee(joueur.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void effet(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player joueur)
                || (event.getAction() != EntityPotionEffectEvent.Action.ADDED
                && event.getAction() != EntityPotionEffectEvent.Action.CHANGED)) {
            return;
        }
        PotionEffect nouveau = event.getNewEffect();
        if (nouveau == null || !this.plugin.reglages().effetsInterdits.contains(nouveau.getType()) || !enCombat(joueur)) {
            return;
        }
        event.setCancelled(true);
        if (rappel(joueur, Rappels.Sorte.EFFET)) {
            this.plugin.textes().envoyerEffet(joueur, "refus.effet", nouveau.getType());
        }
    }

    /** Une potion qui donnerait un effet interdit ne se boit pas : le joueur la garde. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void boire(PlayerItemConsumeEvent event) {
        Player joueur = event.getPlayer();
        if (this.plugin.reglages().effetsInterdits.isEmpty() || !enCombat(joueur)) {
            return;
        }
        PotionContents contenu = event.getItem().getData(DataComponentTypes.POTION_CONTENTS);
        if (contenu == null) {
            return;
        }
        for (PotionEffect effet : contenu.allEffects()) {
            PotionEffectType type = effet.getType();
            if (this.plugin.reglages().effetsInterdits.contains(type)) {
                event.setCancelled(true);
                if (rappel(joueur, Rappels.Sorte.EFFET)) {
                    this.plugin.textes().envoyerEffet(joueur, "refus.effet", type);
                }
                return;
            }
        }
    }

    /**
     * Entrée dans une zone sans combat : refusée, le joueur est repoussé. Rien à faire tant qu'il reste dans le même bloc.
     * Un joueur déjà dedans (entré par un pas trop petit pour être signalé) est ramené au dernier endroit hors zone.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void deplacement(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) {
            return;
        }
        Player joueur = event.getPlayer();
        Reglages reglages = this.plugin.reglages();
        Combat combat = this.plugin.combats().combat(joueur.getUniqueId());
        if (!reglages.zones || combat == null) {
            return;
        }
        Zones zones = this.plugin.zones();
        Location depart = event.getFrom();
        Location arrivee = event.getTo();
        if (!zones.sansCombat(joueur, arrivee)) {
            combat.dernierHorsZone = arrivee.clone();
            return;
        }
        if (!zones.sansCombat(joueur, depart)) {
            event.setCancelled(true);
            repousser(joueur, depart, arrivee, reglages);
        } else {
            Location dehors = combat.dernierHorsZone;
            if (dehors == null) {
                return;
            }
            event.setTo(regard(dehors, arrivee));
            repousser(joueur, dehors, arrivee, reglages);
        }
        if (rappel(joueur, Rappels.Sorte.ZONE)) {
            this.plugin.textes().envoyer(joueur, "refus.zone");
        }
    }

    /** Ramène hors de la zone sans combat un joueur en combat qui s'y trouve (vérification de chaque seconde). */
    void ramener(Player joueur) {
        Combat combat = this.plugin.combats().combat(joueur.getUniqueId());
        Reglages reglages = this.plugin.reglages();
        Location dehors = combat == null ? null : combat.dernierHorsZone;
        Location ici = joueur.getLocation();
        if (dehors == null || !reglages.zones || !this.plugin.zones().sansCombat(joueur, ici)) {
            return;
        }
        if (joueur.isInsideVehicle()) {
            joueur.leaveVehicle();
        }
        joueur.teleport(regard(dehors, ici), PlayerTeleportEvent.TeleportCause.PLUGIN);
        repousser(joueur, dehors, ici, reglages);
        if (rappel(joueur, Rappels.Sorte.ZONE)) {
            this.plugin.textes().envoyer(joueur, "refus.zone");
        }
    }

    /** {@code lieu} avec le regard (yaw, pitch) de {@code regard}. */
    private static Location regard(Location lieu, Location regard) {
        Location copie = lieu.clone();
        copie.setYaw(regard.getYaw());
        copie.setPitch(regard.getPitch());
        return copie;
    }

    /**
     * Entrée dans une zone sans combat sur une monture ou dans un véhicule (pas de déplacement du joueur lui-même) : le
     * joueur en combat est descendu et remis où était le véhicule, puis repoussé. Rien à faire sans combat en cours.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void vehicule(VehicleMoveEvent event) {
        if (this.plugin.combats().tous().isEmpty()) {
            return;
        }
        Reglages reglages = this.plugin.reglages();
        Location depart = event.getFrom();
        Location arrivee = event.getTo();
        if (!reglages.zones || (depart.getBlockX() == arrivee.getBlockX() && depart.getBlockY() == arrivee.getBlockY()
                && depart.getBlockZ() == arrivee.getBlockZ()) || !reglages.mondeDeCombat(arrivee.getWorld().getName())) {
            return;
        }
        Vehicle vehicule = event.getVehicle();
        Zones zones = this.plugin.zones();
        for (Entity passager : vehicule.getPassengers()) {
            if (!(passager instanceof Player joueur) || !enCombat(joueur)
                    || !zones.sansCombat(joueur, arrivee) || zones.sansCombat(joueur, depart)) {
                continue;
            }
            vehicule.removePassenger(joueur);
            joueur.teleport(regard(depart, joueur.getLocation()), PlayerTeleportEvent.TeleportCause.PLUGIN);
            repousser(joueur, depart, arrivee, reglages);
            if (rappel(joueur, Rappels.Sorte.ZONE)) {
                this.plugin.textes().envoyer(joueur, "refus.zone");
            }
        }
    }

    /**
     * Recul donné au tick suivant : le renvoi du joueur à sa position d'avant (déplacement annulé, téléportation) remet sa
     * vitesse à zéro, un recul donné tout de suite serait perdu.
     */
    private void repousser(Player joueur, Location depart, Location arrivee, Reglages reglages) {
        Vector direction = depart.toVector().subtract(arrivee.toVector()).setY(0);
        if (direction.lengthSquared() < 1.0E-6) {
            direction = joueur.getLocation().getDirection().multiply(-1).setY(0);
        }
        if (direction.lengthSquared() < 1.0E-6) {
            return;
        }
        Vector recul = direction.normalize().multiply(reglages.recul).setY(reglages.reculHauteur);
        joueur.getScheduler().runDelayed(this.plugin, tache -> joueur.setVelocity(recul), null, 1L);
    }

    /**
     * Téléportation vers un lieu sans combat (zone sans combat, monde sans combat) : refusée, sauf causes permises. Une
     * téléportation permise dans une zone laisse le joueur y rester ; ailleurs, l'arrivée devient le dernier endroit hors
     * zone.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void teleportation(PlayerTeleportEvent event) {
        Player joueur = event.getPlayer();
        Combat combat = this.plugin.combats().combat(joueur.getUniqueId());
        Location arrivee = event.getTo();
        if (combat == null || arrivee.getWorld() == null) {
            return;
        }
        Reglages reglages = this.plugin.reglages();
        boolean horsMonde = !reglages.mondeDeCombat(arrivee.getWorld().getName());
        boolean zone = !horsMonde && reglages.zones && this.plugin.zones().sansCombat(joueur, arrivee);
        if ((horsMonde || zone) && reglages.teleportations && !reglages.causesPermises.contains(event.getCause())) {
            event.setCancelled(true);
            if (rappel(joueur, Rappels.Sorte.TELEPORTATION)) {
                this.plugin.textes().envoyer(joueur, "refus.teleportation");
            }
            return;
        }
        if (!horsMonde) {
            combat.dernierHorsZone = zone ? null : arrivee.clone();
        }
    }
}
