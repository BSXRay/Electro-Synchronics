package de.yumii.electrosynchronics.cee;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Settings, input measurements, and regulated output state for the CEE rectifier panel. */
public final class RectifierState {
    public interface Host {
        RectifierState rectifier();
        default RectifierDevice.State state() { return rectifier().state(); }
        /** False when the DC output is not on CEE nodes (grid-coupling rectifier: Power Grid side). */
        default boolean ceeDcOutput() { return true; }
    }

    public static final float KNOB_SWEEP = 270f;
    /** Ticks the AC input must stay in range before a no-AC trip switches back on by itself. */
    public static final int AUTO_RESET_TICKS = 40;
    private final SmartBlockEntity blockEntity;
    private final double maxPower;
    private volatile boolean enabled;
    private volatile int setpoint;
    private volatile double lineAverage;
    private final double[] phaseVolts = new double[3];
    private final double[] lineVolts = new double[3];
    private final double[] phaseOffsets = {0, -120, 120};
    private double inputFrequency;
    private boolean inputAcb;
    private volatile boolean inputUnsteady;
    private volatile double dcOutputVoltage;
    private volatile double dcOutputAmps;
    private volatile double dcOutputWatts;
    private volatile double acInputWatts;
    private volatile boolean tripped;
    /** Tripped by lost / out-of-range AC (not overload): switches back on once the input returns. */
    private volatile boolean autoReset;
    private int validInputTicks;
    private float knob, previousKnob, button, previousButton;
    /** Client-only hum handle retained as Object to keep common state free of client sound types. */
    Object soundInstance;

    public RectifierState(SmartBlockEntity blockEntity, double maxPower) {
        this.blockEntity = blockEntity;
        this.maxPower = maxPower;
        this.enabled = blockEntity.getBlockState().hasProperty(BlockStateProperties.POWERED)
                && blockEntity.getBlockState().getValue(BlockStateProperties.POWERED);
    }

    public static RectifierState of(BlockEntity be) { return be instanceof Host host ? host.rectifier() : null; }
    public SmartBlockEntity blockEntity() { return blockEntity; }
    public boolean isEnabled() { return enabled; }
    public boolean isPowered() { return enabled; }
    public boolean isTripped() { return tripped; }
    public int setpoint() { return setpoint; }
    public static int clampSetpoint(int volts) { return Math.max(0, Math.min(RectifierDevice.MAX_SETPOINT, volts)); }
    public static float knobDegrees(double setpoint) { return (float) (-KNOB_SWEEP * setpoint / RectifierDevice.MAX_SETPOINT); }
    public double maxPower() { return maxPower; }
    public RectifierDevice.State state() {
        if (tripped) return autoReset ? RectifierDevice.State.NO_AC : RectifierDevice.State.TRIPPED;
        if (!enabled) return RectifierDevice.State.OFF;
        if (!hasValidInput()) {
            for (double volts : phaseVolts) if (volts > RectifierDevice.MAX_PHASE_VOLTS) return RectifierDevice.State.OVERVOLTAGE;
            return RectifierDevice.State.NO_AC;
        }
        if (dcOutputVoltage > 0.5) return RectifierDevice.State.RUNNING;
        return RectifierDevice.State.READY;
    }
    public boolean isRunning() { return enabled && !tripped && dcOutputVoltage > 0.5; }
    public double dcVolts() { return dcOutputVoltage; }
    public double dcAmps() { return dcOutputAmps; }
    public double dcWatts() { return dcOutputWatts; }
    public double rippleVolts() { return 0; }
    public double lineVolts(int phase) { return lineVolts[Math.floorMod(phase, lineVolts.length)]; }
    public double phaseVolts(int phase) { return phaseVolts[Math.floorMod(phase, phaseVolts.length)]; }
    public double phaseAmps(int phase) {
        double volts = lineVolts[Math.floorMod(phase, lineVolts.length)];
        return volts > 0 ? acInputWatts / (Math.sqrt(3) * volts) : 0;
    }
    public double phaseOffset(int phase) { return phaseOffsets[Math.floorMod(phase, phaseOffsets.length)]; }
    public double acWatts() { return acInputWatts; }
    /** Average DC voltage available from a six-pulse bridge on the measured AC input. */
    public double dcNatural() { return lineAverage * 1.35; }
    public double inputHz() { return inputFrequency; }
    public boolean isInputAcb() { return inputAcb; }
    public boolean isInputUnsteady() { return inputUnsteady; }
    public double lineAvg() { return lineAverage; }

