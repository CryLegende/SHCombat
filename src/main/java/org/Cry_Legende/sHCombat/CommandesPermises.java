package org.Cry_Legende.sHCombat;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Commandes encore possibles en combat, reconnues par leur nom tel que le joueur le tape. */
final class CommandesPermises {

    private final Set<String> noms;

    CommandesPermises(Collection<String> liste) {
        Set<String> noms = new HashSet<>();
        for (String nom : liste) {
            String propre = nettoyer(nom);
            if (!propre.isEmpty()) {
                noms.add(propre);
            }
        }
        this.noms = Set.copyOf(noms);
    }

    boolean permise(String messageTape) {
        return this.noms.contains(nom(messageTape));
    }

    /**
     * Nom de la commande d'un message tapé, en minuscules, sans le /, sans ses arguments et sans préfixe d'espace de
     * noms : « /Minecraft:MSG Bob salut » donne « msg ».
     */
    static String nom(String messageTape) {
        String texte = messageTape == null ? "" : messageTape.strip();
        while (texte.startsWith("/")) {
            texte = texte.substring(1);
        }
        int espace = texte.indexOf(' ');
        if (espace >= 0) {
            texte = texte.substring(0, espace);
        }
        int deuxPoints = texte.lastIndexOf(':');
        if (deuxPoints >= 0) {
            texte = texte.substring(deuxPoints + 1);
        }
        return texte.toLowerCase(Locale.ROOT);
    }

    private static String nettoyer(String nom) {
        return nom == null ? "" : nom(nom);
    }
}
