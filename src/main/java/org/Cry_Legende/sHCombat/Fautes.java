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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Nombre de déconnexions en combat de chaque joueur, gardé dans fautes.yml. Le fichier est réécrit en entier (fichier
 * temporaire puis remplacement) à chaque changement, hors du fil principal.
 */
final class Fautes {

    /** Le pseudo et la date (millisecondes) de chaque faute, de la plus ancienne à la plus récente. */
    record Compte(String nom, List<Long> dates) {
    }

    private static final String ENTETE = """
            Déconnexions en combat de chaque joueur (UUID : pseudo, nombre de fautes et date de chacune en millisecondes).
            Une faute s'oublie après deconnexion.oubli-jours. Écrit par SHCombat : ne pas modifier serveur allumé,
            utiliser /shcombat reset.""";

    private final File fichier;
    private final Logger log;
    private final Map<UUID, Compte> comptes = new ConcurrentHashMap<>();
    /** Fichier illisible au démarrage : il n'est plus réécrit, pour ne pas perdre ce qu'il contient. */
    private volatile boolean protege;

    /** Durée d'une faute en millisecondes (deconnexion.oubli-jours), 0 ou moins : jamais oubliée. */
    private final LongSupplier oubli;

    Fautes(File fichier, Logger log, LongSupplier oubli) {
        this.fichier = fichier;
        this.log = log;
        this.oubli = oubli;
    }

    /** Lit fautes.yml. Vrai quand des fautes sans date ont reçu celle d'aujourd'hui : le fichier est à réécrire. */
    boolean charger() throws IOException, InvalidConfigurationException {
        this.comptes.clear();
        if (!this.fichier.exists()) {
            return false;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(this.fichier);
        boolean datees = false;
        long maintenant = System.currentTimeMillis();
        for (String cle : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(cle);
            UUID id;
            try {
                id = UUID.fromString(cle);
            } catch (IllegalArgumentException e) {
                this.log.warning("fautes.yml : « " + cle + " » n'est pas un UUID, entrée ignorée.");
                continue;
            }
            if (section == null) {
                continue;
            }
            List<Long> dates = new ArrayList<>(section.getLongList("dates"));
            if (dates.isEmpty() && section.getInt("fautes") > 0) {
                dates.addAll(Collections.nCopies(section.getInt("fautes"), maintenant));
                datees = true;
            }
            if (!dates.isEmpty()) {
                this.comptes.put(id, new Compte(section.getString("nom", ""), List.copyOf(dates)));
            }
        }
        return datees;
    }

    /** Les dates qui comptent encore à cet instant. */
    private List<Long> valables(List<Long> dates, long maintenant) {
        long duree = this.oubli.getAsLong();
        if (duree <= 0) {
            return dates;
        }
        return dates.stream().filter(date -> maintenant - date < duree).toList();
    }

    int fautes(UUID joueur) {
        Compte compte = this.comptes.get(joueur);
        return compte == null ? 0 : valables(compte.dates(), System.currentTimeMillis()).size();
    }

    /** Ajoute une faute et rend le nouveau total. */
    int ajouter(UUID joueur, String nom) {
        long maintenant = System.currentTimeMillis();
        return this.comptes.compute(joueur, (id, ancien) -> {
            List<Long> dates = new ArrayList<>(ancien == null ? List.of() : valables(ancien.dates(), maintenant));
            dates.add(maintenant);
            return new Compte(nom, List.copyOf(dates));
        }).dates().size();
    }

    /** Remet le compte à zéro et rend l'ancien total. */
    int remettreAZero(UUID joueur) {
        Compte ancien = this.comptes.remove(joueur);
        return ancien == null ? 0 : valables(ancien.dates(), System.currentTimeMillis()).size();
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
        yaml.options().setHeader(List.of(ENTETE.split("\n")));
        Map<String, Compte> tries = new TreeMap<>();
        long maintenant = System.currentTimeMillis();
        this.comptes.forEach((id, compte) -> tries.put(id.toString(), compte));
        tries.forEach((id, compte) -> {
            List<Long> dates = valables(compte.dates(), maintenant);
            if (dates.isEmpty()) {
                return; // tout est oublié : le joueur sort du fichier
            }
            yaml.set(id + ".nom", compte.nom());
            yaml.set(id + ".fautes", dates.size());
            yaml.set(id + ".dates", dates);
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
