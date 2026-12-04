package de.yumii.electrosynchronics.alternator;

import com.george_vi.electroenergetics.CreateElectroEnergetics;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.config.CRotor;
import com.george_vi.electroenergetics.content.rotor.AlternatorRotorBlockEntity;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDevice;
import com.george_vi.electroenergetics.foundation.CEELang;
import de.yumii.electrosynchronics.ElectroSynchronics;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.lang.Lang;
import net.createmod.catnip.lang.LangNumberFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 port of CEE's AlternatorBrushesBlockEntity (three-phase branch): collects up to 16 rotors
 * along the facing axis, sums their stress and feeds it into the simulated device.
 */
public class SmartThreePhaseAlternatorBrushesBlockEntity extends KineticBlockEntity {

    /** CEE's AlternatorRotorBlockEntity.magnets is package-private, so it is read reflectively. */
    private static final Field MAGNETS;

    static {
        Field f;
        try {
            f = AlternatorRotorBlockEntity.class.getDeclaredField("magnets");
            f.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("CEE AlternatorRotorBlockEntity.magnets not found", e);
        }
        MAGNETS = f;
    }

    static int magnets(AlternatorRotorBlockEntity rotor) {
        try {
            return MAGNETS.getInt(rotor);
        } catch (IllegalAccessException e) {
            return 0;
        }
    }

    private static Direction.Axis rotorAxis(AlternatorRotorBlockEntity rotor) {
        Direction.Axis axis = Direction.Axis.X;
        BlockState blockState = rotor.getBlockState();
        if (blockState.getBlock() instanceof IRotate irotate)
            axis = irotate.getRotationAxis(blockState);
        return axis;
    }

    List<AlternatorRotorBlockEntity> rotors = new ArrayList<>();
    BlockPos otherBrush = null;
    float voltage;
    /** User-set ID (via name tag). Empty = none. */
    private String alternatorId = "";

    public String getAlternatorId() {
        return alternatorId;
    }

    public void setAlternatorId(String id) {
        this.alternatorId = id == null ? "" : id;
        setChanged();
        sendData();
    }
    /** Synced measurement, index 0..2 = L1..L3: RMS voltage L-N and RMS current. */
    public final float[] phaseVoltage = new float[3];
    public final float[] phaseCurrent = new float[3];
    /** Synced from the device. */
    public boolean breakerClosed;
    public boolean syncing;
    public boolean tripped;
    public String tripReason = "";
    /** ces.setClock / ces.setVoltage state, synced from the device. */
    public boolean clockLocked;
    public double clockAngle;
    public double clockFreq;
    public long clockTime;
    public double voltageSet = Double.NaN;

    public SmartThreePhaseAlternatorBrushesBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    @Override
    public void tick() {
        super.tick();
        if (rotors.size() < 16)
            getRotors();
        for (AlternatorRotorBlockEntity rotor : rotors) {
            if (rotor.isRemoved()) {
                getRotors();
                break;
            }
        }
        float totalStress = 0;
        for (AlternatorRotorBlockEntity rotor : rotors) {
            totalStress += magnets(rotor) * Math.abs(rotor.getSpeed());
        }
        CRotor rotorConfig = CEEConfigs.server().rotorValues;
        totalStress *= rotorConfig.rotorPowerMultiplier.getF();
        if (!(level instanceof ServerLevel sl))
            return;

        SimulatedDevice device = DevicesSavedData.load(sl).getDevice(worldPosition);

        if (device instanceof SmartThreePhaseAlternatorBrushesDevice dataHolder) {
            dataHolder.stress = totalStress;
            dataHolder.voltage = totalStress / rotorConfig.rotorFullLoadCurrent.getF();
            dataHolder.otherBrush = otherBrush;
            float speed = getSpeed();
            dataHolder.rpmSpeed = Float.isFinite(dataHolder.rpmSpeed) ?
                    LerpedFloat.Chaser.LINEAR.chase(dataHolder.rpmSpeed, Math.abs(dataHolder.rpmSpeed) > Math.abs(speed) ? 5 : 2, speed) :
                    speed;
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (!alternatorId.isEmpty()) {
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.alternator_id")
                    .style(ChatFormatting.GRAY)
                    .add(Component.literal(alternatorId).withStyle(ChatFormatting.GOLD))
                    .forGoggles(tooltip);
        }
        float totalStress = 0;
        for (AlternatorRotorBlockEntity rotor : rotors)
            totalStress += magnets(rotor) * Math.abs(rotor.getSpeed());

        CRotor rotorConfig = CEEConfigs.server().rotorValues;
        totalStress *= rotorConfig.rotorPowerMultiplier.getF();

        Lang.builder(CreateElectroEnergetics.ID)
                .translate("gui.goggles.electric_stats")
                .forGoggles(tooltip);

        Lang.builder(CreateElectroEnergetics.ID)
                .translate("gui.goggles.energy_generation")
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip);

        Lang.builder(CreateElectroEnergetics.ID)
                .text(LangNumberFormat.format(Math.round(Math.abs(totalStress))))
                .translate("generic.watts")
                .style(ChatFormatting.AQUA)
                .forGoggles(tooltip, 1);

        Lang.builder(CreateElectroEnergetics.ID)
                .translate("gui.goggles.voltage")
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip);

