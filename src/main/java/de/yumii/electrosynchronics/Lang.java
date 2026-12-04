package de.yumii.electrosynchronics;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Translation helpers shared with the imported CEE rectifier panel. */
public final class Lang {
    private Lang() {}
    public static MutableComponent component(String key, Object... args) { return Component.translatable(key, args); }
}
