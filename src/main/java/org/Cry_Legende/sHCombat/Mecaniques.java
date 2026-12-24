package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Réglages de mecaniques.yml : jeu de règles de chaque monde. Immuable, remplacé en bloc à chaque rechargement.
 */
final class Mecaniques {

    static final Mecaniques ETEINT = new Mecaniques(false, Map.of(), null, Map.of());

    final boolean actif;
    private final Map<String, Regles> parMonde;
    private final Regles autres;
    /** Multiplicateur des coups critiques du serveur (purpur.yml), par monde ; 1.5 sans réglage. */
    private final Map<String, Double> critiquesServeur;
    /** Une mécanique de chaque sorte est allumée dans au moins un monde (pour n'écouter que ce qui sert). */
    final boolean unSonCoupe;

    private Mecaniques(boolean actif, Map<String, Regles> parMonde, Regles autres, Map<String, Double> critiques) {
        this.actif = actif;
        this.parMonde = parMonde;
        this.autres = autres;
        this.critiquesServeur = critiques;
        boolean sons = autres != null && autres.sonsCoupes;
        for (Regles r : parMonde.values()) {
            sons |= r != null && r.sonsCoupes;
        }
        this.unSonCoupe = actif && sons;
    }

    /** Sections d'un jeu de règles dont le staff choisit lui-même les clés (objets, potions, effets, projectiles). */
    private static final List<String> LIBRES = List.of("vitesse-attaque.par-objet", "degats-outils.degats", "projectiles.degats",
            "pommes-dorees.effets", "pommes-dorees.effets-enchantee", "potions.durees-bues", "potions.durees-jetees");

    /**
     * Options des jeux de règles que le plugin ne lit pas. Le nom d'un jeu est libre, pas ses options : une faute de frappe
     * laisserait sinon la mécanique éteinte sans rien dire.
     *
     * @param complet un jeu de règles où chaque option est écrite (celui du jar)
     */
    static List<String> inconnues(ConfigurationSection regles, ConfigurationSection complet) {
        List<String> inconnues = new ArrayList<>();
        for (String nom : regles.getKeys(false)) {
            ConfigurationSection jeu = regles.getConfigurationSection(nom);
            for (String option : jeu == null ? Set.<String>of() : jeu.getKeys(true)) {
                if (!option.equals("base") && !complet.contains(option) && LIBRES.stream().noneMatch(s -> option.startsWith(s + "."))) {
                    inconnues.add(nom + "." + option);
                }
            }
        }
        return inconnues;
    }

    /** @param jar mecaniques.yml tel que livré */
    static Mecaniques lire(YamlConfiguration config, YamlConfiguration jar, Logger log) {
        if (!config.getBoolean("actif", true)) {
            return ETEINT;
        }
        ConfigurationSection regles = config.getConfigurationSection("regles");
        ConfigurationSection complet = jar.getConfigurationSection("regles.ancien-combat");
        if (regles != null && complet != null) {
            inconnues(regles, complet).forEach(o -> log.warning("mecaniques.yml : l'option « regles." + o + " » n'existe pas, elle est ignorée."));
        }
        Map<String, Regles> lues = new HashMap<>();
        if (regles != null) {
            for (String nom : regles.getKeys(false)) {
                ConfigurationSection fusion = fusionner(regles, nom, log);
                if (fusion != null) {
                    lues.put(nom, new Regles(nom, fusion, log));
                }
            }
        }
        Map<String, Regles> parMonde = new HashMap<>();
        Regles autres = null;
        ConfigurationSection mondes = config.getConfigurationSection("mondes");
        if (mondes != null) {
            for (String monde : mondes.getKeys(false)) {
                String nom = mondes.getString(monde, "");
                if (nom == null || nom.isBlank() || nom.equalsIgnoreCase("aucun")) {
                    if (!monde.equals("*")) {
                        parMonde.put(monde, null);
                    }
                    continue;
                }
                Regles r = lues.get(nom);
                if (r == null) {
                    log.warning("mecaniques.yml, mondes." + monde + " : jeu de règles « " + nom + " » inconnu, monde laissé au combat du jeu.");
                    continue;
                }
                if (monde.equals("*")) {
                    autres = r;
                } else {
                    parMonde.put(monde, r);
                }
            }
        }
        return new Mecaniques(true, Collections.unmodifiableMap(parMonde), autres, critiquesServeur());
    }

