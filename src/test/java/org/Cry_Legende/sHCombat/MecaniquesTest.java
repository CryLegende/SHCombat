package org.Cry_Legende.sHCombat;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MecaniquesTest {

    private static YamlConfiguration livre() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(new File("src/main/resources/mecaniques.yml"));
        return yaml;
    }

    private static List<String> inconnues(YamlConfiguration yaml) throws Exception {
        ConfigurationSection complet = livre().getConfigurationSection("regles.ancien-combat");
        return Mecaniques.inconnues(yaml.getConfigurationSection("regles"), complet);
    }

    @Test
    void leFichierLivreEstLuEnEntier() throws Exception {
        assertEquals(List.of(), inconnues(livre()));
    }

    @Test
    void uneFauteDeFrappeEstVue() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                regles:
                  iles:
                    base: ancien-combat
                    balayage:
                      coup: true
                    recule:
                      actif: true
                    degats-outils:
                      degats:
                        gourdin: 4
                    pommes-dorees:
                      effets:
                        speed:
                          duree: 3
                """);
        assertEquals(List.of("iles.balayage.coup", "iles.recule", "iles.recule.actif"), inconnues(yaml));
    }
}
