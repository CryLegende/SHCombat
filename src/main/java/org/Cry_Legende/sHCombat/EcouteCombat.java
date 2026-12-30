package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Entrée et sortie du combat : coups, morts, déconnexions, changements de monde, protection des nouveaux joueurs. */
final class EcouteCombat implements Listener {

    private final SHCombat plugin;
    /** Joueurs tués par la déconnexion en combat, le temps de leur événement de mort (message de mort). */
    private final Set<UUID> tuesEnPartant = ConcurrentHashMap.newKeySet();
    /** Joueurs que le serveur vient d'expulser pour un paquet qu'un client normal n'envoie jamais, jusqu'à leur départ. */
    private final Set<UUID> expulsesParLeurClient = ConcurrentHashMap.newKeySet();

    EcouteCombat(SHCombat plugin) {
        this.plugin = plugin;
    }

    // ---- Protection des nouveaux joueurs ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void arrivee(PlayerJoinEvent event) {
        Player joueur = event.getPlayer();
        long duree = this.plugin.reglages().protectionMillis;
        if (duree <= 0 || joueur.hasPlayedBefore()) {
            return;
        }
        long fin = System.currentTimeMillis() + duree;
        this.plugin.protections().proteger(joueur.getUniqueId(), fin);
        joueur.getScheduler().runDelayed(this.plugin, tache -> {
            if (this.plugin.protections().toujours(joueur.getUniqueId(), fin)) {
                this.plugin.protections().retirer(joueur.getUniqueId());
                if (this.plugin.reglages().mondeDeCombat(joueur.getWorld().getName())) {
                    this.plugin.textes().envoyer(joueur, "nouveaux-joueurs.fin-delai");
                }
            }
        }, null, Math.max(1, duree / 50));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void protegerNouveau(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victime)
                || !(event.getDamageSource().getCausingEntity() instanceof Player attaquant)
                || attaquant == victime
                || !this.plugin.reglages().mondeDeCombat(victime.getWorld().getName())) {
            return;
        }
        Protections protections = this.plugin.protections();
        if (protections.retirer(attaquant.getUniqueId())) {
            this.plugin.textes().envoyer(attaquant, "nouveaux-joueurs.fin-attaque");
        }
        if (protections.reste(victime.getUniqueId()) > 0) {
            event.setCancelled(true);
            if (this.plugin.rappels().peutEnvoyer(attaquant.getUniqueId(), Rappels.Sorte.PROTEGE,
                    this.plugin.reglages().rappelNanos)) {
                this.plugin.textes().envoyer(attaquant, "nouveaux-joueurs.protege");
            }
        }
    }

    // ---- Mise en combat ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void coup(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victime)) {
            return;
        }
        Reglages reglages = this.plugin.reglages();
        if (!reglages.mondeDeCombat(victime.getWorld().getName())) {
            return;
        }
        Player attaquant = attaquant(event.getDamager(), reglages);
        if (attaquant == null || (attaquant == victime && !reglages.soiMeme)) {
            return;
        }
        mettreEnCombat(victime, attaquant, reglages);
    }

    /** L'hameçon d'une canne à pêche accroche un joueur sans lui faire de dégâts : c'est l'accroche qui met en combat. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hamecon(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof FishHook hamecon) || !(event.getHitEntity() instanceof Player victime)
                || !(hamecon.getShooter() instanceof Player pecheur) || pecheur == victime) {
            return;
        }
        Reglages reglages = this.plugin.reglages();
        if (!reglages.cannePeche || !reglages.mondeDeCombat(victime.getWorld().getName())) {
            return;
        }
        // même règle que pour un coup : le pêcheur perd sa protection, un nouveau joueur protégé n'est pas accroché
        Protections protections = this.plugin.protections();
        if (protections.retirer(pecheur.getUniqueId())) {
            this.plugin.textes().envoyer(pecheur, "nouveaux-joueurs.fin-attaque");
        }
        if (protections.reste(victime.getUniqueId()) > 0) {
            if (this.plugin.rappels().peutEnvoyer(pecheur.getUniqueId(), Rappels.Sorte.PROTEGE, reglages.rappelNanos)) {
                this.plugin.textes().envoyer(pecheur, "nouveaux-joueurs.protege");
            }
            return;
        }
        mettreEnCombat(victime, pecheur, reglages);
    }

    private void mettreEnCombat(Player victime, Player attaquant, Reglages reglages) {
        if (reglages.tpsMinimum > 0 && Bukkit.getTPS()[0] < reglages.tpsMinimum) {
            return;
        }
        if (!victime.hasPermission("shcombat.bypass")) {
            this.plugin.combats().frapper(victime, attaquant);
        }
        if (attaquant != victime && !attaquant.hasPermission("shcombat.bypass")
                && reglages.mondeDeCombat(attaquant.getWorld().getName())) {
            this.plugin.combats().frapper(attaquant, victime);
        }
    }

    /** Joueur responsable d'un coup selon ce qui met en combat dans config.yml, ou null. */
    static Player attaquant(Entity source, Reglages reglages) {
        if (source instanceof Player joueur) {
            return reglages.coups ? joueur : null;
        }
        if (source instanceof FishHook hamecon) {
            return reglages.cannePeche && hamecon.getShooter() instanceof Player joueur ? joueur : null;
        }
        if (source instanceof Projectile projectile) {
            return reglages.projectiles && !reglages.projectilesIgnores.contains(projectile.getType())
                    && projectile.getShooter() instanceof Player joueur ? joueur : null;
        }
        if (source instanceof AreaEffectCloud nuage) {
            return reglages.projectiles && nuage.getSource() instanceof Player joueur ? joueur : null;
        }
        if (source instanceof TNTPrimed tnt) {
            return reglages.tnt && tnt.getSource() instanceof Player joueur ? joueur : null;
        }
        if (source instanceof Tameable animal) {
            return reglages.animaux && animal.getOwner() instanceof Player joueur ? joueur : null;
        }
        return null;
    }

    // ---- Sorties du combat ----

    /**
     * Le serveur expulse lui-même un client qui lui envoie un paquet qu'aucun client normal n'envoie (un coup porté à soi-même, un
     * caractère interdit). Un client modifié le fait exprès : pour le combat, c'est une déconnexion comme une autre.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void expulsion(PlayerKickEvent event) {
        if (parSonClient(event.getCause())) {
            this.expulsesParLeurClient.add(event.getPlayer().getUniqueId());
        }
    }

    /**
     * Vrai pour une expulsion que seul un client modifié, ou une seconde connexion du même compte, peut provoquer. Un déplacement
     * refusé, une entité « invalide » frappée, des objets jetés trop vite ou des messages trop rapprochés arrivent aussi à un joueur
     * honnête (ancienne version traduite, entité envoyée par un plugin, connexion qui se débloque d'un coup) : il n'est ni tué ni
     * sanctionné.
     */
    static boolean parSonClient(PlayerKickEvent.Cause cause) {
        return switch (cause) {
            case INVALID_PAYLOAD, INVALID_COOKIE, ILLEGAL_CHARACTERS, TOO_MANY_PENDING_CHATS, SELF_INTERACTION, DUPLICATE_LOGIN -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void messageDeMort(PlayerDeathEvent event) {
        if (this.tuesEnPartant.contains(event.getPlayer().getUniqueId())) {
            event.deathMessage(this.plugin.textes().composant("deconnexion.message-mort",
                    "{joueur}", event.getPlayer().getName()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void mort(PlayerDeathEvent event) {
        this.plugin.combats().mort(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void changementDeMonde(PlayerChangedWorldEvent event) {
        Player joueur = event.getPlayer();
        if (!this.plugin.reglages().mondeDeCombat(joueur.getWorld().getName())) {
            this.plugin.combats().terminer(joueur.getUniqueId(), Combats.Fin.HORS_MONDE);
        }
    }

    /**
     * Le proxy ferme son port avant de couper ses joueurs : s'il ne répond plus, c'est lui qui s'arrête, et le joueur ne fuit pas. Sur la
     * même machine, la réponse vient en moins d'un dixième de milliseconde.
     *
     * @param adresse adresse du proxy vue de ce serveur, ou {@code null} : pas de contrôle
     */
    static boolean proxyArrete(InetSocketAddress adresse) {
        if (adresse == null) {
            return false;
        }
        try (Socket essai = new Socket()) {
            essai.connect(adresse, 50);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * Déconnexion. En combat, le joueur est tué avant que les autres plugins n'enregistrent ses données (LOWEST) : ce
     * qu'ils enregistrent est l'état d'après la mort.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void depart(PlayerQuitEvent event) {
        Player joueur = event.getPlayer();
        UUID id = joueur.getUniqueId();
        this.plugin.rappels().oublier(id);
        this.plugin.combats().oublier(id);
        this.plugin.protections().retirer(id);
        boolean parSonClient = this.expulsesParLeurClient.remove(id);
        Combat combat = this.plugin.combats().terminer(id, Combats.Fin.DECONNEXION);
        if (combat == null || this.plugin.getServer().isStopping()) {
            return;
        }
        Reglages reglages = this.plugin.reglages();
        if (event.getReason() == PlayerQuitEvent.QuitReason.KICKED && !reglages.punirExpulsion && !parSonClient) {
            return;
        }
        if (!parSonClient && proxyArrete(reglages.proxy)) {
            this.plugin.getLogger().info(joueur.getName() + " est parti en combat parce que le proxy s'arrête : rien n'est compté.");
            return;
        }
        boolean tue = reglages.tuer && !joueur.isDead();
        for (UUID adversaire : combat.adversaires) {
            Combat sien = this.plugin.combats().combat(adversaire);
            if (sien != null) {
                this.plugin.textes().envoyer(sien.joueur, tue ? "deconnexion.adversaires" : "deconnexion.adversaires-sans-mort",
                        "{joueur}", joueur.getName());
            }
        }
        if (tue) {
            this.tuesEnPartant.add(id);
            try {
                joueur.setHealth(0.0);
            } finally {
                this.tuesEnPartant.remove(id);
            }
        }
        int fautes = this.plugin.fautes().ajouter(id, joueur.getName());
        this.plugin.enregistrerFautes();

        List<String> commandes = new ArrayList<>(reglages.commandesDeconnexion);
        commandes.addAll(reglages.bareme.commandesPour(fautes));
        if (commandes.isEmpty()) {
            return;
        }
        String adversaire = combat.dernierAdversaire == null ? "?" : combat.dernierAdversaire;
        List<String> lancees = commandes.stream().map(c -> c
                .replace("{joueur}", joueur.getName())
                .replace("{fautes}", String.valueOf(fautes))
                .replace("{adversaire}", adversaire)).toList();
        this.plugin.getServer().getGlobalRegionScheduler().run(this.plugin, tache -> {
            for (String commande : lancees) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), commande.startsWith("/") ? commande.substring(1) : commande);
            }
        });
    }
}
