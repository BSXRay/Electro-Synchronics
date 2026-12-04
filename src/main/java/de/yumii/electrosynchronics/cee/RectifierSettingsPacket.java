package de.yumii.electrosynchronics.cee;


import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: one of the CEE Rectifier's settings changed, from its panel or its
 * output knob: {@link #ENABLED} (value 0/1) or {@link #SETPOINT} (DC volts, 0 = unregulated).
 * No frequency or sequence setting: there is no AC to set on this side.
 */
public record RectifierSettingsPacket(BlockPos pos, int setting, double value) implements CustomPacketPayload {
    public static final int ENABLED = 0;
    public static final int SETPOINT = 1;

    public static final Type<RectifierSettingsPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("electrosynchronics", "rectifier_settings"));

    public static final StreamCodec<ByteBuf, RectifierSettingsPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RectifierSettingsPacket::pos,
            ByteBufCodecs.VAR_INT, RectifierSettingsPacket::setting,
            ByteBufCodecs.DOUBLE, RectifierSettingsPacket::value,
            RectifierSettingsPacket::new);

    static RectifierSettingsPacket setpoint(BlockPos pos, double volts) {
        return new RectifierSettingsPacket(pos, SETPOINT, volts);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RectifierSettingsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        RectifierState rectifier = RectifierState.of(player.level().getBlockEntity(packet.pos()));
        if (rectifier == null || !Double.isFinite(packet.value())) {
            return;
        }
        switch (packet.setting()) {
            case ENABLED -> rectifier.setEnabled(packet.value() != 0);
            case SETPOINT -> rectifier.setSetpoint((int) Math.round(packet.value()));
            default -> {
            }
        }
    }
}
