package org.Cry_Legende.sHCombat;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Zones sans combat lues dans WorldGuard. Cette classe n'est chargée que si WorldGuard est présent. */
final class ZonesWorldGuard implements Zones {

    private final RegionContainer regions = WorldGuard.getInstance().getPlatform().getRegionContainer();
    private final WorldGuardPlugin worldGuard = WorldGuardPlugin.inst();

    @Override
    public boolean sansCombat(Player joueur, Location lieu) {
        return this.regions.createQuery().queryState(BukkitAdapter.adapt(lieu), this.worldGuard.wrapPlayer(joueur),
                Flags.PVP) == StateFlag.State.DENY;
    }
}
