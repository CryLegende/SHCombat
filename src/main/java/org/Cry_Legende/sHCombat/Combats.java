package org.Cry_Legende.sHCombat;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Combats en cours. Les coups arrivent sur plusieurs fils à la fois : chaque changement d'un combat passe par une
 * opération atomique de la table. Une seule tâche, une fois par seconde et hors du fil principal, parcourt les joueurs
 * en combat pour la barre d'action et la fin du délai ; un joueur hors combat ne coûte rien.
 */
final class Combats {

    enum Fin {
        DELAI("fin-combat.delai"),
        ADVERSAIRE_MORT("fin-combat.adversaire-mort"),
        MORT("fin-combat.mort"),
        HORS_MONDE("fin-combat.hors-monde"),
        STAFF("fin-combat.staff"),
        DECONNEXION(null);

        final String message;

        Fin(String message) {
            this.message = message;
        }
    }

    /** Barre d'action renvoyée au moins toutes les 2 s : le jeu l'efface au bout de 3 s. */
    private static final long RAPPEL_BARRE_NANOS = 1_900_000_000L;
    /** Durée pendant laquelle la chute qui suit l'arrêt du vol ne blesse pas. */
    private static final long CHUTE_PROTEGEE_NANOS = 10_000_000_000L;

    private final SHCombat plugin;
    private final Map<UUID, Combat> actifs = new ConcurrentHashMap<>();
    /** Joueurs dont le vol a été coupé : leur prochaine chute avant cette heure (nanoTime) ne blesse pas. */
    private final Map<UUID, Long> sansChute = new ConcurrentHashMap<>();

    Combats(SHCombat plugin) {
        this.plugin = plugin;
    }

    Combat combat(UUID joueur) {
        return this.actifs.get(joueur);
    }

    Collection<Combat> tous() {
        return this.actifs.values();
    }

    /** Met {@code joueur} en combat contre {@code adversaire}, ou relance son délai s'il y est déjà. */
    void frapper(Player joueur, Player adversaire) {
        Reglages reglages = this.plugin.reglages();
        long fin = System.nanoTime() + reglages.dureeNanos;
        boolean[] nouveau = {false};
        Combat combat = this.actifs.compute(joueur.getUniqueId(), (id, actuel) -> {
            Combat c = actuel;
            if (c == null) {
                c = new Combat(joueur);
                nouveau[0] = true;
            }
            c.fin = fin;
            c.dernierHorsZone = joueur.getLocation();
            c.adversaires.add(adversaire.getUniqueId());
            c.dernierAdversaire = adversaire.getName();
            return c;
        });
        if (nouveau[0]) {
            entrer(combat, adversaire, reglages);
        }
    }

    private void entrer(Combat combat, Player adversaire, Reglages reglages) {
        Player joueur = combat.joueur;
        this.plugin.textes().envoyer(joueur, "entree-combat", "{adversaire}", adversaire.getName());
        if (!reglages.couperVol && reglages.effetsInterdits.isEmpty()) {
            return;
        }
        // vol et effets se changent sur le fil qui fait vivre le joueur
        joueur.getScheduler().run(this.plugin, tache -> {
            if (this.actifs.get(joueur.getUniqueId()) != combat) {
                return;
            }
            if (reglages.couperVol && joueur.isFlying()) {
                joueur.setFlying(false);
                this.sansChute.put(joueur.getUniqueId(), System.nanoTime() + CHUTE_PROTEGEE_NANOS);
            }
            for (PotionEffectType type : reglages.effetsInterdits) {
                if (joueur.hasPotionEffect(type)) {
                    joueur.removePotionEffect(type);
                }
            }
        }, null);
    }

    /** Vrai (une seule fois) si la chute de ce joueur suit l'arrêt de son vol par le combat. */
    boolean chuteProtegee(UUID joueur) {
        Long jusqua = this.sansChute.remove(joueur);
        return jusqua != null && jusqua - System.nanoTime() > 0;
    }

    /** Termine le combat d'un joueur ; rend le combat terminé, ou null s'il n'était pas en combat. */
    Combat terminer(UUID joueur, Fin raison) {
        Combat combat = this.actifs.remove(joueur);
        if (combat != null) {
            annoncerFin(combat, raison);
        }
        return combat;
    }

