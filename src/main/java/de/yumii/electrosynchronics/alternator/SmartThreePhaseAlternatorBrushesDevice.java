package de.yumii.electrosynchronics.alternator;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import com.george_vi.electroenergetics.simulation.electrical_properties.ElectricalProperties;
import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;
import com.google.common.util.concurrent.AtomicDouble;
import net.createmod.catnip.nbt.NBTHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

import java.util.concurrent.atomic.AtomicInteger;

/** 1:1 port of CEE's ThreePhaseAlternatorBrushesDevice (generator + phase winding logic), matched to CEE 1.21.1-1.2.0.
 * Smart part: generator on internal nodes, L1..L3 = grid side behind a breaker (default open). */
public class SmartThreePhaseAlternatorBrushesDevice extends SimpleElectricalDevice {

    public float voltage;
    public float stress;
    public float rpmSpeed;
    public AtomicDouble storedEnergy = new AtomicDouble();
    public AtomicInteger workCounter = new AtomicInteger();
    public VirtualRotor virtualRotor = new VirtualRotor();
    public BlockPos otherBrush;
    public int fast;
    public int slow;
    public float controlModifier;
    public SmartThreePhaseAlternatorBrushesBlockEntity be;
    public PhaseWindingProperties phaseA = new PhaseWindingProperties(0,
            storedEnergy, workCounter, virtualRotor);
    public PhaseWindingProperties phaseB = new PhaseWindingProperties(120,
            storedEnergy, workCounter, virtualRotor);
    public PhaseWindingProperties phaseC = new PhaseWindingProperties(240,
            storedEnergy, workCounter, virtualRotor);

    // ---- Smart part -------------------------------------------------
    // Generator side lives on internal nodes; world pins L1..L3 (1..3) are the grid side and are
    // only joined to the generator through the breaker. Neutral (0) is shared.
    public static final int[] GEN_NODES = {1_000_001, 1_000_002, 1_000_003};
    public static final double BREAKER_RESISTANCE = 0.01;

    /** Breaker: true = closed (generator feeds L1..L3), false = open (default, grid pins dead). */
    public boolean breakerClosed;
    /**
     * Was the breaker really in this tick's circuit? Lua can close it between preTick and
     * postTick; measuring "current" through a breaker the solver never saw gave a phantom
     * EMF / 0.01 ohm current and false overcurrent trips.
     */
    private boolean breakerInCircuit;
    /** Generator counts as stopped below this frequency (Hz) or rotor speed (RPM). */
    private static final double STOPPED_HZ = 1.0, STOPPED_RPM = 1.0;
    /** Breaker trips when the frequency falls this far below its slow average (stall / crash). */
    private static final double TRIP_DROP = 0.85;
    private double slowFrequency;
    /** Drive lost when the EMF falls below this part of its ~2 s average (in one step). */
    private static final double DRIVE_LOST = 0.4;
    /** Breaker opens when the own EMF is below this part of the live grid voltage. */
    private static final double MIN_EMF = 0.5;
    private double slowEmf;
    /** Why the mod opened the breaker by itself last time (not a latched trip). */
    public String openReason = "";
    // ---- Protection (latched): only ces.resetTrip clears it -----------------
    /** Overcurrent trip level in A RMS per phase, 0 = off. Set by ces.setTripCurrent. */
    public double tripCurrent;
    /** Overcurrent must last this long (s) before tripping: inrush of a new load is ignored. */
    public double tripDelay = 1.0;
    private int overTicks;
    public boolean tripped;
    public String tripReason = "";

    // ---- Watchdog: breaker opens when the controlling computer goes silent ----------------
    /** ces.setWatchdog: seconds without any ces call before the breaker opens, 0 = off. */
    public double watchdogSeconds;
    /** game time of the last ces call that touched this alternator. */
    public long lastPing;

    public void ping() {
        this.lastPing = level.getGameTime();
    }

    /** Latched trip: breaker open, sync off, setBreaker(true) refused until reset. */
    public void trip(String reason) {
        this.tripped = true;
        this.tripReason = reason;
        this.breakerClosed = false;
        this.syncEnabled = false;
    }

