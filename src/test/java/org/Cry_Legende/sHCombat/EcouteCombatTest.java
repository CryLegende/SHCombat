package org.Cry_Legende.sHCombat;

import org.bukkit.event.player.PlayerKickEvent.Cause;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcouteCombatTest {

    @Test
    void unProxyQuiSArreteNEstPasUneFuite() throws IOException {
        InetSocketAddress adresse;
        try (ServerSocket proxy = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            adresse = Reglages.adresse("127.0.0.1:" + proxy.getLocalPort());
            assertFalse(EcouteCombat.proxyArrete(adresse), "le proxy est là : le joueur a fui");
        }
        assertTrue(EcouteCombat.proxyArrete(adresse), "le proxy a fermé son port");
        assertFalse(EcouteCombat.proxyArrete(null), "pas de contrôle demandé");
        for (String faux : new String[]{"", "127.0.0.1", ":25565", "127.0.0.1:port", "127.0.0.1:99999"}) {
            assertNull(Reglages.adresse(faux), faux);
        }
    }

    @Test
    void unPaquetInterditNeSauvePasDuCombat() {
        assertTrue(EcouteCombat.parSonClient(Cause.SELF_INTERACTION));
        assertTrue(EcouteCombat.parSonClient(Cause.ILLEGAL_CHARACTERS));
        assertTrue(EcouteCombat.parSonClient(Cause.DUPLICATE_LOGIN));
    }

    /**
     * Client 1.21.3 (deux positions dans un tick), numéro d'une entité de plugin pris par un objet au sol, touche « jeter » gardée
     * pendant un gel de la connexion, commande répétée.
     */
    @Test
    void unJoueurHonneteExpulseParLeServeurNEstPasPuni() {
        for (Cause cause : new Cause[]{Cause.INVALID_PLAYER_MOVEMENT, Cause.INVALID_VEHICLE_MOVEMENT, Cause.INVALID_ENTITY_ATTACKED,
                Cause.ILLEGAL_ACTION, Cause.SPAM}) {
            assertFalse(EcouteCombat.parSonClient(cause), cause.name());
        }
    }

    @Test
    void uneSanctionOuLeServeurNeComptePas() {
        for (Cause cause : new Cause[]{Cause.KICK_COMMAND, Cause.BANNED, Cause.IP_BANNED, Cause.PLUGIN, Cause.WHITELIST,
                Cause.RESTART_COMMAND, Cause.TIMEOUT, Cause.FLYING_PLAYER, Cause.IDLING, Cause.UNKNOWN}) {
            assertFalse(EcouteCombat.parSonClient(cause), cause.name());
        }
    }
}
