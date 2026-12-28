package org.Cry_Legende.sHCombat;

import org.Cry_Legende.socle.NomsJeu;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Un jeu de règles de mecaniques.yml, lu une fois à chaque chargement et jamais modifié ensuite (partagé sans verrou
 * entre les fils qui reçoivent les évènements). Une mécanique éteinte laisse le jeu faire comme d'habitude.
 */
final class Regles {

    /** Vitesse d'attaque du jeu, sans objet en main. */
    static final double VITESSE_JEU = 4.0;
    /** Délai entre deux coups du jeu, en ticks. */
    static final int DELAI_JEU = 20;

    final String nom;

    final boolean vitesse;
    final double vitesseValeur;
    /** Valeur de base de l'attribut à poser quand l'objet est en main (déjà corrigée du bonus propre à l'objet). */
    private final Map<Material, Double> vitesseBaseParObjet;

    final boolean delai;
    final int delaiJoueurs;
    final int delaiMonstres;

    final boolean outils;
    final boolean tranchantAncien;
    private final Map<Material, Double> degatsOutils;
    final double tridentLance;

    final boolean critiques;
    final double critMultiplicateur;

    final boolean regen;
    final int regenTicks;
    final double regenSoin;
    final float regenFatigue;
    final boolean regenDepuisDernierSoin;

    final boolean armure;
    final boolean armureHasard;

    final boolean usure;
    final int usureValeur;

    final boolean bouclier;
    final int bouclierCoupsMontant;
    final int bouclierCoupsPourcent;
    final int bouclierProjectilesMontant;
    final int bouclierProjectilesPourcent;

    final boolean recul;
    final double reculFriction;
    final double reculHorizontal;
    final double reculVertical;
    final double reculVerticalMax;
    final double reculBonusHorizontal;
    final double reculBonusVertical;
    final boolean reculResistance;

    final boolean canne;
    final double canneGravite;

    final boolean projectiles;
    private final Map<EntityType, Double> projectilesDegats;

    final boolean pommes;
    final long pommeDelai;
    final long pommeEnchanteeDelai;
    final boolean pommeDelaiPartage;
    final boolean pommeEnchanteeFabrication;
    final boolean pommeSansConflit;
    final boolean pommeEffetsAnciens;
    final List<PotionEffect> pommeEffets;
    final List<PotionEffect> pommeEnchanteeEffets;

    final boolean potions;
    private final Map<PotionType, int[]> potionsDurees;
    final double forceModificateur;
    final boolean forceMultiplicateur;
    final boolean forceAddition;
    final double faiblesseModificateur;
    final boolean faiblesseMultiplicateur;

    final boolean mainSecondaire;
    final boolean mainSecondaireListeBlanche;
    private final Set<Material> mainSecondaireObjets;

    final boolean alambic;

    final boolean perles;
    final int perlesDelai;

    final boolean chorus;
    final boolean chorusInterdit;
    final int chorusFaim;
    final double chorusSaturation;
    final double chorusDistance;

    final boolean balayageCoupe;

    final boolean sonsCoupes;
    final Set<String> sons;

    final boolean fabrication;
    final boolean fabricationRetirer;
    private final Set<Material> fabricationInterdits;

    final boolean blocage;
    final int blocageDelai;

    /** Le calcul des dégâts des coups (outils, potions, critiques, armure, blocage à l'épée) tourne dans ce monde. */
    final boolean calculDegats;

