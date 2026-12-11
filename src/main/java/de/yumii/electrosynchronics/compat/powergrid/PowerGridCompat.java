package de.yumii.electrosynchronics.compat.powergrid;

import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import de.yumii.electrosynchronics.CouplingRectifierBlock;
import de.yumii.electrosynchronics.CouplingRectifierBlockEntity;
import de.yumii.electrosynchronics.ElectroSynchronics;
import de.yumii.electrosynchronics.cee.RectifierDevice;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Power Grid is optional: everything that touches its classes (the grid-coupling rectifier) lives here
 * and is only loaded when the mod is present. Nothing outside this package may reference these classes.
 */
public final class PowerGridCompat {
    public static final String MOD_ID = "powergrid";

    public static DeferredBlock<CouplingRectifierBlock> COUPLING_RECTIFIER;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<CouplingRectifierBlockEntity>> COUPLING_RECTIFIER_BE;
    public static DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RectifierDevice>> COUPLING_RECTIFIER_DEVICE;

    private PowerGridCompat() {}

    /** Registers the grid-coupling rectifier and returns its item (for the creative tab). */
    public static DeferredItem<BlockItem> register(DeferredRegister.Blocks blocks, DeferredRegister.Items items,
                                                   DeferredRegister<BlockEntityType<?>> blockEntities,
                                                   DeferredRegister<SimulatedDeviceType<?>> devices) {
        COUPLING_RECTIFIER = blocks.register("cee_coupling_rectifier",
                () -> new CouplingRectifierBlock(BlockBehaviour.Properties.of()
                        .mapColor(MapColor.METAL).strength(2.0f, 6.0f).noOcclusion()));
        COUPLING_RECTIFIER_BE = blockEntities.register("cee_coupling_rectifier", () -> BlockEntityType.Builder.of(
                (pos, state) -> new CouplingRectifierBlockEntity(COUPLING_RECTIFIER_BE.get(), pos, state),
                COUPLING_RECTIFIER.get()).build(null));
        COUPLING_RECTIFIER_DEVICE = devices.register("coupling_rectifier", () -> new SimulatedDeviceType<>(
                ResourceLocation.fromNamespaceAndPath(ElectroSynchronics.MOD_ID, "coupling_rectifier"),
                (type, level, pos, savedData) -> new RectifierDevice(level, pos, savedData, type)));
        return items.registerSimpleBlockItem("cee_coupling_rectifier", COUPLING_RECTIFIER);
    }
}
