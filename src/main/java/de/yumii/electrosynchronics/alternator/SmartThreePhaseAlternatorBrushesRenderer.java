package de.yumii.electrosynchronics.alternator;

import com.george_vi.electroenergetics.CEEPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/** Renders the rotating shaft (CEE's alternator brushes shaft partial), same as CEE's AlternatorBrushesRenderer. */
public class SmartThreePhaseAlternatorBrushesRenderer extends KineticBlockEntityRenderer<SmartThreePhaseAlternatorBrushesBlockEntity> {
    public SmartThreePhaseAlternatorBrushesRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected SuperByteBuffer getRotatedModel(SmartThreePhaseAlternatorBrushesBlockEntity be, BlockState state) {
        return CachedBuffers.partialFacing(CEEPartialModels.ALTERNATOR_BRUSHES_SHAFT, state);
    }
}
