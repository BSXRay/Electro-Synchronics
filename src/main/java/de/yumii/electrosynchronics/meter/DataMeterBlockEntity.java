package de.yumii.electrosynchronics.meter;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import de.yumii.electrosynchronics.ElectroSynchronics;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.lang.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * Synchroscope / frequency meter. Shows only what a script writes over the DATA pin
 * (ces.setFrequency / ces.setSynchroscope). ID via name tag, like the smart alternator.
 */
public class DataMeterBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    private String meterId = "";
    /** Something was written since placing / ces.clearMeter. */
    public boolean hasData;
    /** Frequency meter: Hz. Synchroscope: frequency shown in the tooltip (NaN = not given). */
    public double frequency = Double.NaN;
    /** Synchroscope: needle, deg (generator vs grid, -180..180). */
    public double offset;
    /** Synchroscope extras for the tooltip, NaN / -1 = not given. */
    public double angle = Double.NaN;
    public long tick = -1;
    /** Game time of the last write (for "age" in the tooltip). */
    public long written;

    final LerpedFloat smoothValue = LerpedFloat.angular();

    public DataMeterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public String getMeterId() {
        return meterId;
    }

    public void setMeterId(String id) {
        this.meterId = id == null ? "" : id;
        setChanged();
        sendData();
    }

    public DataMeterBlock.Kind kind() {
        return getBlockState().getBlock() instanceof DataMeterBlock b ? b.kind() : DataMeterBlock.Kind.SYNCHROSCOPE;
    }

    /** Needle value: deg for the synchroscope, Hz for the frequency meter. */
    float needle() {
        if (!hasData)
            return 0;
        return (float) (kind() == DataMeterBlock.Kind.SYNCHROSCOPE ? offset : (Double.isNaN(frequency) ? 0 : frequency));
    }

    public void write(double frequency, double offset, double angle, long tick) {
        this.hasData = true;
        this.frequency = frequency;
        this.offset = offset;
        this.angle = angle;
        this.tick = tick;
        this.written = level == null ? 0 : level.getGameTime();
        setChanged();
        sendData();
    }

    public void clear() {
        this.hasData = false;
        this.frequency = Double.NaN;
        this.offset = 0;
        this.angle = Double.NaN;
        this.tick = -1;
        setChanged();
        sendData();
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        smoothValue.chase(needle(), 0.2f, LerpedFloat.Chaser.EXP);
        smoothValue.tickChaser();
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        meterId = tag.getString("MeterId");
        hasData = tag.getBoolean("HasData");
        frequency = tag.contains("Frequency") ? tag.getDouble("Frequency") : Double.NaN;
        offset = tag.getDouble("Offset");
        angle = tag.contains("Angle") ? tag.getDouble("Angle") : Double.NaN;
        tick = tag.contains("Tick") ? tag.getLong("Tick") : -1;
        written = tag.getLong("Written");
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (!meterId.isEmpty())
            tag.putString("MeterId", meterId);
        if (hasData)
            tag.putBoolean("HasData", true);
        if (!Double.isNaN(frequency))
            tag.putDouble("Frequency", frequency);
        tag.putDouble("Offset", offset);
        if (!Double.isNaN(angle))
            tag.putDouble("Angle", angle);
        if (tick >= 0)
            tag.putLong("Tick", tick);
        tag.putLong("Written", written);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean scope = kind() == DataMeterBlock.Kind.SYNCHROSCOPE;
        Lang.builder(ElectroSynchronics.MOD_ID)
                .translate(scope ? "gui.goggles.synchroscope" : "gui.goggles.frequency_meter")
                .forGoggles(tooltip);
        if (!meterId.isEmpty())
            line(tooltip, "gui.goggles.alternator_id", meterId, ChatFormatting.GOLD);
        if (!hasData) {
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.meter_no_data")
                    .style(ChatFormatting.DARK_GRAY)
                    .forGoggles(tooltip, 1);
            return true;
        }
        if (!Double.isNaN(frequency))
            line(tooltip, "gui.goggles.meter_frequency", fmt("%.3f Hz", frequency), ChatFormatting.AQUA);
        if (scope) {
            line(tooltip, "gui.goggles.meter_offset", fmt("%+.2f°", offset), ChatFormatting.AQUA);
            if (!Double.isNaN(angle))
                line(tooltip, "gui.goggles.meter_angle", fmt("%.2f°", angle), ChatFormatting.AQUA);
            if (tick >= 0)
                line(tooltip, "gui.goggles.meter_tick", Long.toString(tick), ChatFormatting.AQUA);
        }
        if (level != null) {
            long age = Math.max(0, level.getGameTime() - written);
            line(tooltip, "gui.goggles.meter_age", fmt("%.1f s", age / 20.0),
                    age > 40 ? ChatFormatting.RED : ChatFormatting.DARK_GRAY);
        }
        return true;
    }

    private static void line(List<Component> tooltip, String key, String value, ChatFormatting color) {
        Lang.builder(ElectroSynchronics.MOD_ID)
                .translate(key)
                .style(ChatFormatting.GRAY)
                .add(Component.literal(value).withStyle(color))
                .forGoggles(tooltip, 1);
    }

    private static String fmt(String f, double v) {
        return String.format(Locale.ROOT, f, v);
    }
}
