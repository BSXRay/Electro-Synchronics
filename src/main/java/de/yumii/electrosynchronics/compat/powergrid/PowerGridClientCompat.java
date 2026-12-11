package de.yumii.electrosynchronics.compat.powergrid;

import de.yumii.electrosynchronics.cee.CeeRectifierRenderer;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client side of {@link PowerGridCompat}; only called when Power Grid is installed. */
public final class PowerGridClientCompat {
    private PowerGridClientCompat() {}

    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(PowerGridCompat.COUPLING_RECTIFIER_BE.get(), CeeRectifierRenderer::new);
    }
}
