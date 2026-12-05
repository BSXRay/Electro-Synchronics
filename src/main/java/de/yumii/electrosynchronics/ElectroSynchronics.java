package de.yumii.electrosynchronics;

import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.simibubi.create.AllCreativeModeTabs;
import de.yumii.electrosynchronics.cee.RectifierNetworking;
import de.yumii.electrosynchronics.cee.RectifierDevice;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesBlock;
import de.yumii.electrosynchronics.meter.DataMeterBlock;
import de.yumii.electrosynchronics.meter.DataMeterBlockEntity;
import de.yumii.electrosynchronics.meter.DataMeterDevice;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesBlockEntity;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesDevice;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ElectroSynchronics.MOD_ID)
public class ElectroSynchronics {
    public static final String MOD_ID = "electrosynchronics";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, MOD_ID);

    public static final DeferredBlock<CeeRectifierBlock> CEE_RECTIFIER = BLOCKS.register("cee_rectifier",
            () -> new CeeRectifierBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(1.5f, 6.0f).noOcclusion()));

    public static final DeferredBlock<CouplingRectifierBlock> COUPLING_RECTIFIER = BLOCKS.register("cee_coupling_rectifier",
            () -> new CouplingRectifierBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2.0f, 6.0f).noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RectifierBlockEntity>> RECTIFIER_BE =
            BLOCK_ENTITIES.register("cee_rectifier", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RectifierBlockEntity(ElectroSynchronics.RECTIFIER_BE.get(), pos, state),
                    CEE_RECTIFIER.get()).build(null));

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RectifierDevice>> RECTIFIER_DEVICE =
            DEVICES.register("rectifier", () -> new SimulatedDeviceType<>(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MOD_ID, "rectifier"),
                    (type, level, pos, savedData) -> new RectifierDevice(level, pos, savedData, type)));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CouplingRectifierBlockEntity>> COUPLING_RECTIFIER_BE =
            BLOCK_ENTITIES.register("cee_coupling_rectifier", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CouplingRectifierBlockEntity(ElectroSynchronics.COUPLING_RECTIFIER_BE.get(), pos, state),
                    COUPLING_RECTIFIER.get()).build(null));

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<RectifierDevice>> COUPLING_RECTIFIER_DEVICE =
            DEVICES.register("coupling_rectifier", () -> new SimulatedDeviceType<>(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MOD_ID, "coupling_rectifier"),
                    (type, level, pos, savedData) -> new RectifierDevice(level, pos, savedData, type)));

    // Smart three-phase alternator brushes: 1:1 port of CEE's three_phase_alternator_brushes logic.
    public static final DeferredBlock<SmartThreePhaseAlternatorBrushesBlock> SMART_ALTERNATOR = BLOCKS.register("smart_three_phase_alternator_brushes",
            () -> new SmartThreePhaseAlternatorBrushesBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.ANDESITE)
                    .mapColor(MapColor.COLOR_GRAY)));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmartThreePhaseAlternatorBrushesBlockEntity>> SMART_ALTERNATOR_BE =
            BLOCK_ENTITIES.register("smart_three_phase_alternator_brushes", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new SmartThreePhaseAlternatorBrushesBlockEntity(ElectroSynchronics.SMART_ALTERNATOR_BE.get(), pos, state),
                    SMART_ALTERNATOR.get()).build(null));

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<SmartThreePhaseAlternatorBrushesDevice>> SMART_ALTERNATOR_DEVICE =
            DEVICES.register("smart_three_phase_alternator_brushes", () -> new SimulatedDeviceType<>(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MOD_ID, "smart_three_phase_alternator_brushes"),
                    (type, level, pos, savedData) -> new SmartThreePhaseAlternatorBrushesDevice(level, pos, savedData, type)));

    // Synchroscope / frequency meter (edited CEE meters) with one DATA pin, display only for now
    public static final DeferredBlock<DataMeterBlock> SYNCHROSCOPE = BLOCKS.register("synchroscope",
            () -> new DataMeterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f).noOcclusion(), DataMeterBlock.Kind.SYNCHROSCOPE, () -> ElectroSynchronics.SYNCHROSCOPE_BE.get()));

    public static final DeferredBlock<DataMeterBlock> FREQUENCY_METER = BLOCKS.register("frequency_meter",
            () -> new DataMeterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 6.0f).noOcclusion(), DataMeterBlock.Kind.FREQUENCY_METER, () -> ElectroSynchronics.FREQUENCY_METER_BE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DataMeterBlockEntity>> SYNCHROSCOPE_BE =
            BLOCK_ENTITIES.register("synchroscope", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new DataMeterBlockEntity(ElectroSynchronics.SYNCHROSCOPE_BE.get(), pos, state),
                    SYNCHROSCOPE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DataMeterBlockEntity>> FREQUENCY_METER_BE =
            BLOCK_ENTITIES.register("frequency_meter", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new DataMeterBlockEntity(ElectroSynchronics.FREQUENCY_METER_BE.get(), pos, state),
                    FREQUENCY_METER.get()).build(null));

    public static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<DataMeterDevice>> DATA_METER_DEVICE =
            DEVICES.register("data_meter", () -> new SimulatedDeviceType<>(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MOD_ID, "data_meter"),
                    (type, level, pos, savedData) -> new DataMeterDevice(level, pos, savedData, type)));

    public static final DeferredItem<BlockItem> CEE_RECTIFIER_ITEM = ITEMS.registerSimpleBlockItem("cee_rectifier", CEE_RECTIFIER);
    public static final DeferredItem<BlockItem> COUPLING_RECTIFIER_ITEM = ITEMS.registerSimpleBlockItem("cee_coupling_rectifier", COUPLING_RECTIFIER);
    public static final DeferredItem<BlockItem> SMART_ALTERNATOR_ITEM = ITEMS.registerSimpleBlockItem("smart_three_phase_alternator_brushes", SMART_ALTERNATOR);
    public static final DeferredItem<BlockItem> SYNCHROSCOPE_ITEM = ITEMS.registerSimpleBlockItem("synchroscope", SYNCHROSCOPE);
    public static final DeferredItem<BlockItem> FREQUENCY_METER_ITEM = ITEMS.registerSimpleBlockItem("frequency_meter", FREQUENCY_METER);

    private static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.electrosynchronics"))
                    .withTabsBefore(AllCreativeModeTabs.PALETTES_CREATIVE_TAB.getId())
                    .icon(() -> new ItemStack(CEE_RECTIFIER_ITEM.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(CEE_RECTIFIER_ITEM.get());
                        output.accept(COUPLING_RECTIFIER_ITEM.get());
                        output.accept(SMART_ALTERNATOR_ITEM.get());
                        output.accept(SYNCHROSCOPE_ITEM.get());
                        output.accept(FREQUENCY_METER_ITEM.get());
                    })
                    .build());

    public ElectroSynchronics(IEventBus modEventBus, ModContainer modContainer) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        DEVICES.register(modEventBus);
        TABS.register(modEventBus);
        modEventBus.addListener(RectifierNetworking::register);

        // "ces" Lua API for CEE Electric Computers (optional)
        if (net.neoforged.fml.ModList.get().isLoaded(de.yumii.electrosynchronics.compat.cc.CesIntegration.CC_MOD_ID)
                && net.neoforged.fml.ModList.get().isLoaded(de.yumii.electrosynchronics.compat.cc.CesIntegration.ADDON_MOD_ID))
            de.yumii.electrosynchronics.compat.cc.CesIntegration.init();
    }
}
