package de.yumii.electrosynchronics;

import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.foundation.block.IBE;
import de.yumii.electrosynchronics.cee.RectifierClient;
import de.yumii.electrosynchronics.cee.RectifierDevice;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.LevelTickAccess;
import org.patryk3211.powergrid.electricity.base.HorizontalElectricBlock;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Experimental CEE Grid-Coupling Rectifier: CEE three-phase input, Power Grid DC terminals. */
public class CouplingRectifierBlock extends HorizontalElectricBlock
        implements IBE<CouplingRectifierBlockEntity>, ElectricalDeviceBlock<RectifierDevice> {
    private static final int[] CEE_PHASES = {RectifierDevice.L1, RectifierDevice.L2, RectifierDevice.L3};
    private static final TerminalBoundingBox[] DC_TERMINALS = {
            new TerminalBoundingBox(IDecoratedTerminal.POSITIVE, 4, 0, 12, 6, 2, 16, 0.02).withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(IDecoratedTerminal.NEGATIVE, 10, 0, 12, 12, 2, 16, 0.02).withColor(IDecoratedTerminal.BLUE)
    };

    public CouplingRectifierBlock(Properties properties) {
        super(properties);
        BlockState north = defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH);
        setTerminalCollection(HorizontalElectricBlock.horizontalNorthTerminals(this, DC_TERMINALS, CeeRectifierBlock.shape(north)));
        registerDefaultState(north.setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CeeRectifierBlock.shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CeeRectifierBlock.shape(state);
    }

    @Override public boolean accepts(ItemStack wireStack) { return true; }
    @Override public InteractionResult onWrenched(BlockState state, UseOnContext context) { return InteractionResult.PASS; }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CouplingRectifierBlockEntity be)) return super.useWithoutItem(state, level, pos, player, hit);
        return switch (CeeRectifierBlock.zone(state, pos, hit, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) RectifierClient.openScreen(pos);
                yield InteractionResult.SUCCESS;
            }
            case BUTTON -> {
                if (!level.isClientSide) be.rectifier().setEnabled(!be.rectifier().isEnabled());
                yield InteractionResult.SUCCESS;
            }
            case KNOB -> InteractionResult.CONSUME;
            default -> super.useWithoutItem(state, level, pos, player, hit);
        };
    }

    @Override public Class<CouplingRectifierBlockEntity> getBlockEntityClass() { return CouplingRectifierBlockEntity.class; }
    @Override public BlockEntityType<? extends CouplingRectifierBlockEntity> getBlockEntityType() { return de.yumii.electrosynchronics.compat.powergrid.PowerGridCompat.COUPLING_RECTIFIER_BE.get(); }
    @Override public SimulatedDeviceType<RectifierDevice> getDevice() { return de.yumii.electrosynchronics.compat.powergrid.PowerGridCompat.COUPLING_RECTIFIER_DEVICE.get(); }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        Map<Integer, Vec3> nodes = new HashMap<>();
        for (int id : CEE_PHASES) nodes.put(id, getNodePosition(level, pos, state, id));
        return nodes;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 model = CeeRectifierBlock.nodeInModel(id);
        return model == null || id < RectifierDevice.L1 || id > RectifierDevice.L3
                ? null : rotateY(model, CeeRectifierBlock.angleFor(state));
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case RectifierDevice.L1 -> Component.translatable("node.electrosynchronics.l1");
            case RectifierDevice.L2 -> Component.translatable("node.electrosynchronics.l2");
            case RectifierDevice.L3 -> Component.translatable("node.electrosynchronics.l3");
            default -> Component.translatable("node.electrosynchronics.phase", id - RectifierDevice.L1 + 1);
        };
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        LevelTickAccess<Block> ticks = level.getBlockTicks();
        if (!ticks.hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        List<Integer> ids = new ArrayList<>(getNodePositions(level, pos, state).keySet());
        InfrastructureSavedData.load(level).registerOrUpdateNodes(pos, ids);
        super.tick(state, level, pos, random);
    }

    private static Vec3 rotateY(Vec3 point, int degrees) {
        return switch (degrees) {
            case 90 -> new Vec3(1 - point.z, point.y, point.x);
            case 180 -> new Vec3(1 - point.x, point.y, 1 - point.z);
            case 270 -> new Vec3(point.z, point.y, 1 - point.x);
            default -> point;
        };
    }
}
