package de.yumii.electrosynchronics.cee;

import de.yumii.electrosynchronics.CeeRectifierBlock;
import com.george_vi.electroenergetics.content.ElectricHumSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Client side of the CEE Rectifier: opens its panel, turns its output knob (hold right-click on
 * it and scroll, as the CEE Inverter's frequency knob), and plays CEE's own electric hum while
 * it runs. Pitch follows the DC output (a higher DC bus hums higher, as a transformer does);
 * volume follows the load.
 */
public final class RectifierClient {
    private static final int HOLD_TICKS = 20;
    private static final int RUN_GAP_TICKS = 6;
    private static final int STEP_VOLTS = 1;

    @Nullable
    private static BlockPos grabbed;
    private static double value;
    private static int notches;
    private static int run;
    private static int ticksSinceScroll = RUN_GAP_TICKS + 1;
    private static boolean unsent;
    @Nullable
    private static BlockPos heldPos;
    private static double heldValue;
    private static int heldTicks;

    private RectifierClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, RectifierClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(InputEvent.MouseScrollingEvent.class, RectifierClient::onScroll);
    }

    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        RectifierState rectifier = mc.level == null ? null : RectifierState.of(mc.level.getBlockEntity(pos));
        if (rectifier != null) {
            mc.setScreen(new CeeRectifierScreen(rectifier));
        }
    }

    static double shownSetpoint(BlockPos pos, double synced) {
        if (grabbed != null && grabbed.equals(pos)) {
            return value;
        }
        if (heldPos != null && heldPos.equals(pos) && heldTicks > 0 && heldValue != synced) {
            return heldValue;
        }
        return synced;
    }

    static void tick(RectifierState be) {
        be.animate(RectifierState.knobDegrees(shownSetpoint(be.blockEntity().getBlockPos(), be.setpoint())));
        if (!be.isRunning()) {
            return;
        }
        double load = Mth.clamp(be.dcWatts() / be.maxPower(), 0.0, 1.2);
        float volume = (float) (0.04 + 0.22 * load);
        float pitch = (float) Mth.clamp(be.dcVolts() / 120.0, 0.5, 2.0);
        if (!(be.soundInstance instanceof ElectricHumSoundInstance sound) || sound.isStopped()) {
            ElectricHumSoundInstance sound = new ElectricHumSoundInstance(be.blockEntity().getBlockPos());
            sound.setPitch(pitch);
            be.soundInstance = sound;
            Minecraft.getInstance().getSoundManager().play(sound);
        } else {
            sound.setVolume(volume);
            sound.setPitch(pitch);
            sound.keepAlive();
        }
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (grabbed != null && event.getScrollDeltaY() != 0) {
            notches += (int) Math.signum(event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (heldTicks > 0 && --heldTicks == 0) {
            heldPos = null;
        }
        if (mc.level == null || mc.player == null) {
            release(mc);
            return;
        }
        boolean aimed = mc.screen == null && mc.options.keyUse.isDown() && mc.hitResult instanceof BlockHitResult hit
                && RectifierState.of(mc.level.getBlockEntity(hit.getBlockPos())) instanceof RectifierState rectifier
                && !mc.player.isSecondaryUseActive()
                && CeeRectifierBlock.zone(rectifier.blockEntity().getBlockState(), hit.getBlockPos(), hit, mc.player.getMainHandItem())
                == CeeRectifierBlock.Zone.KNOB;
        if (!aimed) {
            release(mc);
            return;
        }
        BlockPos pos = ((BlockHitResult) mc.hitResult).getBlockPos();
        if (grabbed == null || !grabbed.equals(pos)) {
            release(mc);
            RectifierState rectifier = RectifierState.of(mc.level.getBlockEntity(pos));
            grabbed = pos.immutable();
            value = shownSetpoint(pos, rectifier.setpoint());
            notches = 0;
            announce(mc);
        }
        int steps = steps();
        if (steps != 0) {
            double next = RectifierState.clampSetpoint((int) Math.round(value) + steps * STEP_VOLTS);
            if (next != value) {
                value = next;
                unsent = true;
            }
            announce(mc);
        }
        flush(mc);
    }

    private static int steps() {
        int n = notches;
        notches = 0;
        if (n == 0) {
            if (++ticksSinceScroll > RUN_GAP_TICKS) {
                run = 0;
            }
            return 0;
        }
        ticksSinceScroll = 0;
        run += Math.abs(n);
        return n * (run >= 6 ? 10 : 1);
    }

    private static void flush(Minecraft mc) {
        if (grabbed != null && unsent && mc.getConnection() != null) {
            PacketDistributor.sendToServer(RectifierSettingsPacket.setpoint(grabbed, value));
        }
        unsent = false;
    }

    private static void announce(Minecraft mc) {
        mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(Math.round(value) + " V"), true);
    }

    private static void release(Minecraft mc) {
        if (grabbed != null) {
            flush(mc);
            heldPos = grabbed;
            heldValue = value;
            heldTicks = HOLD_TICKS;
            grabbed = null;
        }
        notches = 0;
        run = 0;
    }
}
