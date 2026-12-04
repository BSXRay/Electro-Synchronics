// Compile-only stub of the ComputerCraft CEE Addon API (by newclear), used when its jar is not in libs/ (CI).
// Never packed into the mod jar; at runtime the real addon provides these classes.
package com.newclear.ccceaddon.util;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class CEEWireEpoch {
    public static int wires(ResourceKey<Level> dimension) { throw new UnsupportedOperationException("stub"); }
}
