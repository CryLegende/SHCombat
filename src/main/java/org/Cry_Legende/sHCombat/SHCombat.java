package org.Cry_Legende.sHCombat;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** Mode combat : délai de combat, interdits pendant le combat et sanctions de la déconnexion en combat. */
public final class SHCombat extends JavaPlugin implements TabExecutor {

    private static final List<String> SOUS_COMMANDES = List.of("info", "reset", "end", "reload");

    private volatile Reglages reglages;
    private volatile Textes textes;
    private volatile Zones zones = Zones.AUCUNE;
    private final Combats combats = new Combats(this);
    private final Protections protections = new Protections();
    private final Rappels rappels = new Rappels();
    private Fautes fautes;
    private Placeholders placeholders;
    private EcouteInterdits interdits;

    @Override
    public void onEnable() {
        declarerPermissions();
        YamlConfiguration config;
        YamlConfiguration messages;
        try {
            config = FichierConfig.charger(this, "config.yml");
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml invalide, valeurs du jar utilisées : " + e.getMessage());
            config = valeursDuJar("config.yml");
        }
        try {
            messages = FichierConfig.charger(this, "messages.yml");
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("messages.yml invalide, textes du jar utilisés : " + e.getMessage());
            messages = valeursDuJar("messages.yml");
        }
        appliquer(config, messages);

        this.fautes = new Fautes(new File(getDataFolder(), "fautes.yml"), getLogger());
        try {
            this.fautes.charger();
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("fautes.yml illisible (" + e.getMessage() + ") : les fautes comptent de zéro et le fichier"
                    + " n'est plus réécrit jusqu'au prochain démarrage. Corriger le fichier puis redémarrer.");
            this.fautes.proteger();
        }

        PluginManager gestion = getServer().getPluginManager();
        gestion.registerEvents(new EcouteCombat(this), this);
        this.interdits = new EcouteInterdits(this);
        gestion.registerEvents(this.interdits, this);
        PluginCommand commande = getCommand("shcombat");
        if (commande != null) {
            commande.setExecutor(this);
            commande.setTabCompleter(this);
        }
        // la tâche ne touche pas au monde (barre d'action, messages, table des combats) : hors du fil principal
        getServer().getAsyncScheduler().runAtFixedRate(this, tache -> this.combats.chaqueSeconde(), 1L, 1L, TimeUnit.SECONDS);
        if (gestion.isPluginEnabled("PlaceholderAPI")) {
            this.placeholders = new Placeholders(this);
            this.placeholders.register();
        }
    }

    @Override
    public void onDisable() {
        getServer().getAsyncScheduler().cancelTasks(this);
        if (this.placeholders != null) {
            this.placeholders.unregister();
            this.placeholders = null;
        }
        if (this.fautes != null) {
            this.fautes.enregistrer();
        }
        this.combats.vider();
        this.protections.vider();
        this.rappels.vider();
    }

    private void appliquer(YamlConfiguration config, YamlConfiguration messages) {
        Reglages nouveaux = new Reglages(config, getLogger());
        this.textes = new Textes(messages, nouveaux.dureeSecondes);
        this.reglages = nouveaux;
        this.zones = chercherZones();
    }

    private Zones chercherZones() {
        if (!getServer().getPluginManager().isPluginEnabled("WorldGuard")) {
            return Zones.AUCUNE;
        }
        try {
            return new ZonesWorldGuard();
        } catch (LinkageError | RuntimeException e) {
            getLogger().warning("WorldGuard présent mais illisible, pas de zone sans combat : " + e);
            return Zones.AUCUNE;
        }
    }

    Reglages reglages() {
        return this.reglages;
    }

    Textes textes() {
        return this.textes;
    }

    Zones zones() {
        return this.zones;
    }

    Combats combats() {
        return this.combats;
    }

    Protections protections() {
        return this.protections;
    }

    Rappels rappels() {
        return this.rappels;
    }

    Fautes fautes() {
        return this.fautes;
    }

    EcouteInterdits interdits() {
        return this.interdits;
    }

    /** Écrit fautes.yml hors du fil principal. */
    void enregistrerFautes() {
        Fautes cible = this.fautes;
        getServer().getAsyncScheduler().runNow(this, tache -> cible.enregistrer());
    }

    /** Un premier chargement à chaud n'enregistre pas les permissions de plugin.yml : elles le sont ici quand il en manque. */
    private void declarerPermissions() {
        PluginManager gestion = getServer().getPluginManager();
        for (Permission permission : getPluginMeta().getPermissions()) {
            if (gestion.getPermission(permission.getName()) == null) {
                gestion.addPermission(permission);
            }
        }
    }

