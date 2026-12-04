package de.yumii.electrosynchronics.compat.cc;

import com.newclear.ccceaddon.lua.CEEComputerComponents;
import dan200.computercraft.api.ComputerCraftAPI;

/**
 * Registers the "ces" Lua API. Only loaded when CC:Tweaked and the CEE CC addon are installed
 * (checked by the caller), so the mod still runs without them.
 */
public final class CesIntegration {
    public static final String CC_MOD_ID = "computercraft";
    public static final String ADDON_MOD_ID = "computercraft_cee_addon";

    private CesIntegration() {}

    public static void init() {
        // Same filter as the addon's own "cee" API: only CEE Electric Computers get "ces".
        ComputerCraftAPI.registerAPIFactory(system ->
                Boolean.TRUE.equals(system.getComponent(CEEComputerComponents.CEE_COMPUTER)) ? new CesApi(system) : null);
    }
}
