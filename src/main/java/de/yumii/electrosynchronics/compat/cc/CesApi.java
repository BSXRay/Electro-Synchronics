package de.yumii.electrosynchronics.compat.cc;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.newclear.ccceaddon.device.CEEComputerDevice;
import com.newclear.ccceaddon.lua.CEEComputerComponents;
import com.newclear.ccceaddon.lua.CEEComputerHost;
import com.newclear.ccceaddon.registry.CCEEWireTypes;
import com.newclear.ccceaddon.util.CEEDataIndicators;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.george_vi.electroenergetics.simulation.infrastructure.WireData;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesBlock;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesBlockEntity;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesDevice;
import de.yumii.electrosynchronics.meter.DataMeterBlock;
import de.yumii.electrosynchronics.meter.DataMeterBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import com.newclear.ccceaddon.util.CEEWireEpoch;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import java.util.List;

/**
 * Lua API "ces" on CEE Electric Computers. Devices are found the same way the addon finds
 * speakers: computer signal pin -> peripheral (data) cable -> the device's DATA pin.
 */
public class CesApi implements ILuaAPI {
    private final IComputerSystem system;

    public CesApi(IComputerSystem system) {
        this.system = system;
    }

    @Override
    public String[] getNames() {
        return new String[]{"ces"};
    }

    // ---- Lua functions -------------------------------------------------

    /**
     * ces.getID(pin) -> id, ... : IDs of all smart alternators on that pin (nil if none).
     * Alternators without an ID are skipped.
     */
    @LuaFunction(mainThread = true)
    public final Object[] getID(int pin) throws LuaException {
        List<String> ids = new ArrayList<>();
        for (SmartThreePhaseAlternatorBrushesBlockEntity be : alternatorsOnPin(pin)) {
            pulse(pin, be);
            String id = be.getAlternatorId();
            if (!id.isEmpty())
                ids.add(id);
        }
        return ids.isEmpty() ? null : ids.toArray();
    }

    /** ces.getCurrent(pin, id) -> l1, l2, l3 : RMS current in A through the breaker (0 when open). */
    @LuaFunction(mainThread = true)
    public final Object[] getCurrent(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        return three(d.phaseCurrent);
    }

    /** ces.getAlternatorVoltage(pin, id) -> l1, l2, l3 : generator side RMS voltage L-N in V. */
    @LuaFunction(mainThread = true)
    public final Object[] getAlternatorVoltage(int pin, String id) throws LuaException {
        return three(device(pin, id).phaseVoltage);
    }

    /** ces.getGridVoltage(pin, id) -> l1, l2, l3 : grid side (pins L1..L3) RMS voltage L-N in V. */
    @LuaFunction(mainThread = true)
    public final Object[] getGridVoltage(int pin, String id) throws LuaException {
        return three(device(pin, id).gridVoltage);
    }

    /** ces.getPower(pin, id) -> total, l1, l2, l3 : active power in W delivered to the grid. */
    @LuaFunction(mainThread = true)
    public final Object[] getPower(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        return new Object[]{d.totalPower, d.phasePower[0], d.phasePower[1], d.phasePower[2]};
    }

    /** ces.getPhase(pin, id) -> deg : generator L1 phase angle, 0..360. */
    @LuaFunction(mainThread = true)
    public final double getPhase(int pin, String id) throws LuaException {
        return device(pin, id).phaseAngle;
    }

    /** ces.getPhaseOffset(pin, id) -> deg or nil : generator L1 vs grid L1, -180..180. nil if no grid voltage. */
    @LuaFunction(mainThread = true)
    public final Object[] getPhaseOffset(int pin, String id) throws LuaException {
        double o = device(pin, id).phaseOffset;
        return Double.isNaN(o) ? null : new Object[]{o};
    }

    /** ces.getFreq(pin, id) -> Hz : generator frequency. */
    @LuaFunction(mainThread = true)
    public final double getFreq(int pin, String id) throws LuaException {
        return device(pin, id).frequency;
    }

