// Compile-only stub of the ComputerCraft CEE Addon API (by newclear), used when its jar is not in libs/ (CI).
// Never packed into the mod jar; at runtime the real addon provides these classes.
package com.newclear.ccceaddon.registry;

import com.george_vi.electroenergetics.simulation.WireType;
import net.neoforged.neoforge.registries.DeferredHolder;

public class CCEEWireTypes {
    public static final DeferredHolder<WireType, WireType> PERIPHERAL_CABLE = null;
    public static final DeferredHolder<WireType, WireType> LARGE_PERIPHERAL_CABLE = null;
    public static boolean same(WireType a, WireType b) { throw new UnsupportedOperationException("stub"); }
}
