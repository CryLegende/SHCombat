package org.Cry_Legende.sHCombat;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Nombre de déconnexions en combat de chaque joueur, gardé dans fautes.yml. Le fichier est réécrit en entier (fichier
 * temporaire puis remplacement) à chaque changement, hors du fil principal.
 */
final class Fautes {

    record Compte(String nom, int fautes) {
    }

    private static final String ENTETE = """
            Déconnexions en combat de chaque joueur (UUID : pseudo et nombre de fautes). Écrit par SHCombat : ne pas
            modifier serveur allumé, utiliser /shcombat reset.""";

    private final File fichier;
    private final Logger log;
    private final Map<UUID, Compte> comptes = new ConcurrentHashMap<>();
    /** Fichier illisible au démarrage : il n'est plus réécrit, pour ne pas perdre ce qu'il contient. */
    private volatile boolean protege;

    Fautes(File fichier, Logger log) {
        this.fichier = fichier;
        this.log = log;
    }

    void charger() throws IOException, InvalidConfigurationException {
        this.comptes.clear();
        if (!this.fichier.exists()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(this.fichier);
        for (String cle : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(cle);
            UUID id;
            try {
                id = UUID.fromString(cle);
            } catch (IllegalArgumentException e) {
                this.log.warning("fautes.yml : « " + cle + " » n'est pas un UUID, entrée ignorée.");
                continue;
            }
            if (section != null && section.getInt("fautes") > 0) {
                this.comptes.put(id, new Compte(section.getString("nom", ""), section.getInt("fautes")));
            }
        }
    }

    int fautes(UUID joueur) {
        Compte compte = this.comptes.get(joueur);
        return compte == null ? 0 : compte.fautes();
    }

    /** Ajoute une faute et rend le nouveau total. */
    int ajouter(UUID joueur, String nom) {
        return this.comptes.merge(joueur, new Compte(nom, 1),
                (ancien, un) -> new Compte(nom, ancien.fautes() + 1)).fautes();
    }

    /** Remet le compte à zéro et rend l'ancien total. */
    int remettreAZero(UUID joueur) {
        Compte ancien = this.comptes.remove(joueur);
        return ancien == null ? 0 : ancien.fautes();
    }

    /** UUID d'un pseudo connu de fautes.yml (sans tenir compte des majuscules), ou null. */
    UUID parNom(String nom) {
        for (Map.Entry<UUID, Compte> entree : this.comptes.entrySet()) {
            if (entree.getValue().nom().equalsIgnoreCase(nom)) {
                return entree.getKey();
            }
        }
        return null;
    }

    Iterable<Compte> tous() {
        return this.comptes.values();
    }

    void proteger() {
        this.protege = true;
    }

    /** Écrit fautes.yml ; appelé hors du fil principal, un seul à la fois. */
    synchronized void enregistrer() {
        if (this.protege) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(java.util.List.of(ENTETE.split("\n")));
        Map<String, Compte> tries = new TreeMap<>();
        this.comptes.forEach((id, compte) -> tries.put(id.toString(), compte));
        tries.forEach((id, compte) -> {
            yaml.set(id + ".nom", compte.nom());
            yaml.set(id + ".fautes", compte.fautes());
        });
        try {
            Path cible = this.fichier.toPath();
            Files.createDirectories(cible.getParent());
            Path temporaire = cible.resolveSibling(this.fichier.getName() + ".tmp");
            Files.writeString(temporaire, yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(temporaire, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            this.log.severe("fautes.yml : écriture impossible (" + e.getMessage() + ").");
        }
    }
}