        Lang.builder(CreateElectroEnergetics.ID)
                .text(LangNumberFormat.format(Math.round(voltage)))
                .translate("generic.volts")
                .text(" / " + LangNumberFormat.format(Math.round(totalStress / rotorConfig.rotorFullLoadCurrent.getF())))
                .translate("generic.volts")
                .style(ChatFormatting.AQUA)
                .forGoggles(tooltip, 1);

        Lang.builder(ElectroSynchronics.MOD_ID)
                .translate("gui.goggles.phase_measurement")
                .style(ChatFormatting.GRAY)
                .forGoggles(tooltip);

        if (tripped)
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.breaker_tripped")
                    .add(Component.literal(tripReason).withStyle(ChatFormatting.RED))
                    .style(ChatFormatting.RED)
                    .forGoggles(tooltip, 1);
        else
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate(breakerClosed ? "gui.goggles.breaker_closed" : "gui.goggles.breaker_open")
                    .style(breakerClosed ? ChatFormatting.GREEN : ChatFormatting.RED)
                    .forGoggles(tooltip, 1);
        if (syncing)
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.syncing")
                    .style(ChatFormatting.AQUA)
                    .forGoggles(tooltip, 1);
        if (clockLocked)
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.clock")
                    .style(ChatFormatting.GRAY)
                    .add(Component.literal(String.format(java.util.Locale.ROOT, "%.2f\u00b0 @ tick %d, %.3f Hz",
                            clockAngle, clockTime, clockFreq)).withStyle(ChatFormatting.LIGHT_PURPLE))
                    .forGoggles(tooltip, 1);
        if (!Double.isNaN(voltageSet))
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .translate("gui.goggles.voltage_set")
                    .style(ChatFormatting.GRAY)
                    .add(CEELang.formatVoltage((float) voltageSet).style(ChatFormatting.LIGHT_PURPLE))
                    .forGoggles(tooltip, 1);

        for (int i = 0; i < 3; i++) {
            Lang.builder(ElectroSynchronics.MOD_ID)
                    .text(ChatFormatting.GRAY, "L" + (i + 1) + "-N  ")
                    .add(CEELang.formatVoltage(phaseVoltage[i]).style(ChatFormatting.AQUA))
                    .text(ChatFormatting.DARK_GRAY, "  |  ")
                    .add(CEELang.formatAmperage(phaseCurrent[i]).style(ChatFormatting.AQUA))
                    .forGoggles(tooltip, 1);
        }
        return true;
    }

    public void getRotors() {
        List<AlternatorRotorBlockEntity> rotors = new ArrayList<>();
        Direction facing = getBlockState().getValue(SmartThreePhaseAlternatorBrushesBlock.FACING);
        for (int i = 0; i < 16; i++) {
            BlockPos rotorPos = worldPosition.relative(facing.getOpposite(), i + 1);
            BlockEntity rawBE = level.getBlockEntity(rotorPos);
            if (rawBE instanceof SmartThreePhaseAlternatorBrushesBlockEntity be
                    && be.getBlockState().getValue(SmartThreePhaseAlternatorBrushesBlock.FACING) == facing.getOpposite()) {
                otherBrush = rotorPos;
                break;
            }
            if (!(rawBE instanceof AlternatorRotorBlockEntity be && rotorAxis(be) == facing.getAxis())) {
                otherBrush = null;
                break;
            }
            rotors.add(be);
        }
        this.rotors = rotors;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (!alternatorId.isEmpty())
            tag.putString("AlternatorId", alternatorId);
        if (clientPacket) {
            tag.putFloat("V", voltage);
            for (int i = 0; i < 3; i++) {
                tag.putFloat("PV" + i, phaseVoltage[i]);
                tag.putFloat("PI" + i, phaseCurrent[i]);
            }
            tag.putBoolean("BreakerClosed", breakerClosed);
            tag.putBoolean("Syncing", syncing);
            tag.putBoolean("Tripped", tripped);
            tag.putString("TripReason", tripReason);
            if (clockLocked) {
                tag.putBoolean("Clock", true);
                tag.putDouble("ClockAngle", clockAngle);
                tag.putDouble("ClockFreq", clockFreq);
                tag.putLong("ClockTime", clockTime);
            }
            if (!Double.isNaN(voltageSet))
                tag.putDouble("VoltageSet", voltageSet);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        alternatorId = tag.getString("AlternatorId");
        if (clientPacket) {
            voltage = tag.getFloat("V");
            for (int i = 0; i < 3; i++) {
                phaseVoltage[i] = tag.getFloat("PV" + i);
                phaseCurrent[i] = tag.getFloat("PI" + i);
            }
            breakerClosed = tag.getBoolean("BreakerClosed");
            syncing = tag.getBoolean("Syncing");
            tripped = tag.getBoolean("Tripped");
            tripReason = tag.getString("TripReason");
            clockLocked = tag.getBoolean("Clock");
            clockAngle = tag.getDouble("ClockAngle");
            clockFreq = tag.getDouble("ClockFreq");
            clockTime = tag.getLong("ClockTime");
            voltageSet = tag.contains("VoltageSet") ? tag.getDouble("VoltageSet") : Double.NaN;
        }
    }
}
