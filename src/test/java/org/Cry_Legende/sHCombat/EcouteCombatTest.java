package org.Cry_Legende.sHCombat;

import org.bukkit.event.player.PlayerKickEvent.Cause;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcouteCombatTest {

    @Test
    void unPaquetInterditNeSauvePasDuCombat() {
        assertTrue(EcouteCombat.parSonClient(Cause.ILLEGAL_ACTION));
        assertTrue(EcouteCombat.parSonClient(Cause.INVALID_PLAYER_MOVEMENT));
        assertTrue(EcouteCombat.parSonClient(Cause.SELF_INTERACTION));
        assertTrue(EcouteCombat.parSonClient(Cause.DUPLICATE_LOGIN));
    }

    @Test
    void uneSanctionOuLeServeurNeComptePas() {
        for (Cause cause : new Cause[]{Cause.KICK_COMMAND, Cause.BANNED, Cause.IP_BANNED, Cause.PLUGIN, Cause.WHITELIST,
                Cause.RESTART_COMMAND, Cause.TIMEOUT, Cause.FLYING_PLAYER, Cause.IDLING, Cause.UNKNOWN}) {
            assertFalse(EcouteCombat.parSonClient(cause), cause.name());
        }
    }
}
