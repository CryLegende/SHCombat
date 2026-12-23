package org.Cry_Legende.sHCombat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Espace les messages de refus : au plus un message de chaque sorte par délai et par joueur. Les commandes font exception :
 * chaque commande refusée le dit, seule une rafale de la même commande se tait.
 */
final class Rappels {

    enum Sorte {
        VOL, EFFET, ZONE, TELEPORTATION, PROTEGE
    }

    private final Map<UUID, long[]> derniers = new ConcurrentHashMap<>();
    /** La dernière commande dont le refus a été dit, et quand. */
    private final Map<UUID, Refus> commandes = new ConcurrentHashMap<>();

    private record Refus(String commande, long nanos) {
    }

    /** Vrai si le refus de cette commande se dit : une autre commande, ou la même après {@code rafaleNanos}. */
    boolean peutRefuser(UUID joueur, String commande, long rafaleNanos) {
        long maintenant = System.nanoTime();
        Refus dernier = this.commandes.get(joueur);
        if (dernier != null && dernier.commande().equalsIgnoreCase(commande) && maintenant - dernier.nanos() < rafaleNanos) {
            return false;
        }
        this.commandes.put(joueur, new Refus(commande, maintenant));
        return true;
    }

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
        this.commandes.remove(joueur);
    }

    void vider() {
        this.derniers.clear();
        this.commandes.clear();
    }
}
