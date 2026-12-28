package org.Cry_Legende.sHCombat;

import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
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

/**
 * Mode combat (délai de combat, interdits pendant le combat, sanctions de la déconnexion en combat) et mécaniques de
 * combat par monde (mecaniques.yml).
 */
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
    private volatile Mecaniques mecaniques = Mecaniques.ETEINT;
    private MecaDegats mecaDegats;
    private MecaRecul mecaRecul;
    private MecaJoueur mecaJoueur;
    private MecaObjets mecaObjets;
    private MecaRetrait mecaRetrait;
    private MecaSons mecaSons;
    private MecaBlocage mecaBlocage;
    private NamespacedKey recettePomme;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        YamlConfiguration config;
        YamlConfiguration messages;
        try {
            config = FichierConfig.charger(this, "config.yml");
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml invalide, valeurs du jar utilisées : " + raison(e));
            config = valeursDuJar("config.yml");
        }
        try {
            messages = FichierConfig.charger(this, "messages.yml");
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("messages.yml invalide, textes du jar utilisés : " + raison(e));
            messages = valeursDuJar("messages.yml");
        }
        appliquer(config, messages);
        try {
            this.mecaniques = Mecaniques.lire(FichierConfig.charger(this, "mecaniques.yml", "regles", "mondes"),
                    valeursDuJar("mecaniques.yml"), getLogger());
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("mecaniques.yml invalide, aucune mécanique de combat : " + raison(e));
            this.mecaniques = Mecaniques.ETEINT;
        }

        this.fautes = new Fautes(new File(getDataFolder(), "fautes.yml"), getLogger(), () -> reglages().oubliMillis);
        boolean fautesDatees = false;
        try {
            fautesDatees = this.fautes.charger();
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("fautes.yml illisible (" + e.getMessage() + ") : les fautes comptent de zéro et le fichier"
                    + " n'est plus réécrit jusqu'au prochain démarrage. Corriger le fichier puis redémarrer.");
            this.fautes.proteger();
        }

        // Fautes notées sans date : datées d'aujourd'hui une fois pour toutes
        if (fautesDatees) {
            enregistrerFautes();
        }

        PluginManager gestion = getServer().getPluginManager();
        gestion.registerEvents(new EcouteCombat(this), this);
        this.interdits = new EcouteInterdits(this);
        gestion.registerEvents(this.interdits, this);
        this.mecaDegats = new MecaDegats(this);
        this.mecaRecul = new MecaRecul(this);
        this.mecaJoueur = new MecaJoueur(this);
        this.mecaObjets = new MecaObjets(this);
        this.mecaBlocage = new MecaBlocage(this);
        this.mecaRetrait = new MecaRetrait(this);
        gestion.registerEvents(this.mecaDegats, this);
        gestion.registerEvents(this.mecaBlocage, this);
        gestion.registerEvents(this.mecaRecul, this);
        gestion.registerEvents(this.mecaJoueur, this);
        gestion.registerEvents(this.mecaObjets, this);
        gestion.registerEvents(this.mecaRetrait, this);
        appliquerMecaniques();
        PluginCommand commande = getCommand("shcombat");
        if (commande != null) {
            commande.setExecutor(this);
            commande.setTabCompleter(this);
        }
        // la tâche ne touche pas au monde (barre d'action, messages, table des combats) : hors du fil principal
        getServer().getAsyncScheduler().runAtFixedRate(this, tache -> {
            this.combats.chaqueSeconde();
            this.mecaDegats.menage();
            this.mecaRecul.menage();
        }, 1L, 1L, TimeUnit.SECONDS);
        if (gestion.isPluginEnabled("PlaceholderAPI")) {
            this.placeholders = new Placeholders(this);
            this.placeholders.register();
        }
    }

    @Override
    public void onDisable() {
        getServer().getAsyncScheduler().cancelTasks(this);
        if (this.mecaJoueur != null) {
            this.mecaBlocage.vider();
            // le fichier de chaque joueur garde les valeurs du jeu (vitesse d'attaque, délai entre coups)
            for (Player joueur : getServer().getOnlinePlayers()) {
                this.mecaJoueur.rendre(joueur);
            }
            this.mecaDegats.vider();
            this.mecaRecul.vider();
            this.mecaJoueur.vider();
            this.mecaObjets.vider();
        }
        if (this.mecaSons != null) {
            this.mecaSons.desinscrire();
            this.mecaSons = null;
        }
        recettePomme(false);
        this.mecaniques = Mecaniques.ETEINT;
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

    /**
     * Après un chargement : délai entre coups, vitesse d'attaque et régénération posés sur ce qui est déjà là, sons
     * coupés écoutés seulement si un monde en coupe, recette de la pomme dorée enchantée si un jeu de règles la permet.
     */
    private void appliquerMecaniques() {
        this.mecaJoueur.appliquerPartout();
        this.mecaRetrait.appliquerPartout();
        Mecaniques mec = this.mecaniques;
        if (mec.unSonCoupe && getServer().getPluginManager().isPluginEnabled("packetevents")) {
            if (this.mecaSons == null) {
                try {
                    this.mecaSons = new MecaSons(this);
                    this.mecaSons.inscrire();
                } catch (LinkageError | RuntimeException e) {
                    this.mecaSons = null;
                    getLogger().warning("packetevents illisible, sons d'attaque laissés au jeu : " + e);
                }
            }
        } else {
            if (mec.unSonCoupe) {
                getLogger().warning("mecaniques.yml : sons d'attaque coupés dans un monde, mais packetevents n'est pas là.");
            }
            if (this.mecaSons != null) {
                this.mecaSons.desinscrire();
                this.mecaSons = null;
            }
        }
        recettePomme(mec.pommeEnchanteeFabriquee());
    }

    /** Bouclier prêté par le blocage à l'épée : jamais retiré comme un objet interdit. */
    boolean blocageTemporaire(ItemStack objet) {
        return this.mecaBlocage.temporaire(objet);
    }

    private void recettePomme(boolean voulue) {
        if (this.recettePomme == null) {
            this.recettePomme = new NamespacedKey(this, "pomme_doree_enchantee");
        }
        boolean presente = getServer().getRecipe(this.recettePomme) != null;
        if (voulue && !presente) {
            ShapedRecipe recette = new ShapedRecipe(this.recettePomme, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE));
            recette.shape("ggg", "gag", "ggg").setIngredient('g', Material.GOLD_BLOCK).setIngredient('a', Material.APPLE);
            getServer().addRecipe(recette);
        } else if (!voulue && presente) {
            getServer().removeRecipe(this.recettePomme);
        }
    }

    Mecaniques mecaniques() {
        return this.mecaniques;
    }

    /** Départ d'un joueur : ce que les mécaniques gardaient sur lui. */
    void oublierMecaniques(UUID id) {
        this.mecaDegats.oublier(id);
        this.mecaRecul.oublier(id);
        this.mecaJoueur.oublier(id);
        this.mecaObjets.oublier(id);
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

    /** Ce qui ne va pas dans un fichier, sans son nom : l'appelant l'a déjà écrit. */
    private static String raison(Exception e) {
        Throwable cause = e.getCause() instanceof InvalidConfigurationException ? e.getCause() : e;
        return String.valueOf(cause.getMessage());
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
            fichier = "mecaniques.yml";
            YamlConfiguration meca = FichierConfig.charger(this, "mecaniques.yml", "regles", "mondes");
            appliquer(config, messages);
            this.mecaniques = Mecaniques.lire(meca, valeursDuJar("mecaniques.yml"), getLogger());
            appliquerMecaniques();
            this.textes.envoyer(expediteur, "commande.recharge");
        } catch (IOException | InvalidConfigurationException e) {
            this.textes.envoyer(expediteur, "commande.recharge-erreur", "{fichier}", fichier,
                    "{erreur}", raison(e));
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