    /** Jeu de règles avec ses « base » remontées : chaque niveau ne change que ce qu'il écrit. */
    private static ConfigurationSection fusionner(ConfigurationSection regles, String nom, Logger log) {
        List<ConfigurationSection> chaine = new ArrayList<>();
        Set<String> vus = new LinkedHashSet<>();
        String courant = nom;
        while (courant != null && !courant.isBlank()) {
            if (!vus.add(courant)) {
                log.warning("mecaniques.yml, regles." + nom + " : « base » tourne en rond (" + String.join(" → ", vus) + "), ignoré.");
                return null;
            }
            ConfigurationSection s = regles.getConfigurationSection(courant);
            if (s == null) {
                log.warning("mecaniques.yml, regles." + nom + " : base « " + courant + " » inconnue, ignorée.");
                break;
            }
            chaine.add(0, s);
            courant = s.getString("base");
        }
        MemoryConfiguration fusion = new MemoryConfiguration();
        for (ConfigurationSection s : chaine) {
            for (String cle : s.getKeys(true)) {
                if (!s.isConfigurationSection(cle) && !cle.equals("base")) {
                    fusion.set(cle, s.get(cle));
                }
            }
        }
        return fusion;
    }

    /** Multiplicateur des critiques réglé dans purpur.yml (gameplay-mechanics.player.critical-damage-multiplier). */
    private static Map<String, Double> critiquesServeur() {
        Map<String, Double> parMonde = new HashMap<>();
        try {
            java.io.File fichier = new java.io.File("purpur.yml");
            if (fichier.isFile()) {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fichier);
                String option = "gameplay-mechanics.player.critical-damage-multiplier";
                double defaut = yaml.getDouble("world-settings.default." + option, 1.5);
                parMonde.put("*", (double) (float) defaut);
                for (World w : Bukkit.getWorlds()) {
                    parMonde.put(w.getName(), (double) (float) yaml.getDouble("world-settings." + w.getName() + "." + option, defaut));
                }
            }
        } catch (RuntimeException e) {
            // purpur.yml illisible : multiplicateur du jeu
        }
        return Collections.unmodifiableMap(parMonde);
    }

    double critiqueServeur(World monde) {
        Double v = this.critiquesServeur.get(monde.getName());
        if (v == null) {
            v = this.critiquesServeur.get("*");
        }
        return v == null ? 1.5 : v;
    }

    /** Règles d'un monde, ou null : combat du jeu. */
    Regles regles(World monde) {
        if (!this.actif) {
            return null;
        }
        String nom = monde.getName();
        Regles r = this.parMonde.get(nom);
        if (r == null && !this.parMonde.containsKey(nom)) {
            return this.autres;
        }
        return r;
    }

    Regles regles(Entity entite) {
        return regles(entite.getWorld());
    }

    /** Règles d'une action entre deux entités : celles du joueur qui agit, sinon du joueur visé, sinon du monde. */
    Regles regles(Entity attaquant, Entity cible) {
        if (attaquant instanceof HumanEntity) {
            return regles(attaquant.getWorld());
        }
        if (cible instanceof HumanEntity) {
            return regles(cible.getWorld());
        }
        return regles(cible.getWorld());
    }

    /** Joueur déconnecté gardé par un autre plugin : aucune règle. */
    static boolean horsLigne(Entity e) {
        return e instanceof Player p && !p.isOnline();
    }

    /** Un jeu de règles utilisé permet de fabriquer la pomme dorée enchantée. */
    boolean pommeEnchanteeFabriquee() {
        if (!this.actif) {
            return false;
        }
        if (this.autres != null && this.autres.pommes && this.autres.pommeEnchanteeFabrication) {
            return true;
        }
        for (Regles r : this.parMonde.values()) {
            if (r != null && r.pommes && r.pommeEnchanteeFabrication) {
                return true;
            }
        }
        return false;
    }
}