    private YamlConfiguration valeursDuJar(String nom) {
        YamlConfiguration valeurs = new YamlConfiguration();
        try (var flux = getResource(nom)) {
            if (flux != null) {
                valeurs.loadFromString(new String(flux.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe(nom + " du jar illisible : " + e.getMessage());
        }
        return valeurs;
    }

    // ---- /shcombat ----

    @Override
    public boolean onCommand(CommandSender expediteur, Command commande, String alias, String[] args) {
        Textes t = this.textes;
        String sous = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!SOUS_COMMANDES.contains(sous) || (!sous.equals("reload") && args.length < 2)) {
            List<String> permises = SOUS_COMMANDES.stream()
                    .filter(s -> expediteur.hasPermission("shcombat.admin." + s))
                    .toList();
            if (permises.isEmpty()) {
                t.envoyer(expediteur, "commande.permission");
            } else {
                String liste = permises.size() == 1 ? permises.get(0) : "<" + String.join("|", permises) + ">";
                boolean joueur = permises.stream().anyMatch(s -> !s.equals("reload"));
                t.envoyer(expediteur, "commande.usage", "{liste}",
                        liste + (joueur ? (permises.contains("reload") ? " [joueur]" : " <joueur>") : ""));
            }
            return true;
        }
        if (!expediteur.hasPermission("shcombat.admin." + sous)) {
            t.envoyer(expediteur, "commande.permission");
            return true;
        }
        switch (sous) {
            case "reload" -> recharger(expediteur);
            case "info" -> info(expediteur, args[1]);
            case "reset" -> remettreAZero(expediteur, args[1]);
            default -> sortir(expediteur, args[1]);
        }
        return true;
    }

    private void recharger(CommandSender expediteur) {
        String fichier = "config.yml";
        try {
            YamlConfiguration config = FichierConfig.charger(this, "config.yml");
            fichier = "messages.yml";
            YamlConfiguration messages = FichierConfig.charger(this, "messages.yml");
            appliquer(config, messages);
            this.textes.envoyer(expediteur, "commande.recharge");
        } catch (IOException | InvalidConfigurationException e) {
            this.textes.envoyer(expediteur, "commande.recharge-erreur", "{fichier}", fichier,
                    "{erreur}", String.valueOf(e.getMessage()));
        }
    }

    private record Cible(UUID id, String nom) {
    }

    /** Joueur connecté, connu de fautes.yml ou déjà venu sur le serveur ; null sinon. */
    private Cible trouver(String nom) {
        Player enLigne = Bukkit.getPlayerExact(nom);
        if (enLigne != null) {
            return new Cible(enLigne.getUniqueId(), enLigne.getName());
        }
        UUID connu = this.fautes.parNom(nom);
        if (connu != null) {
            return new Cible(connu, nom);
        }
        OfflinePlayer venu = Bukkit.getOfflinePlayerIfCached(nom);
        if (venu != null && venu.getName() != null) {
            return new Cible(venu.getUniqueId(), venu.getName());
        }
        return null;
    }

    private String pseudo(UUID id) {
        Combat sien = this.combats.combat(id);
        if (sien != null) {
            return sien.joueur.getName();
        }
        String nom = Bukkit.getOfflinePlayer(id).getName();
        return nom == null ? id.toString() : nom;
    }

    private void info(CommandSender expediteur, String nom) {
        Textes t = this.textes;
        Cible joueur = trouver(nom);
        if (joueur == null) {
            t.envoyer(expediteur, "commande.joueur-inconnu", "{joueur}", nom);
            return;
        }
        UUID id = joueur.id();
        Combat combat = this.combats.combat(id);
        if (combat != null) {
            t.envoyer(expediteur, "commande.info-en-combat", "{joueur}", joueur.nom(),
                    "{temps}", String.valueOf(combat.secondesRestantes(System.nanoTime())));
            t.envoyer(expediteur, "commande.info-adversaires", "{adversaires}",
                    combat.adversaires.stream().map(this::pseudo).collect(Collectors.joining(", ")));
        } else {
            t.envoyer(expediteur, "commande.info-hors-combat", "{joueur}", joueur.nom());
        }
        t.envoyer(expediteur, "commande.info-fautes", "{fautes}", String.valueOf(this.fautes.fautes(id)));
        long protection = this.protections.reste(id);
        if (protection > 0) {
            t.envoyer(expediteur, "commande.info-protection", "{temps}", String.valueOf((protection + 999) / 1000));
        }
    }

    private void remettreAZero(CommandSender expediteur, String nom) {
        Cible joueur = trouver(nom);
        if (joueur == null) {
            this.textes.envoyer(expediteur, "commande.joueur-inconnu", "{joueur}", nom);
            return;
        }
        int avant = this.fautes.remettreAZero(joueur.id());
        enregistrerFautes();
        this.textes.envoyer(expediteur, "commande.reset", "{joueur}", joueur.nom(), "{fautes}", String.valueOf(avant));
    }

    private void sortir(CommandSender expediteur, String nom) {
        Player joueur = Bukkit.getPlayerExact(nom);
        if (joueur == null) {
            this.textes.envoyer(expediteur, "commande.joueur-inconnu", "{joueur}", nom);
            return;
        }
        if (this.combats.terminer(joueur.getUniqueId(), Combats.Fin.STAFF) == null) {
            this.textes.envoyer(expediteur, "commande.end-hors-combat", "{joueur}", joueur.getName());
        } else {
            this.textes.envoyer(expediteur, "commande.end", "{joueur}", joueur.getName());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender expediteur, Command commande, String alias, String[] args) {
        List<String> propositions = new ArrayList<>();
        if (args.length == 1) {
            String debut = args[0].toLowerCase(Locale.ROOT);
            for (String sous : SOUS_COMMANDES) {
                if (sous.startsWith(debut) && expediteur.hasPermission("shcombat.admin." + sous)) {
                    propositions.add(sous);
                }
            }
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("reload")
                && expediteur.hasPermission("shcombat.admin." + args[0].toLowerCase(Locale.ROOT))) {
            String debut = args[1].toLowerCase(Locale.ROOT);
            TreeSet<String> noms = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            if (args[0].equalsIgnoreCase("end")) {
                this.combats.tous().forEach(c -> noms.add(c.joueur.getName()));
            } else {
                Bukkit.getOnlinePlayers().forEach(p -> noms.add(p.getName()));
                if (args[0].equalsIgnoreCase("reset")) {
                    this.fautes.tous().forEach(c -> noms.add(c.nom()));
                }
            }
            for (String nom : noms) {
                if (!nom.isEmpty() && nom.toLowerCase(Locale.ROOT).startsWith(debut)) {
                    propositions.add(nom);
                }
            }
        }
        return propositions;
    }
}
