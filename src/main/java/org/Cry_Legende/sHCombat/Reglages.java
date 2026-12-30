package org.Cry_Legende.sHCombat;

import org.Cry_Legende.socle.NomsJeu;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.potion.PotionEffectType;

import java.net.InetSocketAddress;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

/** Valeurs de config.yml, lues une fois à chaque chargement. Jamais modifiées ensuite : un rechargement en crée d'autres. */
final class Reglages {

    final Set<String> mondes;
    final long dureeNanos;
    final int dureeSecondes;
    final double tpsMinimum;

    final boolean coups;
    final boolean projectiles;
    final Set<EntityType> projectilesIgnores;
    final boolean cannePeche;
    final boolean animaux;
    final boolean tnt;
    final boolean soiMeme;

    final CommandesPermises commandesPermises;
    final boolean couperVol;
    final Set<PotionEffectType> effetsInterdits;
    final boolean zones;
    final double recul;
    final double reculHauteur;
    final boolean teleportations;
    final Set<TeleportCause> causesPermises;
    final long rappelNanos;
    final long rafaleNanos;
    final long oubliMillis;

    final boolean barreAction;

    final boolean tuer;
    final boolean punirExpulsion;
    /** Adresse du proxy vue de ce serveur, ou {@code null}. */
    final InetSocketAddress proxy;
    final List<String> commandesDeconnexion;
    final Bareme bareme;

    final long protectionMillis;

    Reglages(YamlConfiguration config, Logger log) {
        this.mondes = Set.copyOf(config.getStringList("mondes"));
        this.dureeSecondes = Math.max(1, config.getInt("duree-secondes"));
        this.dureeNanos = this.dureeSecondes * 1_000_000_000L;
        this.tpsMinimum = Math.max(0, config.getDouble("tps-minimum"));

        this.coups = config.getBoolean("mise-en-combat.coups");
        this.projectiles = config.getBoolean("mise-en-combat.projectiles");
        Set<EntityType> ignores = new HashSet<>();
        for (String nom : config.getStringList("mise-en-combat.projectiles-ignores")) {
            EntityType type = NomsJeu.entite(nom, log, "config.yml, mise-en-combat.projectiles-ignores");
            if (type != null) {
                ignores.add(type);
            }
        }
        this.projectilesIgnores = Set.copyOf(ignores);
        this.cannePeche = config.getBoolean("mise-en-combat.canne-a-peche");
        this.animaux = config.getBoolean("mise-en-combat.animaux");
        this.tnt = config.getBoolean("mise-en-combat.tnt");
        this.soiMeme = config.getBoolean("mise-en-combat.soi-meme");

        this.commandesPermises = new CommandesPermises(config.getStringList("combat.commandes-permises"));
        this.couperVol = config.getBoolean("combat.couper-vol");
        Set<PotionEffectType> effets = new HashSet<>();
        for (String nom : config.getStringList("combat.effets-interdits")) {
            PotionEffectType type = NomsJeu.effet(nom, log, "config.yml, combat.effets-interdits");
            if (type != null) {
                effets.add(type);
            }
        }
        this.effetsInterdits = Set.copyOf(effets);
        this.zones = config.getBoolean("combat.zones-sans-combat.actif");
        this.recul = config.getDouble("combat.zones-sans-combat.recul");
        this.reculHauteur = config.getDouble("combat.zones-sans-combat.recul-hauteur");
        this.teleportations = config.getBoolean("combat.teleportations.actif");
        Set<TeleportCause> causes = EnumSet.noneOf(TeleportCause.class);
        for (String nom : config.getStringList("combat.teleportations.causes-permises")) {
            try {
                causes.add(TeleportCause.valueOf(nom.strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                log.warning("config.yml, combat.teleportations.causes-permises : cause inconnue « " + nom + " », ignorée.");
            }
        }
        this.causesPermises = Set.copyOf(causes);
        this.rappelNanos = Math.max(0, config.getLong("combat.rappel-secondes")) * 1_000_000_000L;

        this.rafaleNanos = Math.max(0, config.getLong("combat.rafale-commande-secondes", 3)) * 1_000_000_000L;

        this.barreAction = config.getBoolean("barre-action");
        this.oubliMillis = Math.max(0, config.getLong("deconnexion.oubli-jours", 30)) * 86_400_000L;

        this.tuer = config.getBoolean("deconnexion.tuer");
        this.punirExpulsion = config.getBoolean("deconnexion.punir-expulsion");
        String proxy = config.getString("deconnexion.proxy", "").trim();
        this.proxy = adresse(proxy);
        if (this.proxy == null && !proxy.isEmpty()) {
            log.warning("config.yml, deconnexion.proxy : « " + proxy + " » n'est pas une adresse et un port (127.0.0.1:25565), ignoré.");
        }
        this.commandesDeconnexion = List.copyOf(config.getStringList("deconnexion.commandes"));
        List<String> erreurs = new java.util.ArrayList<>();
        this.bareme = Bareme.lire(config.getMapList("deconnexion.paliers"), erreurs);
        erreurs.forEach(e -> log.warning("config.yml, " + e + " : palier ignoré."));

        this.protectionMillis = Math.max(0, config.getLong("nouveaux-joueurs.protection-secondes")) * 1000L;
    }

    boolean mondeDeCombat(String monde) {
        return this.mondes.contains(monde);
    }

    /** « 127.0.0.1:25565 » ; {@code null} si ce n'est pas une adresse et un port. */
    static InetSocketAddress adresse(String texte) {
        int deux = texte.lastIndexOf(':');
        try {
            return deux <= 0 ? null : new InetSocketAddress(texte.substring(0, deux), Integer.parseInt(texte.substring(deux + 1)));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
