package org.Cry_Legende.sHCombat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Paliers de sanctions de la déconnexion en combat. Un palier vaut à partir de son nombre de fautes et jusqu'au palier
 * suivant ; le dernier vaut pour toutes les fautes au-delà.
 */
final class Bareme {

    record Palier(int aPartirDe, List<String> commandes) {
    }

    private final List<Palier> paliers;

    Bareme(List<Palier> paliers) {
        List<Palier> tries = new ArrayList<>(paliers);
        tries.sort(Comparator.comparingInt(Palier::aPartirDe));
        this.paliers = List.copyOf(tries);
    }

    /** Commandes du palier qui vaut pour {@code fautes}, vide sous le premier palier. */
    List<String> commandesPour(int fautes) {
        List<String> trouvees = List.of();
        for (Palier palier : this.paliers) {
            if (palier.aPartirDe() > fautes) {
                break;
            }
            trouvees = palier.commandes();
        }
        return trouvees;
    }

    List<Palier> paliers() {
        return this.paliers;
    }

    /**
     * Lit la liste 'paliers' de config.yml (chaque entrée : a-partir-de, commandes). Une entrée sans nombre valide est
     * ignorée et signalée dans {@code erreurs}.
     */
    static Bareme lire(List<Map<?, ?>> entrees, List<String> erreurs) {
        List<Palier> paliers = new ArrayList<>();
        int rang = 0;
        for (Map<?, ?> entree : entrees) {
            rang++;
            Object nombre = entree.get("a-partir-de");
            int aPartirDe;
            try {
                aPartirDe = nombre == null ? -1 : Integer.parseInt(String.valueOf(nombre).strip());
            } catch (NumberFormatException e) {
                aPartirDe = -1;
            }
            if (aPartirDe < 1) {
                erreurs.add("deconnexion.paliers, entrée " + rang + " : a-partir-de doit être un nombre de 1 ou plus");
                continue;
            }
            List<String> commandes = new ArrayList<>();
            if (entree.get("commandes") instanceof List<?> liste) {
                for (Object commande : liste) {
                    if (commande != null && !String.valueOf(commande).isBlank()) {
                        commandes.add(String.valueOf(commande).strip());
                    }
                }
            }
            paliers.add(new Palier(aPartirDe, List.copyOf(commandes)));
        }
        return new Bareme(paliers);
    }
}
