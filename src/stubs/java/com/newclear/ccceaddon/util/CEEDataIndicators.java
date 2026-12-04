// Compile-only stub of the ComputerCraft CEE Addon API (by newclear), used when its jar is not in libs/ (CI).
// Never packed into the mod jar; at runtime the real addon provides these classes.
package com.newclear.ccceaddon.util;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class CEEDataIndicators {
    public static void pulse(ServerLevel level, InWorldNode start, BlockPos machine) { throw new UnsupportedOperationException("stub"); }
    public static void pulse(ServerLevel level, BlockPos start, BlockPos machine) { throw new UnsupportedOperationException("stub"); }
}