    public void resetTrip() {
        this.tripped = false;
        this.tripReason = "";
    }

    /** ces.sync: phase-lock generator to the grid every tick. */
    public boolean syncEnabled;

    // Measurement (per tick), index 0..2 = L1..L3
    public final double[] phaseVoltage = new double[3];   // generator RMS L-N
    public final double[] gridVoltage = new double[3];    // grid side RMS L-N
    public final double[] phaseCurrent = new double[3];   // RMS through breaker
    public final double[] phasePower = new double[3];     // active power W
    public double totalPower;
    public double frequency;                               // Hz
    public double phaseAngle;                              // deg, generator L1
    public double phaseOffset = Double.NaN;                // deg, generator EMF L1 vs grid L1 (NaN = no grid)
    private boolean generating;
    // ---- ces.sync = PLL onto the grid --------------------------------------
    // The grid is only measured, never touched: this generator binds its OWN rotor to the
    // grid's phase AND frequency (measured from the grid voltage every tick). After that it
    // sits on the grid through the breaker like any CEE generator, so load sharing and fault
    // current are plain CEE physics. Works on any grid (vanilla CEE generators too).
    /** deg to subtract from the rotor angle next tick (phase error at the end of the last tick). */
    private double pendingSyncCorrection;
    /** grid angular speed (deg per micro tick) to run at next tick, NaN = free running. */
    private double pendingOmega = Double.NaN;
    /** Lock only onto grids within this relative frequency band of the own rotor. */
    private static final double LOCK_BAND = 0.10;
    // Rotor state at the start of the current tick (for the EMF phase reference)
    private double tickStartAngle;
    private double tickOmega;
    private boolean tickReversed;
    /** game time of the tick being simulated (set in preTick, used by measure). */
    private long tickTime;

    // ---- ces.setClock: rotor angle fixed to a clock ---------------------------------------
    // No own rotor dynamics at all: EMF L1 angle = clockAngle + 360 * clockFreq * (t - clockTime) / 20,
    // with t = game time. Every generator given the same clock runs in perfect lockstep, no
    // matter when the Lua call arrives. ces.releaseClock hands the rotor back to CEE.
    public boolean clockLocked;
    public double clockAngle;
    public double clockFreq;
    public long clockTime;
    /** ces.setVoltage: EMF in V RMS L-N instead of CEE's value from the rotor stress, NaN = CEE. */
    public double voltageSet = Double.NaN;
    // Last measured grid L1 angle (deg, at micro tick 0 of tick gridTime) and frequency, for ces.getGridAngle
    public double gridAngleL1 = Double.NaN;
    public double gridFreq;
    public long gridTime;

    public void setClock(double angle, double freq, long time) {
        this.clockAngle = angle;
        this.clockFreq = freq;
        this.clockTime = time;
        this.clockLocked = true;
        this.syncEnabled = false; // the clock is the sync
    }

    /** EMF amplitude (peak) used for the windings. */
    public double emfPeak() {
        return Double.isNaN(voltageSet) ? this.voltage : voltageSet * Math.sqrt(2);
    }

    public SmartThreePhaseAlternatorBrushesDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        // DATA pin: own node, held at 0 V (logic comes later)
        bridges.ground(new InWorldNode(SmartThreePhaseAlternatorBrushesBlock.DATA, pos), 1e3);

        SmartThreePhaseAlternatorBrushesDevice device = this.otherBrush == null ? null :
                deviceSD.getDevice(this.otherBrush, SmartThreePhaseAlternatorBrushesDevice.class);
        ElectricalProperties wire = ElectricalProperties.resistor(0.05);
        double emf = emfPeak();
        this.phaseA.targetVoltage = emf;
        this.phaseB.targetVoltage = emf;
        this.phaseC.targetVoltage = emf;

