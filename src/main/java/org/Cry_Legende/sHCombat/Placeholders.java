package org.Cry_Legende.sHCombat;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/**
 * %shcombat_en_combat% (oui / non), %shcombat_temps% (secondes restantes, 0 hors combat) et %shcombat_adversaire% (dernier
 * adversaire, vide hors combat). Lecture seule de la table des combats : sans risque depuis n'importe quel fil. Classe chargée
 * seulement si PlaceholderAPI est présent.
 */
final class Placeholders extends PlaceholderExpansion {

    private final SHCombat plugin;

    Placeholders(SHCombat plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "shcombat";
    }

    @Override
    public String getAuthor() {
        return "Cry_Legende";
    }

    @Override
    public String getVersion() {
        return this.plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer joueur, String demande) {
        if (joueur == null) {
            return null;
        }
        Combat combat = this.plugin.combats().combat(joueur.getUniqueId());
        return switch (demande) {
            case "en_combat" -> combat != null ? "oui" : "non";
            case "temps" -> String.valueOf(combat == null ? 0 : combat.secondesRestantes(System.nanoTime()));
            case "adversaire" -> combat == null || combat.dernierAdversaire == null ? "" : combat.dernierAdversaire;
            default -> null;
        };
    }
}
