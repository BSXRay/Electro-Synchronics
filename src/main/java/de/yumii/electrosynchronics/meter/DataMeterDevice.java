package de.yumii.electrosynchronics.meter;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/** Only the DATA node, held at 0 V like the alternator's DATA pin. No logic yet. */
public class DataMeterDevice extends SimpleElectricalDevice {
    public DataMeterDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        bridges.ground(new InWorldNode(DataMeterBlock.DATA, pos), 1e3);
    }

    @Override
    public void postTick(SimulationResults results) {
    }

    @Override
    public void read(CompoundTag tag) {
    }

    @Override
    public void write(CompoundTag tag) {
    }
}