        this.workCounter.set(0);
        this.phaseA.resistance = this.phaseB.resistance = this.phaseC.resistance = 1;
        this.phaseA.currentSource = this.phaseB.currentSource = this.phaseC.currentSource = 0;
        this.phaseA.stress = this.phaseB.stress = this.phaseC.stress = this.stress;
        this.virtualRotor.totalMicroTicks = bridges.microTicks();
        boolean reversed = this.rpmSpeed < 0;
        this.virtualRotor.rpm = Math.abs(this.rpmSpeed) +
                RandomSource.create(pos.asLong()).nextFloat() * 0.009f +
                this.controlModifier;

        this.virtualRotor.stress = this.stress;
        this.generating = device == null || this.otherBrush.compareTo(pos) > 0;
        if (this.generating) {
            this.tickTime = level.getGameTime();
            int microTicks = Math.max(1, bridges.microTicks());
            double l1Offset = reversed ? 240 : 0;
            if (this.clockLocked) {
                // ces.setClock: angle straight from the clock, CEE's swing has no say
                double omega = 360.0 * this.clockFreq / 20.0 / microTicks;
                double nominal = 360 * (this.virtualRotor.rpm / VirtualRotor.hertzPerRPM()) / 20 / microTicks;
                double at = this.clockAngle + 360.0 * this.clockFreq * ((this.tickTime - this.clockTime) / 20.0);
                // advance() runs before the first sample, so start one step back
                this.virtualRotor.angle = (((at - l1Offset - omega) % 360) + 360) % 360;
                this.virtualRotor.actualOmega = omega;
                this.virtualRotor.angleError = (omega - nominal) * microTicks; // smooth hand-back on release
                this.pendingOmega = Double.NaN;
                this.pendingSyncCorrection = 0;
            } else if (!Double.isNaN(this.pendingOmega)) {
                // ces.sync: bind the own rotor to the grid measured last tick (phase + frequency)
                int micro = Math.max(1, bridges.microTicks());
                double nominal = 360 * (this.virtualRotor.rpm / VirtualRotor.hertzPerRPM()) / 20 / micro;
                this.virtualRotor.actualOmega = this.pendingOmega;
                // keep CEE's swing state consistent, so unlocking continues smoothly
                this.virtualRotor.angleError = (this.pendingOmega - nominal) * micro;
                this.virtualRotor.angle = ((this.virtualRotor.angle - this.pendingSyncCorrection) % 360 + 360) % 360;
                this.pendingOmega = Double.NaN;
                this.pendingSyncCorrection = 0;
            }
            this.tickStartAngle = this.virtualRotor.angle;
            this.tickOmega = this.virtualRotor.actualOmega;
            this.tickReversed = reversed;
            // Same windings as CEE, but onto internal generator nodes instead of L1..L3.
            // Swaps phase A and C if reversed, since speed is passed as an absolute value
            bridges.builder(pos)
                    .connect(GEN_NODES[0], 0, reversed ? this.phaseC : this.phaseA)
                    .connect(GEN_NODES[1], 0, this.phaseB)
                    .connect(GEN_NODES[2], 0, reversed ? this.phaseA : this.phaseC);
        } else {
            // Passive brush: share neutral and generator side with the generating brush
            bridges.bridge(new InWorldNode(0, pos), new InWorldNode(0, this.otherBrush), wire);
            for (int i = 0; i < 3; i++)
                bridges.bridge(new InWorldNode(GEN_NODES[i], pos), new InWorldNode(GEN_NODES[i], this.otherBrush), wire);
        }

        if (this.tripped)
            this.breakerClosed = false;
        autoTrip();
        // Fail safe: computer off, script stopped or chunk unloaded -> nobody watches -> off the grid
        if (this.breakerClosed && this.watchdogSeconds > 0
                && level.getGameTime() - this.lastPing > Math.round(this.watchdogSeconds * 20)) {
            this.breakerClosed = false;
            this.openReason = "watchdog";
        }

        // Breaker: generator side -> grid pins L1..L3 only when closed
        this.breakerInCircuit = this.breakerClosed;
        if (this.breakerInCircuit) {
            for (int i = 0; i < 3; i++)
                bridges.bridge(new InWorldNode(GEN_NODES[i], pos), new InWorldNode(i + 1, pos),
                        ElectricalProperties.resistor(BREAKER_RESISTANCE));
        }

