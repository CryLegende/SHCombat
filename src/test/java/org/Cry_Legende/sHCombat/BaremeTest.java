package org.Cry_Legende.sHCombat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaremeTest {

    private static Map<String, Object> palier(Object aPartirDe, String... commandes) {
        Map<String, Object> palier = new LinkedHashMap<>();
        palier.put("a-partir-de", aPartirDe);
        palier.put("commandes", List.of(commandes));
        return palier;
    }

    @Test
    void chaquePalierVautJusquauSuivantEtLeDernierAuDela() {
        List<String> erreurs = new ArrayList<>();
        Bareme bareme = Bareme.lire(List.of(
                palier(6, "tempban 1d"),
                palier(1, "avertissement"),
                palier(3, "tempban 30m"),
                palier(2, "tempban 3m")), erreurs);
        assertTrue(erreurs.isEmpty());
        assertEquals(List.of("avertissement"), bareme.commandesPour(1));
        assertEquals(List.of("tempban 3m"), bareme.commandesPour(2));
        assertEquals(List.of("tempban 30m"), bareme.commandesPour(3));
        assertEquals(List.of("tempban 30m"), bareme.commandesPour(5));
        assertEquals(List.of("tempban 1d"), bareme.commandesPour(6));
        assertEquals(List.of("tempban 1d"), bareme.commandesPour(42));
    }

    @Test
    void sousLePremierPalierRienNeSeLance() {
        Bareme bareme = Bareme.lire(List.of(palier(3, "ban")), new ArrayList<>());
        assertEquals(List.of(), bareme.commandesPour(1));
        assertEquals(List.of(), bareme.commandesPour(2));
        assertEquals(List.of("ban"), bareme.commandesPour(3));
    }

    @Test
    void unPalierSansNombreValideEstIgnoreEtSignale() {
        List<String> erreurs = new ArrayList<>();
        Bareme bareme = Bareme.lire(List.of(palier("deux", "x"), palier(0, "y"), palier("4", "z")), erreurs);
        assertEquals(2, erreurs.size());
        assertEquals(1, bareme.paliers().size());
        assertEquals(List.of("z"), bareme.commandesPour(4));
    }

    @Test
    void unPalierVidePeutArreterLesSanctions() {
        Bareme bareme = Bareme.lire(List.of(palier(1, "a"), palier(11)), new ArrayList<>());
        assertEquals(List.of("a"), bareme.commandesPour(10));
        assertEquals(List.of(), bareme.commandesPour(11));
    }
}
