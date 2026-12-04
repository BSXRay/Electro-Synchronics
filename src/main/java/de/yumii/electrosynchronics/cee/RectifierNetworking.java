package de.yumii.electrosynchronics.cee;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers the original panel's enabled and DC setpoint controls. */
public final class RectifierNetworking {
    private RectifierNetworking() {}
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(RectifierSettingsPacket.TYPE, RectifierSettingsPacket.STREAM_CODEC, RectifierSettingsPacket::handle);
    }
}