        if (this.slow == this.fast) {
            this.controlModifier *= 0.99f;
        } else {
            int max = -slow + fast;
            float v = max < 0 ? -0.01f : 0.01f;
            this.controlModifier = Mth.clamp(this.controlModifier + v, -Math.abs(max) / 30f, Math.abs(max) / 30f);
        }
    }

    @Override
    public void postTick(SimulationResults results) {
        if (this.be == null && level.isLoaded(pos))
            if (level.getBlockEntity(pos) instanceof SmartThreePhaseAlternatorBrushesBlockEntity be)
                this.be = be;

        measure(results);

        if (this.be != null) {
            if (this.be.isRemoved())
                this.be = null;
            else {
                boolean dirty = false;
                float v = (float) phaseVoltage[0];
                if (Math.abs(this.be.voltage - v) > 2) {
                    this.be.voltage = v;
                    dirty = true;
                }
                for (int i = 0; i < 3; i++) {
                    float pv = (float) phaseVoltage[i];
                    float pi = (float) phaseCurrent[i];
                    if (Math.abs(this.be.phaseVoltage[i] - pv) > 1) {
                        this.be.phaseVoltage[i] = pv;
                        dirty = true;
                    }
                    if (Math.abs(this.be.phaseCurrent[i] - pi) > Math.max(0.05f, Math.abs(pi) * 0.01f)) {
                        this.be.phaseCurrent[i] = pi;
                        dirty = true;
                    }
                }
                if (this.be.breakerClosed != breakerClosed || this.be.syncing != syncEnabled
                        || this.be.tripped != tripped || !this.be.tripReason.equals(tripReason)) {
                    this.be.breakerClosed = breakerClosed;
                    this.be.syncing = syncEnabled;
                    this.be.tripped = tripped;
                    this.be.tripReason = tripReason;
                    dirty = true;
                }
                SmartThreePhaseAlternatorBrushesDevice gen = generator();
                boolean vsChanged = Double.isNaN(gen.voltageSet) != Double.isNaN(this.be.voltageSet)
                        || (!Double.isNaN(gen.voltageSet) && gen.voltageSet != this.be.voltageSet);
                if (this.be.clockLocked != gen.clockLocked || this.be.clockAngle != gen.clockAngle
                        || this.be.clockFreq != gen.clockFreq || this.be.clockTime != gen.clockTime || vsChanged) {
                    this.be.clockLocked = gen.clockLocked;
                    this.be.clockAngle = gen.clockAngle;
                    this.be.clockFreq = gen.clockFreq;
                    this.be.clockTime = gen.clockTime;
                    this.be.voltageSet = gen.voltageSet;
                    dirty = true;
                }
                if (dirty)
                    this.be.sendData();
            }
        }
    }

    /**
     * Opens the breaker automatically while the generator is stopped (so it always starts up
     * with the breaker open) and when its frequency suddenly collapses (stall / crash).
     */
    private void autoTrip() {
        SmartThreePhaseAlternatorBrushesDevice gen = generator();
        double hz = gen.frequency;
        double emf = Math.abs(gen.voltage);   // set by the block entity from the rotor stress, drops at once without drive
        boolean stopped = Math.abs(gen.rpmSpeed) < STOPPED_RPM || !(hz >= STOPPED_HZ);
        boolean collapsed = this.slowFrequency > 5 && hz < this.slowFrequency * TRIP_DROP;
        // Drive lost: rotation gone -> EMF 0 -> the winding would short the grid. Checked here in
        // preTick, before the breaker is put into this tick's circuit, so it never gets there.
        boolean driveLost = this.slowEmf > 1 && emf < this.slowEmf * DRIVE_LOST;
        // Own EMF far below a live grid (drive weak / gone): would only pull the grid down.
        boolean weak = this.gridVoltage[0] > 1 && emf / Math.sqrt(2) < this.gridVoltage[0] * MIN_EMF;
        String why = stopped ? "stopped" : driveLost ? "drive lost" : weak ? "EMF too low" : collapsed ? "frequency collapse" : null;
        if (why != null) {
            if (this.breakerClosed)
                this.openReason = why;
            this.breakerClosed = false;
            this.slowFrequency = stopped ? 0 : hz;
        } else {
            // slow average (~2 s) as reference; follows run-up and normal speed changes
            this.slowFrequency = this.slowFrequency <= 0 ? hz : this.slowFrequency + (hz - this.slowFrequency) * 0.025;
        }
        this.slowEmf = this.slowEmf <= 0 || driveLost ? emf : this.slowEmf + (emf - this.slowEmf) * 0.025;
    }

    /** CEE energy buffer of the windings, 0..100 % (refills by stress per tick, holds 10 ticks). */
    public double energyPercent() {
        double max = Math.abs(stress) * 10;
        return max <= 0 ? 0 : Mth.clamp(storedEnergy.get() / max * 100, 0, 100);
    }

    /** The device whose rotor actually generates (this one, or the paired brush). */
    public SmartThreePhaseAlternatorBrushesDevice generator() {
        if (generating || otherBrush == null)
            return this;
        SmartThreePhaseAlternatorBrushesDevice other = deviceSD.getDevice(otherBrush, SmartThreePhaseAlternatorBrushesDevice.class);
        return other == null ? this : other;
    }

    private void measure(SimulationResults results) {
        SmartThreePhaseAlternatorBrushesDevice gen = generator();
        VirtualRotor rotor = gen.virtualRotor;
        int micro = Math.max(1, rotor.totalMicroTicks);
        // advance() runs once per micro tick, so actualOmega is degrees per micro tick
        frequency = Math.abs(rotor.actualOmega) * micro * 20.0 / 360.0;
        phaseAngle = ((rotor.angle % 360) + 360) % 360;

        double[] n = results.getVoltages(new InWorldNode(0, pos));
        double total = 0;
        double[][] grid = new double[3][];   // grid pin voltages L1..L3 (vs ground; Clarke ignores the common part)
        for (int i = 0; i < 3; i++) {
            double[] g = results.getVoltages(new InWorldNode(GEN_NODES[i], pos));
            double[] w = results.getVoltages(new InWorldNode(i + 1, pos));
            int len = Math.min(n.length, Math.min(g.length, w.length));
            double vg2 = 0, vw2 = 0, i2 = 0, p = 0;
            for (int k = 0; k < len; k++) {
                double vg = g[k] - n[k];
                double vw = w[k] - n[k];
                double cur = breakerInCircuit ? (g[k] - w[k]) / BREAKER_RESISTANCE : 0;
                vg2 += vg * vg;
                vw2 += vw * vw;
                i2 += cur * cur;
                p += vw * cur; // delivered into the grid pins
            }
            if (len > 0) {
                phaseVoltage[i] = Math.sqrt(vg2 / len);
                gridVoltage[i] = Math.sqrt(vw2 / len);
                phaseCurrent[i] = Math.sqrt(i2 / len);
                phasePower[i] = p / len;
            } else {
                phaseVoltage[i] = gridVoltage[i] = phaseCurrent[i] = phasePower[i] = 0;
            }
            total += phasePower[i];
            grid[i] = w;
        }
        totalPower = total;

        // Grid L1 angle in EVERY micro tick from all three phases (Clarke transform), no window:
        // exact even at 8 micro ticks. Phase offset = EMF L1 (rotor angle) minus grid L1.
        phaseOffset = Double.NaN;
        GridAngle ga = gridVoltage[0] > 1 && gen.tickOmega != 0 ? gridAngle(gen, grid) : null;
        if (ga != null) {
            phaseOffset = ga.meanOffset;
            gridAngleL1 = ga.firstPhi;
            gridFreq = ga.omega * micro * 20.0 / 360.0;
            gridTime = gen.tickTime;
        } else {
            gridAngleL1 = Double.NaN;
        }

        // Protection must see the tick before sync hides anything
        if (breakerInCircuit && breakerClosed && !tripped && tripCurrent > 0) {
            int worst = 0;
            for (int i = 1; i < 3; i++)
                if (phaseCurrent[i] > phaseCurrent[worst])
                    worst = i;
            if (phaseCurrent[worst] > tripCurrent) {
                // definite time: must stay above the level for tripDelay seconds
                if (++overTicks > Math.round(tripDelay * 20))
                    trip(String.format(java.util.Locale.ROOT, "overcurrent L%d %.1f A", worst + 1, phaseCurrent[worst]));
            } else {
                overTicks = 0;
            }
        } else {
            overTicks = 0;
        }

        // ces.sync PLL: next tick the rotor starts exactly on the grid angle and runs at the grid
        // speed, so EMF and grid stay together inside the tick too. Only grids with the same
        // phase sequence and within LOCK_BAND of the own speed are locked onto.
        if (syncEnabled && !gen.clockLocked && ga != null && ga.omega > 0
                && Math.abs(ga.omega - gen.tickOmega) <= LOCK_BAND * Math.abs(gen.tickOmega)) {
            gen.pendingOmega = ga.omega;
            gen.pendingSyncCorrection = ga.endOffset;
            phaseOffset = 0; // bound: the rotor starts next tick exactly on the grid angle
        }
    }

    /** Grid L1: speed (deg per micro tick, &gt;0 = same sequence as this generator), offsets vs the EMF. */
    private record GridAngle(double omega, double endOffset, double meanOffset, double firstPhi) {}

    private static GridAngle gridAngle(SmartThreePhaseAlternatorBrushesDevice gen, double[][] grid) {
        int len = Math.min(grid[0].length, Math.min(grid[1].length, grid[2].length));
        if (len < 2)
            return null;
        // Not reversed: L1 = A(t), L2 = A(t+120), L3 = A(t+240) -> alpha = sin, beta = cos.
        // Reversed: L1 is winding C, L2/L3 swap order -> beta flips sign.
        double sign = gen.tickReversed ? -1 : 1;
        double l1Offset = gen.tickReversed ? 240 : 0;
        double prev = 0, unwrapped = 0, first = 0, sumOffset = 0, lastOffset = 0;
        for (int k = 0; k < len; k++) {
            double alpha = (2 * grid[0][k] - grid[1][k] - grid[2][k]) / 3.0;
            double beta = (grid[1][k] - grid[2][k]) / Math.sqrt(3);
            double phi = Math.toDegrees(Math.atan2(alpha, sign * beta));
            if (k == 0) {
                unwrapped = first = phi;
            } else {
                unwrapped += wrap(phi - prev);
            }
            prev = phi;
            // advance() runs before each micro tick's sample
            double emf = gen.tickStartAngle + gen.tickOmega * (k + 1) + l1Offset;
            lastOffset = wrap(emf - phi);
            sumOffset += Math.toRadians(lastOffset);
        }
        double omega = (unwrapped - first) / (len - 1);
        return new GridAngle(omega, lastOffset, wrap(Math.toDegrees(sumOffset / len)), (first % 360 + 360) % 360);
    }

    private static double wrap(double deg) {
        return ((deg + 180) % 360 + 360) % 360 - 180;
    }

    @Override
    public void read(CompoundTag tag) {
        this.controlModifier = tag.getFloat("ControlModifier");
        this.stress = tag.getFloat("Stress");
        this.voltage = tag.getFloat("Voltage");
        this.rpmSpeed = tag.getFloat("RPM");
        this.storedEnergy.set(tag.getFloat("StoredEnergy"));
        this.virtualRotor.angle = tag.getFloat("Angle");
        this.otherBrush = tag.contains("OtherBrush") ? NBTHelper.readBlockPos(tag, "OtherBrush") : null;
        this.fast = tag.getInt("Fast");
        this.slow = tag.getInt("Slow");
        this.breakerClosed = tag.getBoolean("Breaker");
        this.syncEnabled = tag.getBoolean("Sync");
        this.tripCurrent = tag.getDouble("TripCurrent");
        if (tag.contains("TripDelay"))
            this.tripDelay = tag.getDouble("TripDelay");
        this.tripped = tag.getBoolean("Tripped");
        this.tripReason = tag.getString("TripReason");
        this.clockLocked = tag.getBoolean("Clock");
        this.clockAngle = tag.getDouble("ClockAngle");
        this.clockFreq = tag.getDouble("ClockFreq");
        this.clockTime = tag.getLong("ClockTime");
        this.voltageSet = tag.contains("VoltageSet") ? tag.getDouble("VoltageSet") : Double.NaN;
        this.watchdogSeconds = tag.getDouble("Watchdog");
        this.lastPing = tag.getLong("LastPing");
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putFloat("ControlModifier", this.controlModifier);
        tag.putFloat("Stress", this.stress);
        tag.putFloat("Voltage", this.voltage);
        tag.putFloat("RPM", this.rpmSpeed);
        tag.putFloat("Angle", (float) this.virtualRotor.angle);
        tag.putDouble("StoredEnergy", this.storedEnergy.get());
        if (this.otherBrush != null)
            tag.put("OtherBrush", NbtUtils.writeBlockPos(this.otherBrush));
        if (this.slow != 0)
            tag.putInt("Slow", slow);
        if (this.fast != 0)
            tag.putInt("Fast", fast);
        if (this.breakerClosed)
            tag.putBoolean("Breaker", true);
        if (this.syncEnabled)
            tag.putBoolean("Sync", true);
        if (this.tripCurrent > 0)
            tag.putDouble("TripCurrent", this.tripCurrent);
        tag.putDouble("TripDelay", this.tripDelay);
        if (this.tripped) {
            tag.putBoolean("Tripped", true);
            tag.putString("TripReason", this.tripReason);
        }
        if (this.clockLocked) {
            tag.putBoolean("Clock", true);
            tag.putDouble("ClockAngle", this.clockAngle);
            tag.putDouble("ClockFreq", this.clockFreq);
            tag.putLong("ClockTime", this.clockTime);
        }
        if (!Double.isNaN(this.voltageSet))
            tag.putDouble("VoltageSet", this.voltageSet);
        if (this.watchdogSeconds > 0) {
            tag.putDouble("Watchdog", this.watchdogSeconds);
            tag.putLong("LastPing", this.lastPing);
        }
    }

    public static class PhaseWindingProperties extends MicroTickingElectricalProperties {
        final float offset;
        public double targetVoltage;
        public double v;
        public double stress;
        final AtomicDouble storedEnergy;
        final AtomicInteger workCounter;
        final VirtualRotor virtualRotor;

        public PhaseWindingProperties(float offset, AtomicDouble storedEnergy, AtomicInteger workCounter,
                                      VirtualRotor virtualRotor) {
            this.offset = offset;
            this.storedEnergy = storedEnergy;
            this.workCounter = workCounter;
            this.virtualRotor = virtualRotor;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            if (workCounter.getAndIncrement() % 3 == 0) {
                virtualRotor.advance();
            }
            double angle = virtualRotor.angle + offset;
            v = targetVoltage * Math.sin(Math.toRadians(angle));

            double energy = storedEnergy.get();
            if (energy <= 0) {
                this.resistance = 1e3;
                this.currentSource = 0;
                return;
            }

            double maxPower = energy / 3.0;
            double rs = (v * v) / (4.0 * maxPower);
            rs = Math.max(rs, 0.01);

            this.resistance = rs;
            this.currentSource = v / rs;
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
            double angle = virtualRotor.angle + offset;
            double vd =
                    allVoltages[n1 * totalMicroTicks + microTick] -
                    allVoltages[n2 * totalMicroTicks + microTick];
            double current = (v - vd) / this.resistance;

            double powerDelivered = Math.abs(current * vd);
            storedEnergy.addAndGet(-powerDelivered / totalMicroTicks);

            double torque = -current * Math.cos(Math.toRadians(angle));

            virtualRotor.torqueAccumulated += torque;

            int iig = workCounter.incrementAndGet();
            if (iig % 6 == 0) { // if this is the last one executed in this micro tick
                storedEnergy.updateAndGet(e -> Mth.clamp(e + (stress / totalMicroTicks), 0, stress * 10));
            }

            if (iig == totalMicroTicks * 6) { // if this is the last one executed in this game tick
                virtualRotor.swing();
            }
        }
    }
}
