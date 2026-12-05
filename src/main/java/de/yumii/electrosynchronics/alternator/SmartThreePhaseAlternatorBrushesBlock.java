package de.yumii.electrosynchronics.alternator;

import com.george_vi.electroenergetics.foundation.nodes.NodeConfigurator;
import net.minecraft.network.chat.Component;
import com.george_vi.electroenergetics.CEEShapes;
import com.george_vi.electroenergetics.content.rotor.AlternatorRotorBlock;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.CEELang;
import com.george_vi.electroenergetics.foundation.base.DirectionalKineticElectricBlock;
import com.simibubi.create.foundation.block.IBE;
import de.yumii.electrosynchronics.ElectroSynchronics;
import net.createmod.catnip.data.Iterate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Map;

/** 1:1 port of CEE's ThreePhaseAlternatorBrushesBlock (nodes, shape, placement, redstone speed trim). */
public class SmartThreePhaseAlternatorBrushesBlock extends DirectionalKineticElectricBlock<SmartThreePhaseAlternatorBrushesDevice>
        implements IBE<SmartThreePhaseAlternatorBrushesBlockEntity> {

    public static final int NEUTRAL = 0, PHASE_1 = 1, PHASE_2 = 2, PHASE_3 = 3, DATA = 4;

    /** CEE's THREE_PHASE_BRUSH nodes + DATA pin, 1 px behind neutral (no logic yet). */
    public static final NodeConfigurator NODES = new NodeConfigurator.Builder()
            .add(8, 7, 2)
            .add(13, 7, 13)
            .add(8, 7, 14)
            .add(3, 7, 13)
            .add(8, 12, 2)
            .simple();

    public SmartThreePhaseAlternatorBrushesBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CEEShapes.ALTERNATOR_BRUSHES.get(state.getValue(FACING));
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return NODES.getNodes(state.getValue(FACING).getOpposite());
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return NODES.getNodePos(state.getValue(FACING).getOpposite(), id);
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        if (id == DATA)
            // CEE overlay bolds the root; child with explicit bold=false stays normal
            return Component.empty().append(Component.translatable("node.electrosynchronics.alternator_data")
                    .withStyle(s -> s.withBold(false)));
        return id == 0 ? CEELang.nodeLabel("neutral") :
                id == 1 ? CEELang.nodeLabel("phase_1") :
                id == 2 ? CEELang.nodeLabel("phase_2") :
                        CEELang.nodeLabel("phase_3");
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public SimulatedDeviceType<SmartThreePhaseAlternatorBrushesDevice> getDevice() {
        return ElectroSynchronics.SMART_ALTERNATOR_DEVICE.get();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    @Override
    public Direction getPreferredFacing(BlockPlaceContext context) {
        Direction preferred = super.getPreferredFacing(context);
        if (!context.getPlayer().isShiftKeyDown()) {
            BlockPos clickedPos = context.getClickedPos();
            for (Direction d : Iterate.directions) {
                if (context.getLevel().getBlockState(clickedPos.relative(d)).getBlock() instanceof AlternatorRotorBlock) {
                    preferred = d;
                }
            }
        }
        if (preferred == null || context.getPlayer().isShiftKeyDown())
            preferred = context.getNearestLookingDirection();
        if (context.getPlayer().isShiftKeyDown())
            preferred = preferred.getOpposite();

        return preferred;
    }

    /** Right-click with a named name tag: set the alternator ID. Name tag is not used up. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.NAME_TAG))
            return super.useItemOn(stack, state, level, pos, player, hand, hit);

        applyNameTag(stack, level, pos, player);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Sets the alternator ID from a named name tag (server side). Name tag is not consumed. */
    public static void applyNameTag(ItemStack stack, Level level, BlockPos pos, Player player) {
        if (level.isClientSide)
            return;
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        if (name == null) {
            player.displayClientMessage(Component.translatable("electrosynchronics.alternator_id.need_name"), true);
            return;
        }
        if (level.getBlockEntity(pos) instanceof SmartThreePhaseAlternatorBrushesBlockEntity be) {
            String id = name.getString();
            be.setAlternatorId(id);
            player.displayClientMessage(Component.translatable("electrosynchronics.alternator_id.set", id), true);
        } else if (level.getBlockEntity(pos) instanceof de.yumii.electrosynchronics.meter.DataMeterBlockEntity meter) {
            String id = name.getString();
            meter.setMeterId(id);
            player.displayClientMessage(Component.translatable("electrosynchronics.meter_id.set", id), true);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!(level instanceof ServerLevel sl))
            return;

        SmartThreePhaseAlternatorBrushesDevice data = DevicesSavedData.load(sl).getDevice(pos, SmartThreePhaseAlternatorBrushesDevice.class);
        if (data == null)
            return;
        Direction fastDirection = state.getValue(FACING).getAxis().isVertical() ? Direction.EAST : state.getValue(FACING).getClockWise();
        data.fast = level.getSignal(pos.relative(fastDirection), fastDirection.getOpposite());
        Direction slowDirection = state.getValue(FACING).getAxis().isVertical() ? Direction.WEST : state.getValue(FACING).getCounterClockWise();
        data.slow = level.getSignal(pos.relative(slowDirection), slowDirection.getOpposite());
    }

    @Override
    public Class<SmartThreePhaseAlternatorBrushesBlockEntity> getBlockEntityClass() {
        return SmartThreePhaseAlternatorBrushesBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SmartThreePhaseAlternatorBrushesBlockEntity> getBlockEntityType() {
        return ElectroSynchronics.SMART_ALTERNATOR_BE.get();
    }
}