    /** ces.sync(pin, id) : keep the generator phase-locked to the grid (offset forced to 0) until cancelSync. */
    @LuaFunction(mainThread = true)
    public final boolean sync(int pin, String id) throws LuaException {
        device(pin, id).syncEnabled = true;
        saved(pin, id);
        return true;
    }

    /** ces.cancelSync(pin, id) : stop ces.sync. */
    @LuaFunction(mainThread = true)
    public final boolean cancelSync(int pin, String id) throws LuaException {
        device(pin, id).syncEnabled = false;
        saved(pin, id);
        return true;
    }

    /** ces.setBreaker(pin, id, closed) : true = closed (generator on L1..L3), false = open. */
    @LuaFunction(value = {"setBreaker", "setbreaker"}, mainThread = true)
    public final boolean setBreaker(int pin, String id, boolean closed) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        if (closed && d.tripped)
            return false; // latched trip: ces.resetTrip first
        d.breakerClosed = closed;
        saved(pin, id);
        return closed;
    }

    /** ces.getBreaker(pin, id) -> true when closed. The mod opens it by itself on stop / stall. */
    @LuaFunction(mainThread = true)
    public final boolean getBreaker(int pin, String id) throws LuaException {
        return device(pin, id).breakerClosed;
    }

    /** ces.isSyncing(pin, id) -> true while ces.sync is active. */
    @LuaFunction(mainThread = true)
    public final boolean isSyncing(int pin, String id) throws LuaException {
        return device(pin, id).syncEnabled;
    }

    /**
     * ces.setTripCurrent(pin, id, amps [, delay]) : overcurrent trip per phase (A RMS), 0 = off.
     * It trips only after the current stayed above amps for delay seconds (default 1, 0 = instant).
     * Saved in the alternator.
     */
    @LuaFunction(mainThread = true)
    public final boolean setTripCurrent(int pin, String id, double amps, Optional<Double> delay) throws LuaException {
        if (!Double.isFinite(amps) || amps < 0)
            throw new LuaException("ces: trip current must be >= 0");
        double d = delay.orElse(1.0);
        if (!Double.isFinite(d) || d < 0 || d > 60)
            throw new LuaException("ces: trip delay must be 0..60 s");
        SmartThreePhaseAlternatorBrushesDevice dev = device(pin, id);
        dev.tripCurrent = amps;
        dev.tripDelay = d;
        saved(pin, id);
        return true;
    }

    /** ces.isTripped(pin, id) -> tripped, reason */
    @LuaFunction(mainThread = true)
    public final Object[] isTripped(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        return new Object[]{d.tripped, d.tripReason};
    }

    /** ces.resetTrip(pin, id) : clears a latched trip. The breaker stays open. */
    @LuaFunction(mainThread = true)
    public final boolean resetTrip(int pin, String id) throws LuaException {
        device(pin, id).resetTrip();
        saved(pin, id);
        return true;
    }

    /**
     * ces.getGridAngle(pin, id) -> angle, freq, time : grid L1 angle (deg, 0..360) measured on this
     * alternator's grid pins at the start of game tick time, and the grid frequency (Hz).
     * nil without grid voltage. Feed it straight into ces.setClock.
     */
    @LuaFunction(mainThread = true)
    public final Object[] getGridAngle(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        if (Double.isNaN(d.gridAngleL1))
            return null;
        return new Object[]{d.gridAngleL1, d.gridFreq, (double) d.gridTime};
    }

    /**
     * ces.setClock(pin, id, angle, freq [, time]) : fix the rotor to a clock. EMF L1 angle =
     * angle + 360 * freq * (t - time) / 20 at game tick t (time defaults to now). The own rotor
     * dynamics are off; generators with the same clock never drift apart. Turns ces.sync off.
     */
    @LuaFunction(mainThread = true)
    public final boolean setClock(int pin, String id, double angle, double freq, Optional<Double> time) throws LuaException {
        if (!Double.isFinite(angle))
            throw new LuaException("ces: angle must be a number");
        if (!Double.isFinite(freq) || freq < 0.1 || freq > 1000)
            throw new LuaException("ces: freq must be 0.1..1000 Hz");
        SmartThreePhaseAlternatorBrushesBlockEntity be = byId(pin, id);
        long now = be.getLevel() != null ? be.getLevel().getGameTime() : 0;
        double t = time.orElse((double) now);
        if (!Double.isFinite(t))
            throw new LuaException("ces: time must be a game tick");
        device(pin, id).generator().setClock(((angle % 360) + 360) % 360, freq, Math.round(t));
        saved(pin, id);
        return true;
    }

    /** ces.releaseClock(pin, id) : rotor runs free again (CEE physics, or ces.sync). */
    @LuaFunction(mainThread = true)
    public final boolean releaseClock(int pin, String id) throws LuaException {
        device(pin, id).generator().clockLocked = false;
        saved(pin, id);
        return true;
    }

    /** ces.getClock(pin, id) -> angle, freq, time or nil when not locked. */
    @LuaFunction(mainThread = true)
    public final Object[] getClock(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id).generator();
        return d.clockLocked ? new Object[]{d.clockAngle, d.clockFreq, (double) d.clockTime} : null;
    }

    /** ces.getTime() -> current game tick (the time base of the clock functions). */
    @LuaFunction(mainThread = true)
    public final double getTime() throws LuaException {
        return host().getLevel() == null ? 0 : host().getLevel().getGameTime();
    }

    /**
     * ces.setVoltage(pin, id, volts) : EMF in V RMS L-N instead of CEE's value from the rotor
     * stress. nil = back to CEE. Power stays limited by the stress (energy buffer).
     */
    @LuaFunction(mainThread = true)
    public final boolean setVoltage(int pin, String id, Optional<Double> volts) throws LuaException {
        double v = volts.orElse(Double.NaN);
        if (volts.isPresent() && (!Double.isFinite(v) || v < 0 || v > 1e6))
            throw new LuaException("ces: voltage must be 0..1000000 V");
        device(pin, id).generator().voltageSet = v;
        saved(pin, id);
        return true;
    }

    /**
     * ces.setWatchdog(pin, id, seconds) : fail safe. If no ces call reaches this alternator for
     * that long (computer off, script stopped, chunk unloaded), the mod opens the breaker
     * (openReason "watchdog"). 0 = off. Every ces call resets it.
     */
    @LuaFunction(mainThread = true)
    public final boolean setWatchdog(int pin, String id, double seconds) throws LuaException {
        if (!Double.isFinite(seconds) || seconds < 0 || seconds > 600)
            throw new LuaException("ces: watchdog must be 0..600 s");
        SmartThreePhaseAlternatorBrushesDevice d = device(pin, id);
        d.watchdogSeconds = seconds;
        saved(pin, id);
        return true;
    }

    // ---- synchroscope / frequency meter ------------------------------------------------

    /** ces.getMeterID(pin) -> id, kind, id, kind, ... : meters with an ID on that pin (nil if none). */
    @LuaFunction(mainThread = true)
    public final Object[] getMeterID(int pin) throws LuaException {
        List<Object> out = new ArrayList<>();
        for (DataMeterBlockEntity be : metersOnPin(pin)) {
            pulse(pin, be);
            if (!be.getMeterId().isEmpty()) {
                out.add(be.getMeterId());
                out.add(be.kind() == DataMeterBlock.Kind.SYNCHROSCOPE ? "synchroscope" : "frequency_meter");
            }
        }
        return out.isEmpty() ? null : out.toArray();
    }

    /** ces.setFrequency(pin, id, hz) : frequency meter shows exactly this value. */
    @LuaFunction(mainThread = true)
    public final boolean setFrequency(int pin, String id, double hz) throws LuaException {
        if (!Double.isFinite(hz))
            throw new LuaException("ces: hz must be a number");
        meter(pin, id, DataMeterBlock.Kind.FREQUENCY_METER).write(hz, 0, Double.NaN, -1);
        return true;
    }

    /**
     * ces.setSynchroscope(pin, id, offset [, angle [, hz [, tick]]]) : needle = offset in deg
     * (generator vs grid, as ces.getPhaseOffset). angle / hz / tick only show in the goggles.
     */
    @LuaFunction(mainThread = true)
    public final boolean setSynchroscope(int pin, String id, double offset, Optional<Double> angle,
                                         Optional<Double> hz, Optional<Double> tick) throws LuaException {
        if (!Double.isFinite(offset))
            throw new LuaException("ces: offset must be a number");
        double o = ((offset + 180) % 360 + 360) % 360 - 180;
        double a = angle.filter(Double::isFinite).map(v -> (v % 360 + 360) % 360).orElse(Double.NaN);
        double f = hz.filter(Double::isFinite).orElse(Double.NaN);
        long t = tick.filter(Double::isFinite).map(Math::round).orElse(-1L);
        meter(pin, id, DataMeterBlock.Kind.SYNCHROSCOPE).write(f, o, a, t);
        return true;
    }

    /**
     * ces.clearMeter(pin, id [, kind]) : meter back to "no data" (needle 0). kind = "synchroscope" /
     * "frequency_meter" picks one type; without it every meter with that ID is cleared.
     */
    @LuaFunction(mainThread = true)
    public final boolean clearMeter(int pin, String id, Optional<String> kind) throws LuaException {
        DataMeterBlock.Kind k = null;
        if (kind.isPresent()) {
            k = switch (kind.get()) {
                case "synchroscope" -> DataMeterBlock.Kind.SYNCHROSCOPE;
                case "frequency_meter" -> DataMeterBlock.Kind.FREQUENCY_METER;
                default -> throw new LuaException("ces: kind must be \"synchroscope\" or \"frequency_meter\"");
            };
            meter(pin, id, k).clear();
            return true;
        }
        boolean any = false;
        for (DataMeterBlockEntity be : metersOnPin(pin))
            if (be.getMeterId().equals(id)) {
                pulse(pin, be);
                be.clear();
                any = true;
            }
        if (!any)
            throw new LuaException("ces: no meter with ID '" + id + "' on pin " + pin);
        return true;
    }

    /** ces.getStatus(pin, id) -> table with every value of one alternator (one call, one tick). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus(int pin, String id) throws LuaException {
        return status(id, device(pin, id));
    }

    /** ces.getAll(pin) -> { [id] = status table, ... } for every alternator with an ID on the pin. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getAll(int pin) throws LuaException {
        Map<String, Object> all = new LinkedHashMap<>();
        for (SmartThreePhaseAlternatorBrushesBlockEntity be : alternatorsOnPin(pin)) {
            String id = be.getAlternatorId();
            if (id.isEmpty() || all.containsKey(id) || !(be.getLevel() instanceof ServerLevel level))
                continue;
            SmartThreePhaseAlternatorBrushesDevice d = DevicesSavedData.load(level)
                    .getDevice(be.getBlockPos(), SmartThreePhaseAlternatorBrushesDevice.class);
            if (d == null)
                continue;
            pulse(pin, be);
            d.ping();
            all.put(id, status(id, d));
        }
        return all;
    }

    private static Map<String, Object> status(String id, SmartThreePhaseAlternatorBrushesDevice d) {
        Map<String, Object> t = new HashMap<>();
        t.put("id", id);
        t.put("current", list(d.phaseCurrent));
        t.put("voltage", list(d.phaseVoltage));
        t.put("grid", list(d.gridVoltage));
        t.put("power", d.totalPower);
        t.put("phasePower", list(d.phasePower));
        t.put("freq", d.frequency);
        t.put("phase", d.phaseAngle);
        if (!Double.isNaN(d.phaseOffset))
            t.put("offset", d.phaseOffset);
        t.put("breaker", d.breakerClosed);
        t.put("sync", d.syncEnabled);
        t.put("tripped", d.tripped);
        t.put("tripReason", d.tripReason);
        t.put("tripCurrent", d.tripCurrent);
        t.put("tripDelay", d.tripDelay);
        t.put("openReason", d.openReason);
        t.put("watchdog", d.watchdogSeconds);
        SmartThreePhaseAlternatorBrushesDevice gen = d.generator();
        t.put("energy", gen.energyPercent());
        t.put("capacity", (double) Math.abs(gen.stress));
        t.put("emf", gen.emfPeak() / Math.sqrt(2));
        t.put("clock", gen.clockLocked);
        if (!Double.isNaN(gen.voltageSet))
            t.put("voltageSet", gen.voltageSet);
        if (!Double.isNaN(d.gridAngleL1)) {
            t.put("gridAngle", d.gridAngleL1);
            t.put("gridTime", (double) d.gridTime);
        }
        return t;
    }

    /** 1-based Lua list {l1, l2, l3}. */
    private static Map<Integer, Object> list(double[] v) {
        Map<Integer, Object> m = new HashMap<>();
        for (int i = 0; i < v.length; i++)
            m.put(i + 1, v[i]);
        return m;
    }

    /** Mark CEE's device save data dirty so breaker / sync state is written to disk. */
    private void saved(int pin, String id) throws LuaException {
        if (byId(pin, id).getLevel() instanceof ServerLevel level)
            DevicesSavedData.load(level).setDirty();
    }

    private static Object[] three(double[] v) {
        return new Object[]{v[0], v[1], v[2]};
    }

    // ---- lookup --------------------------------------------------------

    private CEEComputerHost host() throws LuaException {
        CEEComputerHost host = system.getComponent(CEEComputerComponents.CEE_HOST);
        if (host == null)
            throw new LuaException("ces: not a CEE computer");
        return host;
    }

    private List<SmartThreePhaseAlternatorBrushesBlockEntity> alternatorsOnPin(int pin) throws LuaException {
        CEEComputerHost host = host();
        int count = host.getSignalCount();
        if (pin < 1 || pin > count)
            throw new LuaException("ces: pin must be 1.." + count + ", got " + pin);
        if (!(host.getLevel() instanceof ServerLevel level))
            throw new LuaException("ces: no server level");

        List<InWorldNode> ends = cachedDataPins(level, pinNode(host, pin));

        List<SmartThreePhaseAlternatorBrushesBlockEntity> result = new ArrayList<>();
        for (InWorldNode node : ends) {
            if (level.getBlockEntity(node.sourcePos()) instanceof SmartThreePhaseAlternatorBrushesBlockEntity be && !result.contains(be))
                result.add(be);
        }
        result.sort(Comparator.comparingLong(be -> be.getBlockPos().asLong()));
        return result;
    }

    private static InWorldNode pinNode(CEEComputerHost host, int pin) {
        return new InWorldNode(host.nodeBase() + CEEComputerDevice.signalNodeOffset(pin - 1), host.getBlockPos());
    }

    /** Lights the indicator bulbs on the data cables between the computer pin and this alternator. */
    private void pulse(int pin, BlockEntity be) {
        try {
            CEEComputerHost host = host();
            if (host.getLevel() instanceof ServerLevel level)
                CEEDataIndicators.pulse(level, pinNode(host, pin), be.getBlockPos());
        } catch (Throwable ignored) {
            // visual only
        }
    }

    private static final int MAX_NODES = 512;
    /** Cable walks are cached until wires change (addon epoch) or this many ticks pass (safety). */
    private static final long CACHE_TICKS = 100;

    private record WalkKey(ResourceKey<Level> dim, InWorldNode start) {}
    private record WalkResult(int epoch, long time, List<InWorldNode> ends) {}
    private static final Map<WalkKey, WalkResult> WALKS = new ConcurrentHashMap<>();

    private static List<InWorldNode> cachedDataPins(ServerLevel level, InWorldNode start) {
        WalkKey key = new WalkKey(level.dimension(), start);
        int epoch = CEEWireEpoch.wires(level.dimension());
        long now = level.getGameTime();
        WalkResult r = WALKS.get(key);
        if (r != null && r.epoch() == epoch && now - r.time() >= 0 && now - r.time() < CACHE_TICKS)
            return r.ends();
        List<InWorldNode> ends = List.copyOf(dataPins(level, start));
        if (WALKS.size() > 1024)
            WALKS.clear();
        WALKS.put(key, new WalkResult(epoch, now, ends));
        return ends;
    }

    /**
     * All smart alternator and meter DATA nodes reachable over peripheral (data) cable. Unlike the addon's
     * CableGraph this walks on through alternator DATA pins, so alternators can be daisy-chained.
     */
    private static List<InWorldNode> dataPins(ServerLevel level, InWorldNode start) {
        InfrastructureSavedData infra = InfrastructureSavedData.load(level);
        List<InWorldNode> found = new ArrayList<>();
        Set<InWorldNode> seen = new HashSet<>();
        ArrayDeque<InWorldNode> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && seen.size() < MAX_NODES) {
            InWorldNode node = queue.removeFirst();
            for (InWorldNodeConnection c : infra.getConnections(node)) {
                WireData data = infra.getConnectionData(c);
                if (data == null || !CCEEWireTypes.same(data.wireType(), CCEEWireTypes.PERIPHERAL_CABLE.get()))
                    continue;
                InWorldNode next = c.node1().equals(node) ? c.node2() : c.node1();
                if (next.sourcePos().equals(start.sourcePos()) || !seen.add(next))
                    continue; // back into the computer, or already visited
                if (isDataPin(level, next))
                    found.add(next);
                queue.add(next); // keep walking: daisy chain
            }
        }
        return found;
    }

    /** DATA pin of a smart alternator or of a synchroscope / frequency meter. */
    private static boolean isDataPin(ServerLevel level, InWorldNode node) {
        if (!level.isLoaded(node.sourcePos()))
            return false;
        BlockEntity be = level.getBlockEntity(node.sourcePos());
        return (be instanceof SmartThreePhaseAlternatorBrushesBlockEntity && node.id() == SmartThreePhaseAlternatorBrushesBlock.DATA)
                || (be instanceof DataMeterBlockEntity && node.id() == DataMeterBlock.DATA);
    }

    private List<DataMeterBlockEntity> metersOnPin(int pin) throws LuaException {
        CEEComputerHost host = host();
        int count = host.getSignalCount();
        if (pin < 1 || pin > count)
            throw new LuaException("ces: pin must be 1.." + count + ", got " + pin);
        if (!(host.getLevel() instanceof ServerLevel level))
            throw new LuaException("ces: no server level");
        List<DataMeterBlockEntity> result = new ArrayList<>();
        for (InWorldNode node : cachedDataPins(level, pinNode(host, pin)))
            if (level.getBlockEntity(node.sourcePos()) instanceof DataMeterBlockEntity be && !result.contains(be))
                result.add(be);
        result.sort(Comparator.comparingLong(be -> be.getBlockPos().asLong()));
        return result;
    }

    private DataMeterBlockEntity meter(int pin, String id, DataMeterBlock.Kind kind) throws LuaException {
        // filter by type first: a synchroscope and a frequency meter may share an ID
        for (DataMeterBlockEntity be : metersOnPin(pin))
            if (be.getMeterId().equals(id) && (kind == null || be.kind() == kind)) {
                pulse(pin, be);
                return be;
            }
        throw new LuaException("ces: no " + (kind == null ? "meter" : name(kind)) + " with ID '" + id + "' on pin " + pin);
    }

    private static String name(DataMeterBlock.Kind kind) {
        return kind == DataMeterBlock.Kind.SYNCHROSCOPE ? "synchroscope" : "frequency meter";
    }

    private SmartThreePhaseAlternatorBrushesBlockEntity byId(int pin, String id) throws LuaException {
        for (SmartThreePhaseAlternatorBrushesBlockEntity be : alternatorsOnPin(pin))
            if (be.getAlternatorId().equals(id)) {
                pulse(pin, be);
                return be;
            }
        throw new LuaException("ces: no alternator with ID '" + id + "' on pin " + pin);
    }

    private SmartThreePhaseAlternatorBrushesDevice device(int pin, String id) throws LuaException {
        SmartThreePhaseAlternatorBrushesBlockEntity be = byId(pin, id);
        if (be.getLevel() instanceof ServerLevel level) {
            SmartThreePhaseAlternatorBrushesDevice d = DevicesSavedData.load(level)
                    .getDevice(be.getBlockPos(), SmartThreePhaseAlternatorBrushesDevice.class);
            if (d != null) {
                d.ping(); // every ces call keeps the watchdog happy
                return d;
            }
        }
        throw new LuaException("ces: alternator '" + id + "' is not simulated yet");
    }
}
