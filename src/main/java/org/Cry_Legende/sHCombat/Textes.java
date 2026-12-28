package org.Cry_Legende.sHCombat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import org.Cry_Legende.socle.Couleurs;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

/**
 * Textes de messages.yml. Une clé absente du fichier du serveur prend le texte du jar ; un texte vide n'est pas envoyé.
 * Les composants de la barre d'action sont préparés au chargement : la tâche de chaque seconde n'analyse aucun texte.
 */
final class Textes {

    private final YamlConfiguration messages;
    /** Barre « en combat » pour 1 à durée secondes (indice = secondes). */
    private final Component[] barres;
    private final Component barreFin;

    Textes(YamlConfiguration messages, int dureeSecondes) {
        this.messages = messages;
        this.barres = new Component[dureeSecondes + 1];
        String modele = brut("barre.en-combat");
        for (int s = 1; s <= dureeSecondes; s++) {
            this.barres[s] = modele.isEmpty() ? null : Couleurs.composant(modele
                    .replace("{temps}", String.valueOf(s))
                    .replace("{secondes}", brut(s == 1 ? "barre.seconde" : "barre.secondes")));
        }
        String fin = brut("barre.fin");
        this.barreFin = fin.isEmpty() ? null : Couleurs.composant(fin);
    }

    /** Texte brut d'une clé, "" si vide. */
    String brut(String cle) {
        String texte = this.messages.getString(cle);
        return texte == null ? "" : texte;
    }

    /** Composant d'une clé avec ses variables ({nom}, valeur, {nom}, valeur...), ou null si le texte est vide. */
    Component composant(String cle, String... variables) {
        String texte = brut(cle);
        if (texte.isEmpty()) {
            return null;
        }
        for (int i = 0; i + 1 < variables.length; i += 2) {
            texte = texte.replace(variables[i], variables[i + 1]);
        }
        return Couleurs.composant(texte);
    }

    void envoyer(CommandSender destinataire, String cle, String... variables) {
        Component texte = composant(cle, variables);
        if (texte != null) {
            destinataire.sendMessage(texte);
        }
    }

    /** Envoie un texte où {effet} devient le nom de l'effet, traduit par le jeu du joueur, dans le style du texte. */
    void envoyerEffet(CommandSender destinataire, String cle, PotionEffectType effet) {
        Component texte = composant(cle);
        if (texte == null) {
            return;
        }
        destinataire.sendMessage(texte.replaceText(TextReplacementConfig.builder()
                .matchLiteral("{effet}")
                .replacement(trouve -> Component.translatable(effet.translationKey()).style(trouve.build().style()))
                .build()));
    }

    /** Envoie un texte où {objet} devient le nom de l'objet, traduit par le jeu du joueur, dans le style du texte. */
    void envoyerObjet(CommandSender destinataire, String cle, ItemStack objet) {
        Component texte = composant(cle);
        if (texte != null) {
            destinataire.sendMessage(texte.replaceText(TextReplacementConfig.builder()
                    .matchLiteral("{objet}")
                    .replacement(trouve -> Component.translatable(objet.getType().translationKey()).style(trouve.build().style()))
                    .build()));
        }
    }

    /** Barre d'action pour {@code secondes} restantes, ou null si elle est vide. */
    Component barre(int secondes) {
        return this.barres[Math.max(1, Math.min(secondes, this.barres.length - 1))];
    }

    Component barreFin() {
        return this.barreFin;
    }
}
