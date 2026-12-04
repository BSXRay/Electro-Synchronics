package de.yumii.electrosynchronics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;

/**
 * Text on a visor or plate that faces north (-Z) in a block renderer's frame, auto-fitted to
 * a box measured in model pixels: how every CIO phone draws its plates, and the Radio
 * Telephone Interconnect its visor (in a frame turned so the visor faces north).
 *
 * <p>Fitting technique lifted directly from Create's own ValueBox.TextValueBox#renderContents
 * (confirmed by reading its real source): the only place in Create's codebase that scales a
 * Font#drawInBatch call to fit a fixed pixel budget rather than a fixed font size.</p>
 */
public final class VisorText {

    /** LCD ink on the lit blue visors and screen LCDs (RTI, inverter): a dark blue. */
    public static final int LCD_INK = 0xFF0C2A63;
    /** The LCD ink one step dimmer, for row names. */
    public static final int LCD_INK_DIM = 0xFF29467A;
    /** The LCD ink's shadow: a very light yellow, one font pixel right and down. */
    public static final int LCD_SHADOW = 0xFFFFF8D2;
    /** How far in front of its shadow the ink is drawn, in font units (the shadow sits under it). */
    private static final float INK_LIFT = 0.6f;

    private VisorText() {
    }

    /**
     * As {@link #draw}, with a {@code shadow}-coloured copy one font pixel right and down
     * underneath: the LCD readouts' look (vanilla's own drop shadow is always a darkened copy
     * of the text colour, so it is drawn by hand).
     */
    public static void drawShadowed(PoseStack matrices, MultiBufferSource buffer, String text, float localX, float localY, float plateZ,
                                    float maxWidthPx, float maxHeightPx, float nudgePx, int color, int shadow, int light) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int stringWidth = Math.max(1, font.width(text));
        matrices.pushPose();
        fit(matrices, font, stringWidth, localX, localY, plateZ, maxWidthPx, maxHeightPx, nudgePx);
        font.drawInBatch(text, 1, 1, shadow, false, matrices.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, light);
        // The frame's z points into the visor; the ink sits a hair nearer the viewer.
        matrices.translate(0, 0, -INK_LIFT);
        font.drawInBatch(text, 0, 0, color, false, matrices.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, light);
        matrices.popPose();
    }

    /** A screen's LCD text: {@code color} over a {@code shadow}-coloured copy one GUI pixel right and down. */
    public static void drawGui(GuiGraphics graphics, Font font, Component text, int x, int y, int color, int shadow) {
        graphics.drawString(font, text, x + 1, y + 1, shadow, false);
        graphics.drawString(font, text, x, y, color, false);
    }

    /** As {@link #drawGui(GuiGraphics, Font, Component, int, int, int, int)}, for a plain string. */
    public static void drawGui(GuiGraphics graphics, Font font, String text, int x, int y, int color, int shadow) {
        graphics.drawString(font, text, x + 1, y + 1, shadow, false);
        graphics.drawString(font, text, x, y, color, false);
    }

    /**
     * Draws {@code text} centred on ({@code localX}, {@code localY}) at depth {@code plateZ}
     * (block units), as large as fits {@code maxWidthPx} x {@code maxHeightPx} model pixels.
     * {@code nudgePx} moves it that many model pixels right and down (the font's line box sits
     * high on its glyphs).
     */
    public static void draw(PoseStack matrices, MultiBufferSource buffer, String text, float localX, float localY, float plateZ,
                            float maxWidthPx, float maxHeightPx, float nudgePx, int color, int light) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int stringWidth = Math.max(1, font.width(text));
        matrices.pushPose();
        fit(matrices, font, stringWidth, localX, localY, plateZ, maxWidthPx, maxHeightPx, nudgePx);
        font.drawInBatch(text, 0, 0, color, false, matrices.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, light);
        matrices.popPose();
    }

    /** As {@link #draw}, full bright with an outline: how vanilla draws glow-ink sign text. */
    public static void drawGlow(PoseStack matrices, MultiBufferSource buffer, String text, float localX, float localY, float plateZ,
                                float maxWidthPx, float maxHeightPx, float nudgePx, int color, int outline) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int stringWidth = Math.max(1, font.width(text));
        matrices.pushPose();
        fit(matrices, font, stringWidth, localX, localY, plateZ, maxWidthPx, maxHeightPx, nudgePx);
        font.drawInBatch8xOutline(Component.literal(text).getVisualOrderText(), 0, 0, color, outline,
                matrices.last().pose(), buffer, LightTexture.FULL_BRIGHT);
        matrices.popPose();
    }

    private static void fit(PoseStack matrices, Font font, int stringWidth, float localX, float localY, float plateZ,
                            float maxWidthPx, float maxHeightPx, float nudgePx) {
        // The readable face points north, so "right" (from a viewer looking south at it) is
        // model -X; "down" is -Y.
        matrices.translate(localX - nudgePx / 16f, localY - nudgePx / 16f, plateZ);
        // Flip to face north (toward the room) and avoid mirrored text â€” same negative-scale
        // trick Create's own ValueBox render() uses for exactly this reason.
        float widthScale = (maxWidthPx / 16f) / stringWidth;
        float heightScale = (maxHeightPx / 16f) / font.lineHeight;
        float scale = Math.min(widthScale, heightScale);
        matrices.scale(-scale, -scale, scale);
        matrices.translate(-stringWidth / 2f, -font.lineHeight / 2f, 0);
    }
}
