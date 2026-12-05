package de.yumii.electrosynchronics.meter;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Dial like CEE's meters: synchroscope needle = angle, frequency meter needle = -6.75 deg per Hz + 135. */
public class DataMeterRenderer extends SmartBlockEntityRenderer<DataMeterBlockEntity> {
    public static final PartialModel SYNCHROSCOPE_DIAL =
            PartialModel.of(ResourceLocation.fromNamespaceAndPath("electrosynchronics", "block/synchroscope/dial"));
    public static final PartialModel FREQUENCY_METER_DIAL =
            PartialModel.of(ResourceLocation.fromNamespaceAndPath("electrosynchronics", "block/frequency_meter/dial"));

    /** Loads the partial models early enough (called when renderers are registered). */
    public static void init() {
    }

    public DataMeterRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(DataMeterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        super.renderSafe(be, partialTicks, ms, buffer, light, overlay);
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof DataMeterBlock block))
            return;
        float v = be.smoothValue.getValue(partialTicks);
        boolean scope = block.kind() == DataMeterBlock.Kind.SYNCHROSCOPE;
        CachedBuffers.partial(scope ? SYNCHROSCOPE_DIAL : FREQUENCY_METER_DIAL, state)
                .light(light)
                .rotateYCenteredDegrees(-state.getValue(DataMeterBlock.FACING).toYRot())
                .translate(0.5f, 0.5f, 7.5f / 16f)
                .rotateZDegrees(scope ? v : v * -6.75f + 135)
                .renderInto(ms, buffer.getBuffer(RenderType.solid()));
    }
}
