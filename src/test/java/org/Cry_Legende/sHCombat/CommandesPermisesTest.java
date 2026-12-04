package org.Cry_Legende.sHCombat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandesPermisesTest {

    @Test
    void leNomEstLuSansSlashArgumentsNiEspaceDeNoms() {
        assertEquals("msg", CommandesPermises.nom("/msg Bob salut"));
        assertEquals("msg", CommandesPermises.nom("/Minecraft:MSG Bob"));
        assertEquals("spawn", CommandesPermises.nom("/spawn"));
        assertEquals("r", CommandesPermises.nom("/R"));
        assertEquals("", CommandesPermises.nom("/"));
    }

    @Test
    void seulesLesCommandesDeLaListePassent() {
        CommandesPermises permises = new CommandesPermises(List.of("msg", "/r", " Reply "));
        assertTrue(permises.permise("/msg Bob salut"));
        assertTrue(permises.permise("/essentials:msg Bob"));
        assertTrue(permises.permise("/r ok"));
        assertTrue(permises.permise("/REPLY ok"));
        assertFalse(permises.permise("/msgtoggle"));
        assertFalse(permises.permise("/spawn"));
        assertFalse(permises.permise("/rtp"));
    }
}
