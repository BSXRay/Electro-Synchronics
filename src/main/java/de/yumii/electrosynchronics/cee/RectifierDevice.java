package de.yumii.electrosynchronics.cee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/** Reads the CEE three-phase input shared by both rectifier blocks. */
public final class RectifierDevice extends SimpleElectricalDevice {
    public static final int DC_POSITIVE = 0, DC_NEGATIVE = 1, DATA = 2, L1 = 3, L2 = 4, L3 = 5, NEUTRAL = 6;
    public static final double CEE_MAX_POWER = 50_000.0;
    public static final double MIN_PHASE_VOLTS = 5_000.0;
    public static final double MAX_PHASE_VOLTS = 20_000.0;
    private static final double OUTPUT_RESISTANCE = 0.00001;
    public static final int MAX_SETPOINT = 4000;

    public static double outputResistance(double volts) {
        return volts > 0 ? OUTPUT_RESISTANCE : 1.0e7;
    }

    public enum State {
        OFF, NO_AC, UNSTEADY, READY, OVERVOLTAGE, RUNNING, LIMIT, TRIPPED;
        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private double[] l1Samples, l2Samples, l3Samples;
    private double previousL1;
    private double previousCrossing = Double.NaN;
    private long sampleCursor;
    private double frequency;

    public RectifierDevice(Level level, BlockPos pos, DevicesSavedData savedData, SimulatedDeviceType<?> type) {
        super(level, pos, savedData, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        RectifierState state = currentState();
        double target = state == null ? 0 : state.outputVoltageTarget();
        BridgeCollector.Builder output = bridges.builder(pos);
        if (!ceeDcOutput()) {
            // Grid coupling: DC side lives in Power Grid, nothing on the CEE DC nodes.
        } else if (target > 0.5) {
            output.voltageSourceWithResistance(DC_NEGATIVE, DC_POSITIVE, outputResistance(target), target);
        } else {
            output.resistor(DC_POSITIVE, DC_NEGATIVE, outputResistance(0));
        }

        // Model the DC load as a balanced three-phase AC load. This is the deliberately simple
        // rectifier model: all three input legs carry one third of the measured output power.
        if (state != null && state.hasValidInput() && state.isEnabled() && !state.isTripped()) {
            double inputWatts = Math.min(CEE_MAX_POWER, state.dcWatts());
            if (inputWatts > 1) {
                double wattsPerLeg = inputWatts / 3.0;
                double[] lineVolts = {state.lineVolts(0), state.lineVolts(1), state.lineVolts(2)};
                int[][] legs = {{L1, L2}, {L2, L3}, {L3, L1}};
                for (int i = 0; i < legs.length; i++) {
                    double resistance = Math.max(0.001, lineVolts[i] * lineVolts[i] / wattsPerLeg);
                    output.resistor(legs[i][0], legs[i][1], resistance);
                }
            }
        }
    }

    @Override
    public void postTick(SimulationResults results) {
        l1Samples = results.getVoltages(new InWorldNode(L1, pos), l1Samples);
        l2Samples = results.getVoltages(new InWorldNode(L2, pos), l2Samples);
        l3Samples = results.getVoltages(new InWorldNode(L3, pos), l3Samples);
        int length = Math.min(l1Samples.length, Math.min(l2Samples.length, l3Samples.length));
        if (length < 2) {
            resetFrequency();
            RectifierState state = currentState();
            if (state != null && ceeDcOutput()) state.updateOutputVoltage(0);
            updateHost(0, new double[3], new double[3], new double[3], 0, false, false);
            if (state != null && state.isEnabled()) state.tripBreaker(true);
            return;
        }

        double[][] phases = new double[3][length];
        double[] rawL1 = new double[length];
        for (int i = 0; i < length; i++) {
            // Use the instantaneous three-phase average as the neutral reference. This works
            // for both blocks: the coupling model only exposes the three CEE phase terminals.
            double virtualNeutral = (l1Samples[i] + l2Samples[i] + l3Samples[i]) / 3.0;
            phases[0][i] = l1Samples[i] - virtualNeutral;
            phases[1][i] = l2Samples[i] - virtualNeutral;
            phases[2][i] = l3Samples[i] - virtualNeutral;
            rawL1[i] = phases[0][i];
        }

        updateFrequency(rawL1, length);
        double[] phaseRms = new double[3];
        for (int phase = 0; phase < 3; phase++) phaseRms[phase] = rms(phases[phase]);
        double[] lineRms = {
                rms(difference(phases[0], phases[1])),
                rms(difference(phases[1], phases[2])),
                rms(difference(phases[2], phases[0]))
        };
        double lineAverage = (lineRms[0] + lineRms[1] + lineRms[2]) / 3.0;
        if (lineAverage < MIN_PHASE_VOLTS * Math.sqrt(3)) resetFrequency();
        double[] offsets = frequency > 0 ? phaseOffsets(phases, frequency) : new double[3];

        // Frequency balance and phase sequence intentionally do not trip this simplified unit;
        // each of the three phase voltages only needs to be present and within its voltage band.
        boolean unsteady = false;
        boolean acb = wrap(offsets[1] - offsets[0]) > 0;
        double dcOutput = Math.abs(results.getVoltageAt(pos, DC_POSITIVE, DC_NEGATIVE));
        double dcCurrent = Math.abs(results.getCurrentThrough(pos, DC_POSITIVE, DC_NEGATIVE));
        double dcWatts = dcOutput * dcCurrent;
        RectifierState state = currentState();
        boolean ceeDc = ceeDcOutput();
        if (!ceeDc && state != null) dcWatts = state.dcWatts(); // measured on the Power Grid side
        if (state != null && ceeDc) {
            state.updateOutputVoltage(dcOutput);
            state.updateOutputLoad(dcCurrent, dcWatts);
        }
        updateHost(lineAverage, phaseRms, lineRms, offsets, frequency, acb, unsteady);
        if (state != null && state.isEnabled()) {
            if (!state.hasValidInput()) state.tripBreaker(true);
            else if (dcWatts >= CEE_MAX_POWER) state.tripBreaker(false);
        }
    }

    /** False for the grid coupling rectifier: its DC output (and load measurement) is on the Power Grid side. */
    private boolean ceeDcOutput() {
        // via the Host interface, not instanceof: the coupling class needs Power Grid (optional)
        return !(level.isLoaded(pos) && level.getBlockEntity(pos) instanceof RectifierState.Host host && !host.ceeDcOutput());
    }

    private RectifierState currentState() {
        if (!level.isLoaded(pos)) return null;
        return RectifierState.of(level.getBlockEntity(pos));
    }

    private void updateHost(double lineAverage, double[] phaseRms, double[] lineRms, double[] offsets,
                            double hz, boolean acb, boolean unsteady) {
        if (!level.isLoaded(pos) || level.getBlockEntity(pos) == null) return;
        RectifierState state = RectifierState.of(level.getBlockEntity(pos));
        if (state != null) state.updateInput(lineAverage, phaseRms, lineRms, offsets, hz, acb, unsteady);
    }

    private void updateFrequency(double[] samples, int length) {
        for (double sample : samples) {
            if (previousL1 <= 0 && sample > 0) {
                double crossing = sampleCursor - previousL1 / (sample - previousL1);
                if (!Double.isNaN(previousCrossing)) {
                    double periodSamples = crossing - previousCrossing;
                    double measured = length * 20.0 / periodSamples;
                    if (measured >= 1 && measured <= 200) {
                        frequency = frequency == 0 ? measured : frequency * 0.65 + measured * 0.35;
                    }
                }
                previousCrossing = crossing;
            }
            previousL1 = sample;
            sampleCursor++;
        }
    }

    private static double[] phaseOffsets(double[][] phases, double hz) {
        int length = phases[0].length;
        double[] rawAngles = new double[3];
        for (int phase = 0; phase < 3; phase++) {
            double mean = 0;
            for (double sample : phases[phase]) mean += sample;
            mean /= length;
            double real = 0, imaginary = 0;
            for (int i = 0; i < length; i++) {
                double angle = 2.0 * Math.PI * hz * i / (length * 20.0);
                double centered = phases[phase][i] - mean;
                real += centered * Math.cos(angle);
                imaginary += centered * Math.sin(angle);
            }
            rawAngles[phase] = Math.toDegrees(Math.atan2(-imaginary, real));
        }
        return new double[]{0, wrap(rawAngles[1] - rawAngles[0]), wrap(rawAngles[2] - rawAngles[0])};
    }

    private static double[] difference(double[] first, double[] second) {
        double[] result = new double[Math.min(first.length, second.length)];
        for (int i = 0; i < result.length; i++) result[i] = first[i] - second[i];
        return result;
    }

    private static double rms(double[] samples) {
        if (samples.length == 0) return 0;
        double mean = 0;
        for (double sample : samples) mean += sample;
        mean /= samples.length;
        double sum = 0;
        for (double sample : samples) {
            double centered = sample - mean;
            sum += centered * centered;
        }
        return Math.sqrt(sum / samples.length);
    }

    private static double wrap(double degrees) {
        degrees %= 360;
        if (degrees > 180) degrees -= 360;
        if (degrees <= -180) degrees += 360;
        return degrees;
    }

    private void resetFrequency() {
        previousL1 = 0;
        previousCrossing = Double.NaN;
        sampleCursor = 0;
        frequency = 0;
    }

    @Override
    public void read(CompoundTag tag) {
        previousL1 = tag.getDouble("InputPreviousL1");
        previousCrossing = tag.contains("InputPreviousCrossing") ? tag.getDouble("InputPreviousCrossing") : Double.NaN;
        sampleCursor = tag.getLong("InputSampleCursor");
        frequency = tag.getDouble("InputFrequency");
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("InputPreviousL1", previousL1);
        if (!Double.isNaN(previousCrossing)) tag.putDouble("InputPreviousCrossing", previousCrossing);
        tag.putLong("InputSampleCursor", sampleCursor);
        tag.putDouble("InputFrequency", frequency);
    }
}