    /** Mort d'un joueur : son combat finit, et celui de chaque adversaire dont il était le dernier adversaire. */
    void mort(UUID mort) {
        terminer(mort, Fin.MORT);
        for (Combat combat : this.actifs.values()) {
            if (combat.adversaires.remove(mort) && combat.adversaires.isEmpty()) {
                boolean[] fini = {false};
                this.actifs.computeIfPresent(combat.joueur.getUniqueId(), (id, actuel) -> {
                    if (actuel == combat && actuel.adversaires.isEmpty()) {
                        fini[0] = true;
                        return null;
                    }
                    return actuel;
                });
                if (fini[0]) {
                    annoncerFin(combat, Fin.ADVERSAIRE_MORT);
                }
            }
        }
    }

    /**
     * Tâche de chaque seconde : barre d'action quand la seconde affichée change (ou toutes les 2 s si elle ne change pas,
     * pour un joueur frappé plus d'une fois par seconde : le jeu efface la barre au bout de 3 s), fin des délais passés.
     * Un joueur déconnecté n'est jamais retiré ici : sa déconnexion passe par l'événement de départ, qui le sanctionne.
     */
    void chaqueSeconde() {
        if (this.actifs.isEmpty()) {
            if (!this.sansChute.isEmpty()) {
                purgerChutes();
            }
            return;
        }
        Reglages reglages = this.plugin.reglages();
        Textes textes = this.plugin.textes();
        long maintenant = System.nanoTime();
        for (Combat combat : this.actifs.values()) {
            try {
                seconde(combat, maintenant, reglages, textes);
            } catch (RuntimeException e) {
                this.plugin.getLogger().warning("Combat de " + combat.joueur.getName() + " : " + e);
            }
        }
        if (!this.sansChute.isEmpty()) {
            purgerChutes();
        }
    }

    private void seconde(Combat combat, long maintenant, Reglages reglages, Textes textes) {
        int secondes = combat.secondesRestantes(maintenant);
        if (secondes <= 0) {
            boolean[] fini = {false};
            this.actifs.computeIfPresent(combat.joueur.getUniqueId(), (cle, actuel) -> {
                if (actuel == combat && actuel.fin - maintenant <= 0) {
                    fini[0] = true;
                    return null;
                }
                return actuel;
            });
            if (fini[0]) {
                annoncerFin(combat, Fin.DELAI);
            }
            return;
        }
        if (reglages.barreAction && combat.joueur.isConnected() && (secondes != combat.secondeAffichee
                || maintenant - combat.derniereBarre >= RAPPEL_BARRE_NANOS)) {
            combat.secondeAffichee = secondes;
            combat.derniereBarre = maintenant;
            Component barre = textes.barre(secondes);
            if (barre != null) {
                combat.joueur.sendActionBar(barre);
            }
        }
        // un pas trop petit pour être signalé par le jeu peut faire entrer dans une zone sans combat : vérifié ici
        if (reglages.zones && combat.dernierHorsZone != null && combat.joueur.isConnected()
                && this.plugin.zones().sansCombat(combat.joueur, combat.joueur.getLocation())) {
            combat.joueur.getScheduler().run(this.plugin, tache -> this.plugin.interdits().ramener(combat.joueur), null);
        }
    }

    private void purgerChutes() {
        long maintenant = System.nanoTime();
        this.sansChute.values().removeIf(jusqua -> jusqua - maintenant <= 0);
    }

    private void annoncerFin(Combat combat, Fin raison) {
        if (raison == Fin.DECONNEXION || !combat.joueur.isConnected()) {
            return;
        }
        Textes textes = this.plugin.textes();
        if (this.plugin.reglages().barreAction) {
            Component fin = textes.barreFin();
            if (fin != null) {
                combat.joueur.sendActionBar(fin);
            }
        }
        textes.envoyer(combat.joueur, raison.message);
    }

    void oublier(UUID joueur) {
        this.sansChute.remove(joueur);
    }

    /** Arrêt du plugin : tout est oublié, sans message. */
    void vider() {
        this.actifs.clear();
        this.sansChute.clear();
    }
}
