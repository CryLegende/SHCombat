package org.Cry_Legende.sHCombat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Protection des nouveaux joueurs : jusqu'à quand (System.currentTimeMillis) chacun ne peut pas être frappé. */
final class Protections {

    private final Map<UUID, Long> jusqua = new ConcurrentHashMap<>();

    void proteger(UUID joueur, long finMillis) {
        this.jusqua.put(joueur, finMillis);
    }

    /** Millisecondes de protection restantes, 0 sans protection (une protection passée est oubliée). */
    long reste(UUID joueur) {
        Long fin = this.jusqua.get(joueur);
        if (fin == null) {
            return 0;
        }
        long reste = fin - System.currentTimeMillis();
        if (reste <= 0) {
            this.jusqua.remove(joueur, fin);
            return 0;
        }
        return reste;
    }

    /** Retire la protection ; vrai si le joueur était encore protégé. */
    boolean retirer(UUID joueur) {
        Long fin = this.jusqua.remove(joueur);
        return fin != null && fin - System.currentTimeMillis() > 0;
    }

    /** Vrai si la protection de ce joueur est toujours celle qui finit à {@code finMillis}. */
    boolean toujours(UUID joueur, long finMillis) {
        Long fin = this.jusqua.get(joueur);
        return fin != null && fin == finMillis;
    }

    void vider() {
        this.jusqua.clear();
    }
}
