// Compile-only stub of the ComputerCraft CEE Addon API (by newclear), used when its jar is not in libs/ (CI).
// Never packed into the mod jar; at runtime the real addon provides these classes.
package com.newclear.ccceaddon.lua;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public interface CEEComputerHost {
    Level getLevel();
    BlockPos getBlockPos();
    int nodeBase();
    int getSignalCount();
}
