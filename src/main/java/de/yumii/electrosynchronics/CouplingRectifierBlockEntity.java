package de.yumii.electrosynchronics;

import de.yumii.electrosynchronics.cee.RectifierDevice;
import de.yumii.electrosynchronics.cee.RectifierState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;

/** Power Grid DC output and CEE panel state for the coupling rectifier. */
public class CouplingRectifierBlockEntity extends ElectricBlockEntity implements RectifierState.Host {
    private final RectifierState rectifier = new RectifierState(this, RectifierDevice.CEE_MAX_POWER);
    private ProvidedVoltageSourceCoupling dcOutput;

    public CouplingRectifierBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    @Override public RectifierState rectifier() { return rectifier; }
    @Override public boolean ceeDcOutput() { return false; }

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder circuit) {
        circuit.setTerminalCount(2);
        FloatingNode positive = circuit.terminalNode(0);
        FloatingNode negative = circuit.terminalNode(1);
        dcOutput = circuit.addInternalNode(ProvidedVoltageSourceCoupling.class, positive, negative, 0.02f);
        dcOutput.setVoltageProvider(() -> rectifier.outputVoltageTarget());
        dcOutput.setResistanceProvider(() -> (float) rectifier.outputResistance());
    }

    @Override public void tick() {
        super.tick();
        rectifier.tick();
        if (dcOutput != null && level != null && !level.isClientSide) {
            double volts = rectifier.outputVoltageTarget();
            double amps = Math.abs(dcOutput.getCurrent());
            rectifier.updateOutputVoltage(volts);
            rectifier.updateOutputLoad(amps, volts * amps);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        rectifier.read(tag, registries, clientPacket);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        rectifier.write(tag, registries, clientPacket);
    }
}