    /** Voltage commanded to the DC output, provided all three input phases are in range. */
    public double outputVoltageTarget() {
        if (!enabled || tripped || !hasValidInput()) return 0;
        return setpoint;
    }

    public boolean hasValidInput() {
        for (double volts : phaseVolts) {
            if (!Double.isFinite(volts) || volts < RectifierDevice.MIN_PHASE_VOLTS || volts > RectifierDevice.MAX_PHASE_VOLTS)
                return false;
        }
        return true;
    }

    /** Effective source resistance used to limit current at the configured output voltage. */
    public double outputResistance() {
        return RectifierDevice.outputResistance(outputVoltageTarget());
    }

    /** Realized output measurement, reported by the CEE circuit simulation. */
    public void updateOutputVoltage(double volts) {
        double safeVolts = Double.isFinite(volts) ? Math.max(0, Math.abs(volts)) : 0;
        if (differs(dcOutputVoltage, safeVolts, 0.5)) {
            dcOutputVoltage = safeVolts;
            changed();
        }
    }

    /** Stores measured DC load power/current; the 50 kW breaker trips at or above its rating. */
    public void updateOutputLoad(double amps, double watts) {
        double safeAmps = Double.isFinite(amps) ? Math.max(0, Math.abs(amps)) : 0;
        double safeWatts = Double.isFinite(watts) ? Math.max(0, Math.abs(watts)) : 0;
        boolean changed = differs(dcOutputAmps, safeAmps, 0.1) || differs(dcOutputWatts, safeWatts, 100);
        dcOutputAmps = safeAmps;
        dcOutputWatts = safeWatts;
        acInputWatts = safeWatts;
        if (changed) changed();
        if (enabled && safeWatts >= RectifierDevice.CEE_MAX_POWER) tripBreaker(false);
    }

    /**
     * Opens the breaker. Overload ({@code noAc = false}) latches until the player switches it back on;
     * a trip from lost AC input switches back on by itself once the input is back in range.
     */
    public void tripBreaker(boolean noAc) {
        if (tripped) return;
        tripped = true;
        autoReset = noAc;
        validInputTicks = 0;
        enabled = false;
        setPoweredState(false);
        changed();
    }

    public void setEnabled(boolean enabled) {
        if (blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide) return;
        this.enabled = enabled;
        if (enabled) tripped = false;
        autoReset = false;
        setPoweredState(enabled);
        changed();
    }

    private void setPoweredState(boolean powered) {
        var state = blockEntity.getBlockState();
        if (blockEntity.getLevel() != null && state.hasProperty(BlockStateProperties.POWERED)
                && state.getValue(BlockStateProperties.POWERED) != powered) {
            blockEntity.getLevel().setBlock(blockEntity.getBlockPos(), state.setValue(BlockStateProperties.POWERED, powered), Block.UPDATE_ALL);
        }
    }

    public void setSetpoint(int volts) {
        int clamped = clampSetpoint(volts);
        if (setpoint == clamped) return;
        setpoint = clamped;
        changed();
    }

    /** Called by CEE's simulation device after measuring the three incoming phase waveforms. */
    public void updateInput(double lineAverage, double[] phaseRms, double[] lineRms, double[] phaseAngles, double frequency,
                            boolean acb, boolean unsteady) {
        boolean changed = differs(this.lineAverage, lineAverage, 0.5)
                || differs(inputFrequency, frequency, 0.1)
                || inputAcb != acb || inputUnsteady != unsteady;
        this.lineAverage = lineAverage;
        this.inputFrequency = frequency;
        this.inputAcb = acb;
        this.inputUnsteady = unsteady;
        for (int i = 0; i < 3; i++) {
            changed |= differs(this.phaseVolts[i], phaseRms[i], 0.5)
                    || Math.abs(wrap(this.phaseOffsets[i] - phaseAngles[i])) >= 1
                    || differs(this.lineVolts[i], lineRms[i], 0.5);
            this.phaseVolts[i] = phaseRms[i];
            this.phaseOffsets[i] = phaseAngles[i];
            this.lineVolts[i] = lineRms[i];
        }
        if (changed) changed();
    }

