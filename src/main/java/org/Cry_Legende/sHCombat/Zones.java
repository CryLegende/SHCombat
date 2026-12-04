package org.Cry_Legende.sHCombat;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Lieux où le combat n'existe pas : régions WorldGuard dont le drapeau pvp est refusé. */
interface Zones {

    /** Sans WorldGuard : aucune zone sans combat. */
    Zones AUCUNE = (joueur, lieu) -> false;

    boolean sansCombat(Player joueur, Location lieu);
}
