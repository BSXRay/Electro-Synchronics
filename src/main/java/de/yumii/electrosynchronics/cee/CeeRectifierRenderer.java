package de.yumii.electrosynchronics.cee;


import de.yumii.electrosynchronics.Lang;
import de.yumii.electrosynchronics.VisorText;
import de.yumii.electrosynchronics.CeeRectifierBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * The CEE Rectifier's knob and visor &mdash; a duplicate of {@link CeeStyleInverterRenderer}'s
 * layout (same model, same visor window) with the DC output shown instead of the AC output: the
 * phase bars and the load bar now read the AC input and the DC output respectively, and the
 * text rows are state, DC volts / ripple and load.
 */
public class CeeRectifierRenderer<T extends SmartBlockEntity & RectifierState.Host> extends SafeBlockEntityRenderer<T> {

    public static final PartialModel KNOB = PartialModel.of(ResourceLocation.fromNamespaceAndPath("electrosynchronics", "block/cee_rectifier/knob"));
    public static final PartialModel BUTTON = PartialModel.of(ResourceLocation.fromNamespaceAndPath("electrosynchronics", "block/cee_rectifier/button"));

    public static void init() {
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("block/white_concrete");
    private static final float KNOB_X = 10f / 16f, KNOB_Y = 6f / 16f, KNOB_Z = 9.5f / 16f;
    private static final float BUTTON_TRAVEL = 0.4f / 16f;
    private static final float BACKING = 9.49f, MARKS = 9.47f, TEXT = 9.45f;
    private static final int LIT = 0xFFE2F0DC;
    private static final int[] PHASE = {VisorText.LCD_INK, 0xFF7A1C1C, 0xFF1D5B2A};
    private static final int BAR_DIM = 0x40203020, GREEN = 0xFF3FCF55, AMBER = 0xFFE8A030, RED = 0xFFD8402F;

    private float u, v;

    public CeeRectifierRenderer(BlockEntityRendererProvider.Context context) {
        super();
    }

    @Override
    protected void renderSafe(T host, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = host.getBlockState();
        RectifierState be = host.rectifier();
        ms.pushPose();
        ms.translate(0.5, 0, 0.5);
        ms.mulPose(Axis.YP.rotationDegrees(-CeeRectifierBlock.angleFor(state)));
        ms.translate(-0.5, 0, -0.5);

        CachedBuffers.partial(KNOB, state)
                .translate(KNOB_X, KNOB_Y, KNOB_Z)
                .rotateZ((float) Math.toRadians(-be.outputKnobDegrees(partialTicks)))
                .translate(-KNOB_X, -KNOB_Y, -KNOB_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));
        CachedBuffers.partial(BUTTON, state)
                .translate(0, 0, BUTTON_TRAVEL * be.buttonTravel(partialTicks))
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.cutout()));

        if (be.isPowered()) {
            drawVisor(be, ms, buffer);
        }
        ms.popPose();
    }

    private void drawVisor(RectifierState be, PoseStack ms, MultiBufferSource buffer) {
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        u = white.getU(0.5f);
        v = white.getV(0.5f);
        VertexConsumer consumer = buffer.getBuffer(RenderType.translucent());
        Matrix4f m = ms.last().pose();

        rect(consumer, m, 4, 8, 12, 12, BACKING, LIT);

        double load = Math.min(1.0, be.dcWatts() / be.maxPower());
        int lit = (int) Math.ceil(load * 10 - 1e-6);
        for (int i = 0; i < 10; i++) {
            float x = 5.1f + i * 0.6f;
            int colour = i < lit ? (i < 7 ? GREEN : i < 9 ? AMBER : RED) : BAR_DIM;
            rect(consumer, m, x, 11.2f, x + 0.45f, 11.8f, MARKS, colour);
        }

        double max = Math.max(1, Math.max(be.phaseVolts(0), Math.max(be.phaseVolts(1), be.phaseVolts(2))));
        for (int i = 0; i < 3; i++) {
            float x = 4.2f + i * 0.6f;
            float h = be.isRunning() ? (float) (1.8 * be.phaseVolts(i) / max) : 0f;
            rect(consumer, m, x, 9.1f, x + 0.45f, 10.9f, MARKS, BAR_DIM);
            if (h > 0.05f) {
                rect(consumer, m, x, 9.1f, x + 0.45f, 9.1f + h, MARKS - 0.01f, PHASE[i]);
            }
        }

        RectifierDevice.State state = be.state();
        rect(consumer, m, 11.15f, 10.15f, 11.85f, 10.85f, MARKS, be.isRunning() ? GREEN : BAR_DIM);
        int warn = state == RectifierDevice.State.TRIPPED ? RED : state == RectifierDevice.State.LIMIT ? AMBER : BAR_DIM;
        rect(consumer, m, 11.15f, 9.15f, 11.85f, 9.85f, MARKS, warn);

        String[] rows = {
                Lang.component("rectifier.visor." + state.key()).getString(),
                be.setpoint() + " V",
                watts(be.dcWatts()),
        };
        for (int i = 0; i < rows.length; i++) {
            float centreY = (11f - i - 0.5f) / 16f;
            VisorText.drawShadowed(ms, buffer, rows[i], 8.5f / 16f, centreY, TEXT / 16f, 4.8f, 0.9f, 0f,
                    VisorText.LCD_INK, VisorText.LCD_SHADOW, LightTexture.FULL_BRIGHT);
        }
    }

    static String watts(double w) {
        return w < 1000 ? Math.round(w) + "W" : String.format("%.1fkW", w / 1000.0);
    }

    private void rect(VertexConsumer consumer, Matrix4f m, float x1, float y1, float x2, float y2, float z, int argb) {
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 0xFF) / 255f, g = (argb >> 8 & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float zz = z / 16f, ax = x1 / 16f, bx = x2 / 16f, ay = y1 / 16f, by = y2 / 16f;
        float[][] corners = {{bx, ay}, {ax, ay}, {ax, by}, {bx, by}};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[pass == 0 ? i : 3 - i];
                consumer.addVertex(m, c[0], c[1], zz).setColor(r, g, b, a).setUv(u, v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, -1);
            }
        }
    }
}