    private static boolean differs(double a, double b, double threshold) {
        return Math.abs(a - b) >= threshold;
    }

    private static double wrap(double degrees) {
        degrees %= 360;
        if (degrees > 180) degrees -= 360;
        if (degrees <= -180) degrees += 360;
        return degrees;
    }

    private void changed() {
        blockEntity.setChanged();
        blockEntity.sendData();
    }

    public void animate(float angle) {
        previousKnob = knob;
        knob = angle;
        previousButton = button;
        button = enabled ? 1 : 0;
    }
    public float outputKnobDegrees(float partialTicks) { return previousKnob + (knob - previousKnob) * partialTicks; }
    public float buttonTravel(float partialTicks) { return previousButton + (button - previousButton) * partialTicks; }

    public void tick() {
        if (blockEntity.getLevel() instanceof ServerLevel) {
            var state = blockEntity.getBlockState();
            if (state.hasProperty(BlockStateProperties.POWERED)) enabled = state.getValue(BlockStateProperties.POWERED);
            // auto reset after a no-AC trip (e.g. grid down after a server reboot)
            if (tripped && autoReset && hasValidInput()) {
                if (++validInputTicks >= AUTO_RESET_TICKS) setEnabled(true);
            } else {
                validInputTicks = 0;
            }
        }
        animate((float) (-KNOB_SWEEP * setpoint / RectifierDevice.MAX_SETPOINT));
    }

    public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        enabled = tag.getBoolean("RectifierEnabled");
        setpoint = clampSetpoint(tag.getInt("RectifierSetpoint"));
        lineAverage = tag.getDouble("RectifierLineAverage");
        inputFrequency = tag.getDouble("RectifierInputFrequency");
        inputAcb = tag.getBoolean("RectifierInputAcb");
        inputUnsteady = tag.getBoolean("RectifierInputUnsteady");
        dcOutputVoltage = tag.getDouble("RectifierDcOutputVoltage");
        dcOutputAmps = tag.getDouble("RectifierDcOutputAmps");
        dcOutputWatts = tag.getDouble("RectifierDcOutputWatts");
        acInputWatts = tag.getDouble("RectifierAcInputWatts");
        tripped = tag.getBoolean("RectifierTripped");
        autoReset = tag.getBoolean("RectifierAutoReset");
        for (int i = 0; i < 3; i++) {
            phaseVolts[i] = tag.getDouble("RectifierPhaseVolts" + i);
            lineVolts[i] = tag.getDouble("RectifierLineVolts" + i);
            if (tag.contains("RectifierPhaseOffset" + i)) phaseOffsets[i] = tag.getDouble("RectifierPhaseOffset" + i);
        }
    }
    public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        tag.putBoolean("RectifierEnabled", enabled);
        tag.putInt("RectifierSetpoint", setpoint);
        tag.putDouble("RectifierLineAverage", lineAverage);
        tag.putDouble("RectifierInputFrequency", inputFrequency);
        tag.putBoolean("RectifierInputAcb", inputAcb);
        tag.putBoolean("RectifierInputUnsteady", inputUnsteady);
        tag.putDouble("RectifierDcOutputVoltage", dcOutputVoltage);
        tag.putDouble("RectifierDcOutputAmps", dcOutputAmps);
        tag.putDouble("RectifierDcOutputWatts", dcOutputWatts);
        tag.putDouble("RectifierAcInputWatts", acInputWatts);
        tag.putBoolean("RectifierTripped", tripped);
        tag.putBoolean("RectifierAutoReset", autoReset);
        for (int i = 0; i < 3; i++) {
            tag.putDouble("RectifierPhaseVolts" + i, phaseVolts[i]);
            tag.putDouble("RectifierLineVolts" + i, lineVolts[i]);
            tag.putDouble("RectifierPhaseOffset" + i, phaseOffsets[i]);
        }
    }
}
