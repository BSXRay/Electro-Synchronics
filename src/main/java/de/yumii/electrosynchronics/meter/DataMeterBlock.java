package de.yumii.electrosynchronics.meter;

import com.george_vi.electroenergetics.CEEShapes;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.NodeConfigurator;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import de.yumii.electrosynchronics.ElectroSynchronics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Synchroscope / frequency meter casing (edited from CEE's meters) with a single DATA pin on top.
 * The dial is only drawn for now; no measurement logic yet.
 */
public class DataMeterBlock extends SimpleElectricalDeviceBlock<DataMeterDevice>
        implements IWrenchable, IBE<DataMeterBlockEntity>, ProperWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int DATA = 0;

    /** Top middle pin of CEE's metering layout (synchroscope: former L2 top, frequency meter: former top pin). */
    public static final NodeConfigurator NODES = new NodeConfigurator.Builder()
            .add(8, 14, 14)
            .simple(Direction.NORTH);

    public enum Kind { SYNCHROSCOPE, FREQUENCY_METER }

    private final Kind kind;
    private final Supplier<BlockEntityType<DataMeterBlockEntity>> beType;

    public DataMeterBlock(Properties properties, Kind kind, Supplier<BlockEntityType<DataMeterBlockEntity>> beType) {
        super(properties);
        this.kind = kind;
        this.beType = beType;
        registerDefaultState(defaultBlockState().setValue(WATERLOGGED, false).setValue(FACING, Direction.NORTH));
    }

    public Kind kind() { return kind; }

    @Override
    public SimulatedDeviceType<DataMeterDevice> getDevice() {
        return ElectroSynchronics.DATA_METER_DEVICE.get();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WATERLOGGED, FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CEEShapes.ENERGY_METER.get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withWater(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        updateWater(level, state, pos);
        return state;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return fluidState(state);
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return NODES.getNodes(state.getValue(FACING));
    }

    @Override
    public @Nullable Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return NODES.getNodePos(state.getValue(FACING), id);
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        // CEE overlay bolds the root; child with explicit bold=false stays normal (same as the alternator)
        return Component.empty().append(Component.translatable("node.electrosynchronics.alternator_data")
                .withStyle(s -> s.withBold(false)));
    }

    @Override
    public Class<DataMeterBlockEntity> getBlockEntityClass() {
        return DataMeterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends DataMeterBlockEntity> getBlockEntityType() {
        return beType.get();
    }
}
