package org.Cry_Legende.sHCombat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FautesTest {

    private static final long TRENTE_JOURS = 30 * 86_400_000L;

    @Test
    void lesFautesSansDatePartentDAujourdhuiEtLesVieillesSOublient(@TempDir Path dossier) throws Exception {
        UUID ancien = UUID.randomUUID();
        UUID date = UUID.randomUUID();
        File fichier = dossier.resolve("fautes.yml").toFile();
        long vieux = System.currentTimeMillis() - TRENTE_JOURS - 1000;
        long recent = System.currentTimeMillis() - 1000;
        Files.writeString(fichier.toPath(), ancien + ":\n  nom: A\n  fautes: 2\n" + date + ":\n  nom: B\n  fautes: 2\n  dates:\n  - "
                + vieux + "\n  - " + recent + "\n", StandardCharsets.UTF_8);
        Fautes fautes = new Fautes(fichier, Logger.getGlobal(), () -> TRENTE_JOURS);
        assertTrue(fautes.charger());
        assertEquals(2, fautes.fautes(ancien));
        assertEquals(1, fautes.fautes(date));
        assertEquals(2, fautes.ajouter(date, "B"));
        fautes.enregistrer();
        Fautes relues = new Fautes(fichier, Logger.getGlobal(), () -> TRENTE_JOURS);
        assertFalse(relues.charger());
        assertEquals(2, relues.fautes(ancien));
        assertEquals(2, relues.fautes(date));
        assertEquals(2, relues.remettreAZero(date));
        assertEquals(0, relues.fautes(date));
    }

    @Test
    void zeroNOublieJamais(@TempDir Path dossier) throws Exception {
        UUID id = UUID.randomUUID();
        File fichier = dossier.resolve("fautes.yml").toFile();
        Files.writeString(fichier.toPath(), id + ":\n  nom: A\n  fautes: 1\n  dates:\n  - 1\n", StandardCharsets.UTF_8);
        Fautes fautes = new Fautes(fichier, Logger.getGlobal(), () -> 0);
        fautes.charger();
        assertEquals(1, fautes.fautes(id));
    }

    @Test
    void uneRafaleDeLaMemeCommandeSeTait() {
        Rappels rappels = new Rappels();
        UUID id = UUID.randomUUID();
        assertTrue(rappels.peutRefuser(id, "spawn", 3_000_000_000L));
        assertFalse(rappels.peutRefuser(id, "spawn", 3_000_000_000L));
        assertTrue(rappels.peutRefuser(id, "home", 3_000_000_000L));
        assertTrue(rappels.peutRefuser(id, "spawn", 3_000_000_000L));
    }
}