    Regles(String nom, ConfigurationSection c, Logger log) {
        this.nom = nom;
        String ou = "mecaniques.yml, regles." + nom + ".";

        this.vitesse = c.getBoolean("vitesse-attaque.actif", false);
        this.vitesseValeur = c.getDouble("vitesse-attaque.valeur", 40.0);
        Map<Material, Double> parObjet = new EnumMap<>(Material.class);
        ConfigurationSection objets = c.getConfigurationSection("vitesse-attaque.par-objet");
        if (objets != null) {
            for (String cle : objets.getKeys(false)) {
                Material m = NomsJeu.materiau(cle, log, ou + "vitesse-attaque.par-objet");
                if (m != null) {
                    parObjet.put(m, baseVitesse(m, objets.getDouble(cle)));
                }
            }
        }
        this.vitesseBaseParObjet = Collections.unmodifiableMap(parObjet);

        this.delai = c.getBoolean("delai-entre-coups.actif", false);
        this.delaiJoueurs = c.getInt("delai-entre-coups.joueurs", 18);
        this.delaiMonstres = c.getInt("delai-entre-coups.monstres", 16);

        this.outils = c.getBoolean("degats-outils.actif", false);
        this.tranchantAncien = c.getBoolean("degats-outils.tranchant-ancien", true);
        Map<Material, Double> degats = new EnumMap<>(Material.class);
        ConfigurationSection d = c.getConfigurationSection("degats-outils.degats");
        if (d != null) {
            for (String cle : d.getKeys(false)) {
                Material m = NomsJeu.materiau(cle, log, ou + "degats-outils.degats");
                if (m != null) {
                    degats.put(m, d.getDouble(cle));
                }
            }
        }
        this.degatsOutils = Collections.unmodifiableMap(degats);
        this.tridentLance = c.getDouble("degats-outils.trident-lance", -1);

        this.critiques = c.getBoolean("coups-critiques.actif", false);
        this.critMultiplicateur = c.getDouble("coups-critiques.multiplicateur", 1.5);

        this.regen = c.getBoolean("regeneration.actif", false);
        this.regenTicks = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, Math.round(c.getLong("regeneration.intervalle-ms", 3990) / 50.0)));
        this.regenSoin = c.getDouble("regeneration.soin", 1);
        this.regenFatigue = (float) c.getDouble("regeneration.fatigue", 3);
        this.regenDepuisDernierSoin = c.getBoolean("regeneration.depuis-dernier-soin", false);

        this.armure = c.getBoolean("armure.actif", false);
        this.armureHasard = c.getBoolean("armure.hasard", true);

        this.usure = c.getBoolean("usure-armure.actif", false);
        this.usureValeur = c.getInt("usure-armure.usure", 1);

        this.bouclier = c.getBoolean("bouclier.actif", false);
        this.bouclierCoupsMontant = c.getInt("bouclier.coups.montant", 1);
        this.bouclierCoupsPourcent = c.getInt("bouclier.coups.pourcentage", 50);
        this.bouclierProjectilesMontant = c.getInt("bouclier.projectiles.montant", 1);
        this.bouclierProjectilesPourcent = c.getInt("bouclier.projectiles.pourcentage", 50);

        this.recul = c.getBoolean("recul.actif", false);
        double friction = c.getDouble("recul.friction", 2.0);
        if (!Double.isFinite(friction) || friction <= 0) {
            log.warning(ou + "recul.friction doit être un nombre positif : 2.0 utilisé.");
            friction = 2.0;
        }
        this.reculFriction = friction;
        this.reculHorizontal = c.getDouble("recul.horizontal", 0.4);
        this.reculVertical = c.getDouble("recul.vertical", 0.4);
        this.reculVerticalMax = c.getDouble("recul.vertical-max", 0.4);
        this.reculBonusHorizontal = c.getDouble("recul.bonus-horizontal", 0.5);
        this.reculBonusVertical = c.getDouble("recul.bonus-vertical", 0.1);
        this.reculResistance = c.getBoolean("recul.resistance-au-recul", false);

        this.canne = c.getBoolean("canne-a-peche.actif", false);
        this.canneGravite = Math.max(0.0, Math.min(1.0, c.getDouble("canne-a-peche.gravite", 0.04)));

        this.projectiles = c.getBoolean("projectiles.actif", false);
        Map<EntityType, Double> proj = new EnumMap<>(EntityType.class);
        ConfigurationSection p = c.getConfigurationSection("projectiles.degats");
        if (p != null) {
            for (String cle : p.getKeys(false)) {
                EntityType type = NomsJeu.entite(cle, log, ou + "projectiles.degats");
                if (type == EntityType.SNOWBALL || type == EntityType.EGG || type == EntityType.ENDER_PEARL) {
                    proj.put(type, p.getDouble(cle));
                } else if (type != null) {
                    log.warning(ou + "projectiles.degats : « " + cle + " » ignoré (boule de neige, œuf ou perle seulement).");
                }
            }
        }
        this.projectilesDegats = Collections.unmodifiableMap(proj);

        this.pommes = c.getBoolean("pommes-dorees.actif", false);
        this.pommeDelai = c.getLong("pommes-dorees.delai-secondes", 0);
        this.pommeEnchanteeDelai = c.getLong("pommes-dorees.delai-secondes-enchantee", 0);
        this.pommeDelaiPartage = c.getBoolean("pommes-dorees.delai-partage", false);
        this.pommeEnchanteeFabrication = c.getBoolean("pommes-dorees.fabrication-enchantee", false);
        this.pommeSansConflit = c.getBoolean("pommes-dorees.sans-conflit", false);
        this.pommeEffetsAnciens = c.getBoolean("pommes-dorees.effets-anciens", true);
        this.pommeEffets = effets(c.getConfigurationSection("pommes-dorees.effets"), log, ou + "pommes-dorees.effets");
        this.pommeEnchanteeEffets = effets(c.getConfigurationSection("pommes-dorees.effets-enchantee"), log,
                ou + "pommes-dorees.effets-enchantee");

        this.potions = c.getBoolean("potions.actif", false);
        Map<PotionType, int[]> durees = new EnumMap<>(PotionType.class);
        ConfigurationSection bues = c.getConfigurationSection("potions.durees-bues");
        ConfigurationSection jetees = c.getConfigurationSection("potions.durees-jetees");
        if (bues != null) {
            for (String cle : bues.getKeys(false)) {
                PotionType type;
                try {
                    type = PotionType.valueOf(cle.strip().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    log.warning(ou + "potions.durees-bues : potion inconnue « " + cle + " », ignorée.");
                    continue;
                }
                if (type == PotionType.HARMING || type == PotionType.STRONG_HARMING || type == PotionType.HEALING
                        || type == PotionType.STRONG_HEALING) {
                    continue;
                }
                int bue = (int) Math.round(bues.getDouble(cle) * 20.0);
                int jetee = (int) Math.round((jetees == null ? 0 : jetees.getDouble(cle)) * 20.0);
                durees.put(type, new int[]{bue, jetee});
            }
        }
        this.potionsDurees = Collections.unmodifiableMap(durees);
        this.forceModificateur = c.getDouble("potions.force.modificateur", 1.3);
        this.forceMultiplicateur = c.getBoolean("potions.force.multiplicateur", true);
        this.forceAddition = c.getBoolean("potions.force.addition", true);
        this.faiblesseModificateur = c.getDouble("potions.faiblesse.modificateur", -0.5);
        this.faiblesseMultiplicateur = c.getBoolean("potions.faiblesse.multiplicateur", false);

        this.mainSecondaire = c.getBoolean("main-secondaire.actif", false);
        this.mainSecondaireListeBlanche = c.getBoolean("main-secondaire.liste-blanche", false);
        this.mainSecondaireObjets = materiaux(c.getStringList("main-secondaire.objets"), log, ou + "main-secondaire.objets");

        this.alambic = c.getBoolean("alambic.actif", false);

        this.perles = c.getBoolean("perles.actif", false);
        this.perlesDelai = c.getInt("perles.delai-secondes", 1);

        this.chorus = c.getBoolean("chorus.actif", false);
        this.chorusInterdit = c.getBoolean("chorus.interdit", false);
        this.chorusFaim = c.getInt("chorus.faim", 4);
        this.chorusSaturation = c.getDouble("chorus.saturation", 2.4);
        this.chorusDistance = c.getDouble("chorus.distance-teleportation", 0);

        this.balayageCoupe = c.getBoolean("balayage.coupe", false);

        this.sonsCoupes = c.getBoolean("sons-attaque.coupes", false);
        Set<String> s = new HashSet<>();
        for (String nomSon : c.getStringList("sons-attaque.sons")) {
            Sound son = NomsJeu.son(nomSon, log, ou + "sons-attaque.sons");
            if (son != null) {
                s.add(io.papermc.paper.registry.RegistryAccess.registryAccess()
                        .getRegistry(io.papermc.paper.registry.RegistryKey.SOUND_EVENT).getKeyOrThrow(son).asString());
            }
        }
        this.sons = Set.copyOf(s);

        this.fabrication = c.getBoolean("fabrication.actif", false);
        this.fabricationRetirer = c.getBoolean("fabrication.retirer", false);
        this.fabricationInterdits = materiaux(c.getStringList("fabrication.interdits"), log, ou + "fabrication.interdits");

        this.blocage = c.getBoolean("blocage-epee.actif", false);
        this.blocageDelai = c.getInt("blocage-epee.delai-ticks", 40);

        this.calculDegats = this.outils || this.potions || this.critiques || this.armure || this.blocage;
    }

    /** Valeur de base à poser pour que la vitesse finale, avec le bonus propre à l'objet, soit {@code voulue}. */
    private static double baseVitesse(Material m, double voulue) {
        double bonus = 0.0;
        try {
            for (AttributeModifier mod : m.getDefaultAttributeModifiers(EquipmentSlot.HAND).get(Attribute.ATTACK_SPEED)) {
                if (mod.getOperation() == AttributeModifier.Operation.ADD_NUMBER) {
                    bonus += mod.getAmount();
                }
            }
        } catch (RuntimeException e) {
            bonus = 0.0;
        }
        return voulue - bonus;
    }

    private static Set<Material> materiaux(List<String> noms, Logger log, String ou) {
        Set<Material> set = EnumSet.noneOf(Material.class);
        for (String nom : noms) {
            Material m = NomsJeu.materiau(nom, log, ou);
            if (m != null) {
                set.add(m);
            }
        }
        return Collections.unmodifiableSet(set);
    }

    private static List<PotionEffect> effets(ConfigurationSection s, Logger log, String ou) {
        List<PotionEffect> liste = new ArrayList<>();
        if (s == null) {
            return List.of();
        }
        for (String cle : s.getKeys(false)) {
            PotionEffectType type = NomsJeu.effet(cle, log, ou);
            if (type != null) {
                liste.add(new PotionEffect(type, s.getInt(cle + ".duree") * 20, s.getInt(cle + ".amplificateur")));
            }
        }
        return List.copyOf(liste);
    }

    /** Valeur de base de la vitesse d'attaque avec cet objet en main. */
    double vitesseBase(Material enMain) {
        Double v = enMain == null ? null : this.vitesseBaseParObjet.get(enMain);
        return v == null ? this.vitesseValeur : v;
    }

    /** Dégâts d'un outil (épée, hache…), ou -1 s'il n'en a pas. */
    double degatsOutil(Material m) {
        Double v = this.degatsOutils.get(m);
        return v == null ? -1 : v;
    }

    /** Dégâts d'une boule de neige, d'un œuf ou d'une perle, ou null pour ceux du jeu. */
    Double degatsProjectile(EntityType type) {
        return this.projectilesDegats.get(type);
    }

    /** Durée (ticks) d'une potion bue ou jetée, ou -1 si elle n'est pas dans la liste. */
    int dureePotion(PotionType type, boolean jetee) {
        int[] d = this.potionsDurees.get(type);
        return d == null ? -1 : d[jetee ? 1 : 0];
    }

    boolean mainSecondaireRefuse(Material m) {
        if (m == null || m.isAir()) {
            return false;
        }
        return this.mainSecondaireListeBlanche != this.mainSecondaireObjets.contains(m);
    }

    boolean fabricationInterdite(Material m) {
        return this.fabricationInterdits.contains(m);
    }
}
