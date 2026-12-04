package de.yumii.electrosynchronics;

import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import de.yumii.electrosynchronics.cee.RectifierClient;
import de.yumii.electrosynchronics.cee.RectifierDevice;

import java.util.HashMap;
import java.util.Map;

/** Experimental-branch CEE Rectifier casing, node layout and click zones. */
public class CeeRectifierBlock extends SimpleElectricalDeviceBlock<RectifierDevice>
        implements IBE<RectifierBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public static final int DC_POSITIVE = 0, DC_NEGATIVE = 1, DATA = 2, L1 = 3, L2 = 4, L3 = 5, NEUTRAL = 6;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static final AABB OUTPUT_KNOB = box16(9, 5, 8.5, 11, 7, 10.5);
    static final AABB BUTTON = box16(5, 5, 8.5, 7, 7, 10.5);
    private static final AABB TOP_RAIL = box16(3, 14, 12, 13, 16, 16);
    private static final AABB BOTTOM_RAIL = box16(3, 0, 12, 13, 2, 16);
    private static final AABB DATA_PIN = box16(1, 7, 11, 2, 11, 15);
    private static final AABB[] PINS = {TOP_RAIL, BOTTOM_RAIL, DATA_PIN};
    private static final AABB[] MODEL_BOXES = {box16(2, 2, 9, 14, 14, 16), TOP_RAIL, BOTTOM_RAIL, DATA_PIN, OUTPUT_KNOB, BUTTON};
    private static final VoxelShape[] SHAPES = {shape(0), shape(90), shape(180), shape(270)};

    public enum Zone { NONE, KNOB, BUTTON, BODY }

    private static Vec3 rail(double x, boolean top) {
        return new Vec3(x / 16, top ? 0.875 : 0.125, 0.875);
    }

    private static final Map<Integer, Vec3> NODES = Map.of(
            L1, rail(5, true), L2, rail(8, true), L3, rail(11, true),
            DC_NEGATIVE, rail(11, false), NEUTRAL, rail(8, false), DC_POSITIVE, rail(5, false),
            DATA, new Vec3(1.0 / 16, 9.0 / 16, 13.0 / 16));

    public CeeRectifierBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, BlockStateProperties.POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    public static int angleFor(BlockState state) {
        return switch (state.getValue(FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** Position of a CEE connection in the model's north-facing frame. */
    public static Vec3 nodeInModel(int id) { return NODES.get(id); }

    private static AABB rotateBox(AABB box, int angle) {
        Vec3 a = rotate(new Vec3(box.minX, 0, box.minZ), angle);
        Vec3 b = rotate(new Vec3(box.maxX, 0, box.maxZ), angle);
        return new AABB(Math.min(a.x, b.x), box.minY, Math.min(a.z, b.z),
                Math.max(a.x, b.x), box.maxY, Math.max(a.z, b.z));
    }

    private static VoxelShape shape(int angle) {
        VoxelShape shape = Shapes.empty();
        for (AABB box : MODEL_BOXES) shape = Shapes.or(shape, Shapes.create(rotateBox(box, angle)));
        return shape;
    }

    public static VoxelShape shape(BlockState state) { return SHAPES[angleFor(state) / 90]; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    public static Zone zone(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (hit.getDirection().getAxis() == Direction.Axis.Y || isWireTool(held)) return Zone.NONE;
        int angle = angleFor(state);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB pin : PINS) if (hits(pin, angle, local)) return Zone.NONE;
        if (hits(OUTPUT_KNOB, angle, local)) return Zone.KNOB;
        return hits(BUTTON, angle, local) ? Zone.BUTTON : Zone.BODY;
    }

    private static boolean hits(AABB box, int angle, Vec3 point) {
        return rotateBox(box, angle).inflate(1.0e-4).contains(point);
    }

    private static boolean isWireTool(ItemStack stack) {
        return stack.getItem() instanceof com.george_vi.electroenergetics.content.bundled_wire.BundledWireItem
                || stack.getItem() instanceof com.george_vi.electroenergetics.content.wire_spool.EmptySpoolItem
                || stack.getItem() instanceof com.george_vi.electroenergetics.content.wire_spool.HangingWireSpoolItem
                || stack.getItem() instanceof com.george_vi.electroenergetics.content.wire_spool.WireSpoolItem;
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof RectifierBlockEntity be)) return InteractionResult.PASS;
        return switch (zone(state, pos, hit, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) RectifierClient.openScreen(pos);
                yield InteractionResult.SUCCESS;
            }
            case BUTTON -> {
                if (!level.isClientSide) be.rectifier().setEnabled(!be.rectifier().isEnabled());
                yield InteractionResult.SUCCESS;
            }
            case KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public SimulatedDeviceType<RectifierDevice> getDevice() {
        return ElectroSynchronics.RECTIFIER_DEVICE.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Component.translatable(switch (id) {
            case DC_POSITIVE -> "node.electrosynchronics.dc_positive";
            case DC_NEGATIVE -> "node.electrosynchronics.dc_negative";
            case DATA -> "node.electrosynchronics.data";
            case L1 -> "node.electrosynchronics.l1";
            case L2 -> "node.electrosynchronics.l2";
            case L3 -> "node.electrosynchronics.l3";
            default -> "node.electrosynchronics.neutral";
        });
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleFor(state);
        Map<Integer, Vec3> rotated = new HashMap<>();
        NODES.forEach((id, point) -> rotated.put(id, rotate(point, angle)));
        return rotated;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 point = NODES.get(id);
        return point == null ? null : rotate(point, angleFor(state));
    }

    private static Vec3 rotate(Vec3 point, int degrees) {
        if (degrees == 0) return point;
        double angle = Math.toRadians(degrees), c = Math.cos(angle), s = Math.sin(angle);
        double x = point.x - .5, z = point.z - .5;
        return new Vec3(.5 + x * c - z * s, point.y, .5 + x * s + z * c);
    }

    @Override
    public Class<RectifierBlockEntity> getBlockEntityClass() { return RectifierBlockEntity.class; }

    @Override
    public BlockEntityType<? extends RectifierBlockEntity> getBlockEntityType() {
        return ElectroSynchronics.RECTIFIER_BE.get();
    }
}
