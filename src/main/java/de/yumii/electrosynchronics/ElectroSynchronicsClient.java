package de.yumii.electrosynchronics;

import de.yumii.electrosynchronics.cee.CeeRectifierRenderer;
import de.yumii.electrosynchronics.cee.RectifierClient;
import de.yumii.electrosynchronics.compat.powergrid.PowerGridClientCompat;
import de.yumii.electrosynchronics.alternator.SmartThreePhaseAlternatorBrushesRenderer;
import de.yumii.electrosynchronics.meter.DataMeterRenderer;
import com.george_vi.electroenergetics.CEEPartialModels;
import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = ElectroSynchronics.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ElectroSynchronicsClient {
    private ElectroSynchronicsClient() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        CeeRectifierRenderer.init();
        event.registerBlockEntityRenderer(ElectroSynchronics.RECTIFIER_BE.get(), CeeRectifierRenderer::new);
        if (ElectroSynchronics.COUPLING_RECTIFIER_ITEM != null) PowerGridClientCompat.registerRenderers(event);
        event.registerBlockEntityRenderer(ElectroSynchronics.SMART_ALTERNATOR_BE.get(), SmartThreePhaseAlternatorBrushesRenderer::new);
        DataMeterRenderer.init();
        event.registerBlockEntityRenderer(ElectroSynchronics.SYNCHROSCOPE_BE.get(), DataMeterRenderer::new);
        event.registerBlockEntityRenderer(ElectroSynchronics.FREQUENCY_METER_BE.get(), DataMeterRenderer::new);
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        RectifierClient.register();
        // Flywheel visual for the rotating shaft (same as CEE: OrientedRotatingVisual of the brushes shaft partial)
        event.enqueueWork(() -> SimpleBlockEntityVisualizer.builder(ElectroSynchronics.SMART_ALTERNATOR_BE.get())
                .factory(OrientedRotatingVisual.of(CEEPartialModels.ALTERNATOR_BRUSHES_SHAFT))
                .skipVanillaRender(be -> true)
                .apply());
    }
}
