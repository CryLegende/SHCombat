package org.Cry_Legende.sHCombat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatTest {

    private static final long S = 1_000_000_000L;

    @Test
    void lesSecondesRestantesSontArrondiesAuDessus() {
        long fin = 1_000 * S;
        assertEquals(15, Combat.secondesRestantes(fin, fin - 15 * S));
        assertEquals(15, Combat.secondesRestantes(fin, fin - 14 * S - 1));
        assertEquals(14, Combat.secondesRestantes(fin, fin - 14 * S));
        assertEquals(1, Combat.secondesRestantes(fin, fin - 1));
        assertEquals(0, Combat.secondesRestantes(fin, fin));
        assertEquals(0, Combat.secondesRestantes(fin, fin + 5 * S));
    }

    @Test
    void lHorlogeQuiRepasseParZeroNeChangeRien() {
        long fin = Long.MIN_VALUE + 3 * S;
        assertEquals(5, Combat.secondesRestantes(fin, Long.MAX_VALUE - 2 * S + 1));
    }
}
