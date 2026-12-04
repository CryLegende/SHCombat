package org.Cry_Legende.sHCombat;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Combat en cours d'un joueur. Écrit par les fils qui reçoivent les coups, lu par la tâche de chaque seconde. */
final class Combat {

    final Player joueur;
    /** Fin du combat, en System.nanoTime(). */
    volatile long fin;
    final Set<UUID> adversaires = ConcurrentHashMap.newKeySet();
    volatile String dernierAdversaire;
    /**
     * Dernier endroit connu hors des zones sans combat, où le joueur est ramené s'il s'y retrouve ; null après une
     * téléportation permise dans une zone (il peut alors y rester).
     */
    volatile Location dernierHorsZone;
    /** Seconde affichée dans la barre d'action ; seule la tâche de chaque seconde la lit et l'écrit. */
    int secondeAffichee = -1;
    /** Dernier envoi de la barre d'action (System.nanoTime()), même fil que secondeAffichee. */
    long derniereBarre;

    Combat(Player joueur) {
        this.joueur = joueur;
    }

    /** Secondes restantes à {@code maintenant}, arrondies au-dessus : 0 quand le délai est passé. */
    int secondesRestantes(long maintenant) {
        return secondesRestantes(this.fin, maintenant);
    }

    static int secondesRestantes(long fin, long maintenant) {
        long reste = fin - maintenant;
        return reste <= 0 ? 0 : (int) ((reste + 999_999_999L) / 1_000_000_000L);
    }
}
