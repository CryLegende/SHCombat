package org.Cry_Legende.sHCombat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Espace les messages de refus : au plus un message de chaque sorte par délai et par joueur. */
final class Rappels {

    enum Sorte {
        COMMANDE, VOL, EFFET, ZONE, TELEPORTATION, PROTEGE
    }

    private final Map<UUID, long[]> derniers = new ConcurrentHashMap<>();

    /** Vrai si le message peut partir maintenant (et le note comme parti). */
    boolean peutEnvoyer(UUID joueur, Sorte sorte, long delaiNanos) {
        long maintenant = System.nanoTime();
        long[] parSorte = this.derniers.computeIfAbsent(joueur, j -> new long[Sorte.values().length]);
        long dernier = parSorte[sorte.ordinal()];
        if (dernier != 0 && maintenant - dernier < delaiNanos) {
            return false;
        }
        parSorte[sorte.ordinal()] = maintenant;
        return true;
    }

    void oublier(UUID joueur) {
        this.derniers.remove(joueur);
    }

    void vider() {
        this.derniers.clear();
    }
}
