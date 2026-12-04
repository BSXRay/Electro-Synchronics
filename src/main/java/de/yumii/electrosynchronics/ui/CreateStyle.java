package de.yumii.electrosynchronics.ui;


import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * CIO's "Create style" screens, in one place: Create's train-schedule frame, a coloured header in
 * the manner of Electro Energetics' Energy Meter, schedule cards, dark meter panels, odometer
 * drums, lamps and the schedule's own footer. Every Create-style screen (CEE Inverter, Power Kit
 * panel, Traffic / Train signals) draws through here, so titles, colours and sizes stay the same.
 * The conventions and the art coordinates behind them are written up in the
 * {@code cio-create-style-ui} skill; change both together. Client only.
 *
 * <p><b>Text.</b> One font size (vanilla, scale 1) for titles, labels, values and buttons. Text
 * only ever shrinks to fit its box ({@link #fitLeft} and friends), never grows. Colour follows the
 * surface it sits on: the header {@link #TITLE} with shadow; light grey Create surfaces (cards,
 * footer, raised buttons) {@link #TEXT_DARK}, no shadow; dark meter panels {@link #CAPTION} for
 * captions, {@link #BRIGHT} for the active choice, {@link #DIM} for the rest.</p>
 */
public final class CreateStyle {
    public static final ResourceLocation SCHEDULE = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/schedule.png");
    /** Electro Energetics' Energy Meter sheet: the odometer digit strip and its icon buttons. Only with CEE installed. */
    public static final ResourceLocation CEE_METER = ResourceLocation.fromNamespaceAndPath("electroenergetics", "textures/gui/energy_meter.png");

    /** The schedule art: 256 x 226, header bar y 0-14, body x 15-236 / y 15-189, footer y 190-219. */
    public static final int BG_W = 256, BG_H = 226;
    public static final int HEAD_X0 = 15, HEAD_X1 = 236, HEAD_Y0 = 1, HEAD_Y1 = 14;
    /** Where a taller frame repeats the body: rows above stay put, a band of the body is copied, the rest moves down. */
    private static final int SPLIT_Y = 120;
    /** Footer pieces (unextended frame): the sunken slot on the left, the Done tick on the right. */
    public static final int SLOT_X = 22, SLOT_Y = 197, STATUS_X0 = 44, STATUS_X1 = 204, DONE_X = 209, DONE_Y = 196, DONE_W = 22, DONE_H = 18;

    /** The header title: CEE's own near-white, with the font's shadow. */
    public static final int TITLE = 0xFFFFFFEE;
    /** Text on Create's light grey (cards, footer, raised buttons): Create's own dark grey, no shadow. */
    public static final int TEXT_DARK = 0xFF505050;
    /** Text on dark meter panels: captions, the active choice, the others. */
    public static final int CAPTION = 0xFFB8B8C0, BRIGHT = 0xFFF0F0E6, DIM = 0xFF7A7A82;
    public static final int METER_DARK = 0xFF19181A, METER_MID = 0xFF2B2A30, STRIP = 0xFF35343A;
    /** Lamps: lit and dark pairs. */
    public static final int LAMP_GREEN = 0xFF7DFF8A, LAMP_AMBER = 0xFFFFB238, LAMP_RED = 0xFFFF4A3A, LAMP_BLUE = 0xFF5CC8FF, LAMP_OFF = 0xFF3A3A3E;

    /** Header colours (light rim, body, dark rim). SLATE is the Energy Meter's; the others say a mode or a state. */
    public enum Header {
        SLATE(0xFFA8C4DF, 0xFF68849F, 0xFF44485A),
        GREEN(0xFF9FDCB8, 0xFF4F8C6E, 0xFF2F5644),
        AMBER(0xFFF2D59A, 0xFFB08A3E, 0xFF6A5224),
        RED(0xFFE8A39A, 0xFF9E4A40, 0xFF5E2822),
        GRAY(0xFFC6C6C6, 0xFF8A8A8A, 0xFF555555);

        final int light, mid, dark;

        Header(int light, int mid, int dark) {
            this.light = light;
            this.mid = mid;
            this.dark = dark;
        }
    }

    private CreateStyle() {
    }

    // --- frame, header, footer --------------------------------------------------------

    /** The frame's height when {@code extra} px of body are added (even, so the checker stays in step). */
    public static int frameHeight(int extra) {
        return BG_H + extra;
    }

    /** Create's schedule frame at (l, t), {@code extra} px taller: header and footer as drawn, the body band repeated. */
    public static void frame(GuiGraphics g, int l, int t, int extra) {
        frame(g, l, t, 0, extra);
    }

    /** Where a wider frame repeats the body sideways: columns left of it stay put, a band is copied, the rest moves right. */
    private static final int SPLIT_X = 128, BAND_X = 64;

    /**
     * Create's schedule frame {@code extraW} px wider and {@code extraH} px taller (both even, so the
     * 2 px checker stays in step). Sideways, the columns {@code 64..128} (plain header, body and
     * footer, nothing baked in) are repeated at x 128; the footer's slot stays left and the Done
     * tick moves right with the frame's edge. Use {@link #header(GuiGraphics, Font, int, int, int,
     * Header, Component, String)} and {@link #footer(GuiGraphics, Font, int, int, int, int, int,
     * Component, int, double, double)} with the same {@code extraW}.
     */
    public static void frame(GuiGraphics g, int l, int t, int extraW, int extraH) {
        if (extraW <= 0) {
            frameColumns(g, l, t, 0, BG_W, extraH);
            return;
        }
        frameColumns(g, l, t, 0, SPLIT_X, extraH);
        for (int done = 0; done < extraW; ) {
            int band = Math.min(extraW - done, SPLIT_X - BAND_X);
            frameColumns(g, l + SPLIT_X + done, t, SPLIT_X - band, band, extraH);
            done += band;
        }
        frameColumns(g, l + SPLIT_X + extraW, t, SPLIT_X, BG_W - SPLIT_X, extraH);
    }

    /** Source columns {@code u .. u + w} of the frame at x, {@code extra} px taller. */
    private static void frameColumns(GuiGraphics g, int x, int t, int u, int w, int extra) {
        if (extra <= 0) {
            g.blit(SCHEDULE, x, t, u, 0, w, BG_H, 256, 256);
            return;
        }
        g.blit(SCHEDULE, x, t, u, 0, w, SPLIT_Y, 256, 256);
        for (int done = 0; done < extra; ) {
            int band = Math.min(extra - done, SPLIT_Y - 30);
            g.blit(SCHEDULE, x, t + SPLIT_Y + done, u, SPLIT_Y - band, w, band, 256, 256);
            done += band;
        }
        g.blit(SCHEDULE, x, t + SPLIT_Y + extra, u, SPLIT_Y, w, BG_H - SPLIT_Y, 256, 256);
    }

    /**
     * The header: painted over the schedule's top bar in {@code colour}, the title left (5 px in,
     * {@link #TITLE} with shadow, the same on every screen) and an optional status tag right.
     */
    public static void header(GuiGraphics g, Font font, int l, int t, Header colour, Component title, @Nullable String tag) {
        header(g, font, l, t, 0, colour, title, tag);
    }

    /** {@link #header(GuiGraphics, Font, int, int, Header, Component, String)} on a frame {@code extraW} px wider. */
    public static void header(GuiGraphics g, Font font, int l, int t, int extraW, Header colour, Component title, @Nullable String tag) {
        int x1 = HEAD_X1 + extraW;
        g.fill(l + HEAD_X0, t + HEAD_Y0, l + x1, t + HEAD_Y1, colour.mid);
        g.fill(l + HEAD_X0, t + HEAD_Y0, l + x1, t + HEAD_Y0 + 1, colour.light);
        g.fill(l + HEAD_X0, t + HEAD_Y1 - 1, l + x1, t + HEAD_Y1, colour.dark);
        int titleRoom = x1 - HEAD_X0 - 10 - (tag == null || tag.isEmpty() ? 0 : Math.min(110, font.width(tag)) + 8);
        fitLeft(g, font, title.getString(), l + HEAD_X0 + 5, t + HEAD_Y0 + 3, titleRoom, TITLE, true);
        if (tag != null && !tag.isEmpty()) {
            fitRight(g, font, tag, l + x1 - 5, t + HEAD_Y0 + 3, 110, TITLE, true);
        }
    }

    /**
     * The schedule's footer on a frame {@code extra} px taller: a lamp in the slot, the status line
     * (one line, or two smaller, centred in the bar; {@link #TEXT_DARK}) and a hover on the Done tick.
     */
    public static void footer(GuiGraphics g, Font font, int l, int t, int extra, int lampColor, Component line, double mx, double my) {
        footer(g, font, l, t, 0, extra, lampColor, line, STATUS_X1, mx, my);
    }

    /**
     * The footer on a frame {@code extraW} px wider and {@code extraH} taller; the status line runs
     * from {@link #STATUS_X0} to {@code statusX1} (frame px, already including {@code extraW}), so a
     * screen can put keys between it and the Done tick.
     */
    public static void footer(GuiGraphics g, Font font, int l, int t, int extraW, int extraH, int lampColor, Component line,
                              int statusX1, double mx, double my) {
        int extra = extraH;
        int sy = t + SLOT_Y + extra;
        g.fill(l + SLOT_X + 3, sy + 3, l + SLOT_X + 13, sy + 13, 0xFF1E1E20);
        g.fill(l + SLOT_X + 4, sy + 4, l + SLOT_X + 12, sy + 12, lampColor);
        g.fill(l + SLOT_X + 5, sy + 5, l + SLOT_X + 7, sy + 7, 0xC0FFFFFF);
        int room = statusX1 - STATUS_X0;
        for (float scale : new float[]{1f, 0.85f, 0.7f, 0.55f}) {
            List<FormattedCharSequence> lines = font.split(line, (int) (room / scale));
            if (lines.size() * 9 * scale <= 17 || scale == 0.55f) {
                float y = sy + 8 - Math.min(2, lines.size()) * 9 * scale / 2f;
                g.pose().pushPose();
                g.pose().translate(l + STATUS_X0, y, 0);
                g.pose().scale(scale, scale, 1f);
                for (int i = 0; i < Math.min(2, lines.size()); i++) {
                    g.drawString(font, lines.get(i), 0, i * 9, TEXT_DARK, false);
                }
                g.pose().popPose();
                break;
            }
        }
        if (overDone(mx, my, l, t, extraW, extra)) {
            g.fill(l + DONE_X + extraW + 1, t + DONE_Y + extra + 1, l + DONE_X + extraW + DONE_W, t + DONE_Y + extra + DONE_H - 1, 0x30FFFFFF);
        }
    }

    public static boolean overDone(double mx, double my, int l, int t, int extra) {
        return overDone(mx, my, l, t, 0, extra);
    }

    public static boolean overDone(double mx, double my, int l, int t, int extraW, int extraH) {
        return in(mx, my, l + DONE_X + extraW, t + DONE_Y + extraH, DONE_W, DONE_H);
    }

    public static boolean overSlot(double mx, double my, int l, int t, int extra) {
        return in(mx, my, l + SLOT_X, t + SLOT_Y + extra, STATUS_X1 - SLOT_X, 16);
    }

    // --- surfaces --------------------------------------------------------------------

    /** A recessed meter panel, the Energy Meter's dark with a light lower edge. */
    public static void sunken(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, METER_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, METER_MID);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0xFF5A5960);
    }

    /** A schedule card, from the schedule sheet's own one-pixel swatches (light rim, dark border, light body). */
    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        swatch(g, x, y + 1, w, h - 2, 7);
        swatch(g, x + 1, y, w - 2, h, 7);
        swatch(g, x + 1, y + 1, w - 2, h - 2, 5);
        swatch(g, x + 2, y + 2, w - 4, h - 4, 7);
    }

    /**
     * A train schedule <em>entry</em> card, as Create draws one: light rim, dark border, the medium grey
     * body the conditions sit on, and a light band {@code header} px tall across its top (folder tabs
     * standing on it join that band). Text on it: white, no shadow.
     */
    public static void entryCard(GuiGraphics g, int x, int y, int w, int h, int header) {
        swatch(g, x, y + 1, w, h - 2, 7);
        swatch(g, x + 1, y, w - 2, h, 7);
        swatch(g, x + 1, y + 1, w - 2, h - 2, 5);
        swatch(g, x + 2, y + 2, w - 4, h - 4, 6);
        swatch(g, x + 2, y + 2, w - 4, header, 7);
    }

    /** Create's schedule condition box: {@code schedule.png} left cap u 116 (6 px, pointed), body u 123 (stretched), right cap u 144 (2 px), v 239, 16 tall. */
    private static final int PILL_LEFT = 6, PILL_RIGHT = 2;

    /**
     * A button drawn as a train schedule condition box (the grey box with the pointed left end). On
     * (chosen, latched): the box as Create draws it, white label. Off: the same box dimmed, label
     * {@link #CAPTION}; hover lifts it. {@code textX0} px in from the left is room kept for a lamp
     * (0: the label is centred right of the point).
     */
    public static void pill(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean on, boolean hover, int textX0) {
        float c = on ? 1F : hover ? 0.74F : 0.56F;
        g.setColor(c, c, c, 1F);
        g.blit(SCHEDULE, x, y, PILL_LEFT, h, 116, 239, PILL_LEFT, 16, 256, 256);
        g.blit(SCHEDULE, x + PILL_LEFT, y, w - PILL_LEFT - PILL_RIGHT, h, 123, 239, 1, 16, 256, 256);
        g.blit(SCHEDULE, x + w - PILL_RIGHT, y, PILL_RIGHT, h, 144, 239, PILL_RIGHT, 16, 256, 256);
        g.setColor(1F, 1F, 1F, 1F);
        if (on && hover) {
            g.fill(x + PILL_LEFT, y + 2, x + w - PILL_RIGHT, y + 3, 0x40FFFFFF);
        }
        int x0 = Math.max(textX0, PILL_LEFT - 1);
        double room = w - x0 - PILL_RIGHT;
        fitCentered(g, font, label, x + x0 + room / 2.0, y + (h - 8) / 2.0 + 1, (int) room - 4, on ? 0xFFFFFFFF : CAPTION, false);
    }

    /** A flat schedule-grey plate for a tile (a font sample): on = the condition box's grey with its inner rules, off = dark. */
    public static void plate(GuiGraphics g, int x, int y, int w, int h, boolean on, boolean hover) {
        g.fill(x, y, x + w, y + h, 0xFF29292B);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, on ? 0xFF8B8B8B : hover ? 0xFF5E5E61 : 0xFF444447);
        int rule = on ? 0xFF6F6F6F : 0xFF38383A;
        g.fill(x + 2, y + 2, x + w - 2, y + 3, rule);
        g.fill(x + 2, y + h - 3, x + w - 2, y + h - 2, rule);
    }

    private static void swatch(GuiGraphics g, int x, int y, int w, int h, int u) {
        if (w > 0 && h > 0) {
            g.blit(SCHEDULE, x, y, w, h, u, 233, 1, 1, 256, 256);
        }
    }

    /** A round lamp-in-a-bezel, {@code size} px; lit lamps get a highlight. */
    public static void lamp(GuiGraphics g, int x, int y, int size, int color, boolean lit) {
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF1E1E20);
        g.fill(x, y, x + size, y + size, lit ? color : darken(color));
        if (lit) {
            g.fill(x + 1, y + 1, x + Math.max(2, size / 3), y + Math.max(2, size / 3), 0xFFFFFFFF);
        }
    }

    private static int darken(int color) {
        int r = (color >> 16 & 255) / 4, gg = (color >> 8 & 255) / 4, b = (color & 255) / 4;
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }

    /**
     * One cell of a segmented selector (on a dark panel): the selected cell raised in light grey with
     * {@link #TEXT_DARK}, the others dark with {@link #CAPTION}; hover outlines it.
     */
    public static void segment(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean selected, boolean hover) {
        g.fill(x, y, x + w, y + h, METER_DARK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, selected ? 0xFFDCDAD6 : 0xFF46454C);
        if (selected) {
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xFF9A9894);
        } else if (hover) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF8A8990);
        }
        // At least 2 px either side of the label, up to 4 on a wide cell, so text never touches the cell's edge.
        fitCentered(g, font, label, x + w / 2.0, y + (h - 8) / 2.0 + 1, w - Math.max(4, Math.min(8, w / 5)), selected ? TEXT_DARK : CAPTION, false);
    }

    /** The Energy Meter's glow line, lit as far as {@code fraction}: white, amber past 70 %, red past 95 %. */
    public static void glowLine(GuiGraphics g, int x0, int x1, int y, double fraction) {
        g.fill(x0, y, x1, y + 2, 0xFF3A3940);
        double f = Math.max(0, Math.min(1, fraction));
        int lit = x0 + (int) Math.round((x1 - x0) * f);
        int glow = f > 0.95 ? LAMP_RED : f > 0.7 ? 0xFFFFC85A : 0xFFFFFFFF;
        g.fill(x0, y, lit, y + 2, glow);
        g.fill(x0, y - 1, lit, y, (glow & 0x00FFFFFF) | 0x40000000);
        g.fill(x0, y + 2, lit, y + 3, (glow & 0x00FFFFFF) | 0x40000000);
    }

    /**
     * A two-way toggle on a card (the Inverter's ABC / ACB): a dark slot, the chosen half raised
     * and lit with {@link #TEXT_DARK}, the other half's word greyed; hover brightens the slot.
     */
    public static void toggle(GuiGraphics g, Font font, int x, int y, int w, int h, String left, String right,
                              boolean rightChosen, boolean hover) {
        g.fill(x, y, x + w, y + h, hover ? 0xFF4A4A4E : 0xFF3A3A3E);
        int half = w / 2;
        int ax = rightChosen ? x + half : x;
        g.fill(ax + 1, y + 1, ax + half - 1, y + h - 1, 0xFFDCDAD6);
        g.fill(ax + 1, y + h - 2, ax + half - 1, y + h - 1, 0xFF9A9894);
        double ty = y + (h - 8) / 2.0;
        fitCentered(g, font, left, x + half / 2.0, ty, half - 3, rightChosen ? 0xFF8A8A8E : TEXT_DARK, false);
        fitCentered(g, font, right, x + half * 1.5, ty, half - 3, rightChosen ? TEXT_DARK : 0xFF8A8A8E, false);
    }

    // --- tabs and keys ------------------------------------------------------------------

    /** Gap between two tabs. */
    public static final int TAB_GAP = 2;

    /**
     * A row of folder tabs standing on the card below them (draw the card first, its top at
     * {@code y + h}): the chosen tab in the card's own light grey, joined to it, with
     * {@link #TEXT_DARK}; the others a step darker and set back, their words greyed, a light top
     * edge under the mouse. Tabs are {@code tabW} wide from {@code x}, {@link #TAB_GAP} apart.
     */
    public static void tabs(GuiGraphics g, Font font, int x, int y, int tabW, int h, String[] labels, int selected,
                            double mx, double my) {
        tabs(g, font, x, y, tabW, h, labels, selected, mx, my, TEXT_DARK, false);
    }

    /** {@link #tabs} with the chosen tab's label ink and shadow given (the manual: white on the card grey). */
    public static void tabs(GuiGraphics g, Font font, int x, int y, int tabW, int h, String[] labels, int selected,
                            double mx, double my, int chosenInk, boolean chosenShadow) {
        for (int i = 0; i < labels.length; i++) {
            int tx = x + i * (tabW + TAB_GAP);
            boolean chosen = i == selected;
            if (chosen) {
                swatch(g, tx, y + 1, tabW, h + 1, 7);
                swatch(g, tx + 1, y, tabW - 2, h + 1, 7);
                swatch(g, tx + 1, y + 1, tabW - 2, h + 1, 5);
                // The body runs 2 px down over the card's rim: tab and card are one piece.
                swatch(g, tx + 2, y + 2, tabW - 4, h + 2, 7);
            } else {
                swatch(g, tx + 1, y + 2, tabW - 2, h - 2, 5);
                swatch(g, tx + 2, y + 3, tabW - 4, h - 3, 6);
                if (in(mx, my, tx, y, tabW, h)) {
                    swatch(g, tx + 2, y + 3, tabW - 4, 1, 7);
                }
            }
            fitCentered(g, font, labels[i], tx + tabW / 2.0, y + (h - 8) / 2.0 + (chosen ? 1 : 2), tabW - 6,
                    chosen ? chosenInk : 0xFFA8A8AC, chosen && chosenShadow);
        }
    }

    /** The tab under the mouse in a {@link #tabs} row, or -1. */
    public static int tabAt(int x, int y, int tabW, int h, int count, double mx, double my) {
        for (int i = 0; i < count; i++) {
            if (in(mx, my, x + i * (tabW + TAB_GAP), y, tabW, h)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A push key on a card: raised light grey with a dark rim and a shaded lower edge; pressed (or
     * latched) it sits 1 px in, darker, the shade on top. Hover lightens it. The label is
     * {@link #TEXT_DARK}, centred in the room right of {@code textX0} px in (0: the whole key; a
     * lamp let into the key's left takes the rest).
     */
    public static void key(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean pressed, boolean hover,
                           int textX0) {
        g.fill(x, y, x + w, y + h, METER_DARK);
        if (pressed) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hover ? 0xFFD0CECA : 0xFFC4C2BE);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF8A8884);
        } else {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hover ? 0xFFEAE8E4 : 0xFFDCDAD6);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFFF6F4F0);
            g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, 0xFF9A9894);
        }
        double room = w - textX0;
        fitCentered(g, font, label, x + textX0 + room / 2.0, y + (h - 8) / 2.0 + (pressed ? 1 : 0), (int) room - 6, TEXT_DARK, false);
    }

    /** Green phone-display text on {@link #glass}: typed digits, and the hint shown while empty. */
    public static final int GLASS_TEXT = 0xFF43E88D, GLASS_HINT = 0xFF379063;
    private static final int BRASS = 0xFFCEAD32;

    /**
     * A telephone's number window: dark green-black glass lit from behind, in a dark rim with a
     * light lower edge (as {@link #sunken}); typed into, it gets a brass rim.
     */
    public static void glass(GuiGraphics g, int x0, int y0, int x1, int y1, boolean focused) {
        g.fill(x0, y0, x1, y1, METER_DARK);
        g.fillGradient(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xFF0F2619, 0xFF0A1A11);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0xFF1C3A28);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0xFF5A5960);
        if (focused) {
            g.renderOutline(x0 - 1, y0 - 1, x1 - x0 + 2, y1 - y0 + 2, BRASS);
        }
    }

    // --- LCD -------------------------------------------------------------------------

    public static final int BEZEL = 0xFFD2D0CC, BEZEL_SPECK = 0xFFB9B6B1, BEZEL_DARK = 0xFF6C6964;
    /** The LCD glass: lit (top, bottom), the green of a special mode, and unlit. */
    public static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE, LCD_GREEN = 0xFF8DBA9C, LCD_GREEN_LOW = 0xFF7FAE90,
            LCD_UNLIT = 0xFF4A535C;
    /** LCD state inks: live, warning, fault. */
    public static final int LCD_INK_LIVE = 0xFF1D5B2A, LCD_INK_WARN = 0xFF7A5A12, LCD_INK_FAULT = 0xFF7A1C1C;

    /** The RTI LCD's speckled steel bezel, bolts and the dark rim of the glass 5 px in; the glass is left to the caller. */
    public static void bezel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, BEZEL_DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, BEZEL);
        for (int sx = x0 + 2; sx < x1 - 2; sx += 3) {
            g.fill(sx, y0 + 2 + (sx % 2), sx + 1, y0 + 3 + (sx % 2), BEZEL_SPECK);
            g.fill(sx + 1, y1 - 3 - (sx % 2), sx + 2, y1 - 2 - (sx % 2), BEZEL_SPECK);
        }
        for (int[] bolt : new int[][]{{x0 + 2, y0 + 2}, {x1 - 4, y0 + 2}, {x0 + 2, y1 - 4}, {x1 - 4, y1 - 4}}) {
            g.fill(bolt[0], bolt[1], bolt[0] + 2, bolt[1] + 2, BEZEL_DARK);
        }
        g.fill(x0 + 4, y0 + 4, x1 - 4, y1 - 4, BEZEL_DARK);
    }

    /** A bezelled LCD with its glass: lit blue, lit green ({@code green}), or unlit ({@code lit} false). */
    public static void lcd(GuiGraphics g, int x0, int y0, int x1, int y1, boolean lit, boolean green) {
        bezel(g, x0, y0, x1, y1);
        if (!lit) {
            g.fill(x0 + 5, y0 + 5, x1 - 5, y1 - 5, LCD_UNLIT);
        } else {
            g.fillGradient(x0 + 5, y0 + 5, x1 - 5, y1 - 5, green ? LCD_GREEN : LCD_LIT, green ? LCD_GREEN_LOW : LCD_LIT_LOW);
        }
    }

    /**
     * One LCD row: {@code name} on the left in {@code VisorText.LCD_INK_DIM} (may be null), {@code value}
     * right-aligned to {@code x1} in {@code ink}, shrunk to the room the name leaves. LCD text keeps
     * the panel's light yellow shadow.
     */
    public static void lcdRow(GuiGraphics g, Font font, @Nullable String name, String value, int x0, int x1, int y, int ink) {
        int nameW = 0;
        if (name != null && !name.isEmpty()) {
        de.yumii.electrosynchronics.VisorText.drawGui(g, font, name, x0, y, de.yumii.electrosynchronics.VisorText.LCD_INK_DIM,
                    de.yumii.electrosynchronics.VisorText.LCD_SHADOW);
            nameW = font.width(name) + 6;
        }
        lcdText(g, font, value, x1, y, x1 - x0 - nameW, ink, 2);
    }

    /** LCD text aligned on {@code anchor} (0 left, 1 centre, 2 right), shrunk to {@code maxWidth}. */
    public static void lcdText(GuiGraphics g, Font font, String text, double anchor, double y, int maxWidth, int ink, int align) {
        int w = font.width(text);
        float scale = w > maxWidth && maxWidth > 0 ? maxWidth / (float) w : 1f;
        double x = align == 0 ? anchor : align == 1 ? anchor - w * scale / 2.0 : anchor - w * scale;
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1f);
        de.yumii.electrosynchronics.VisorText.drawGui(g, font, text, 0, 0, ink, de.yumii.electrosynchronics.VisorText.LCD_SHADOW);
        g.pose().popPose();
    }

    // --- knobs and round shapes -----------------------------------------------------------

    public static final int KNOB_LIGHT = 0xFFE4E2DE, KNOB_MID = 0xFFC2BFBA, KNOB_DARK = 0xFF5A5854, POINTER = 0xFF2E2E30;

    /** A round knob like the RTI's, {@code r} px: its sweep's tick dots, light face, darker rim and a pointer at {@code fraction}. */
    public static void knob(GuiGraphics g, int cx, int cy, int r, float sweep, float fraction, int pointer) {
        for (int i = 0; i <= 10; i++) {
            double rad = Math.toRadians(-sweep / 2 + sweep * i / 10.0);
            dot(g, cx + Math.sin(rad) * (r + 3), cy - Math.cos(rad) * (r + 3), TEXT_DARK);
        }
        disc(g, cx + 0.5, cy + 0.5, r, KNOB_DARK);
        disc(g, cx + 0.5, cy + 0.5, r - 1, KNOB_MID);
        disc(g, cx - 0.5, cy - 0.5, r - 3, KNOB_LIGHT);
        double rad = Math.toRadians(-sweep / 2 + sweep * Math.max(0f, Math.min(1f, fraction)));
        line(g, cx + Math.sin(rad) * 2, cy - Math.cos(rad) * 2, cx + Math.sin(rad) * (r - 3), cy - Math.cos(rad) * (r - 3), pointer);
    }

    public static void disc(GuiGraphics g, double cx, double cy, double r, int color) {
        for (int y = (int) Math.floor(cy - r); y <= Math.ceil(cy + r); y++) {
            double dy = y + 0.5 - cy;
            if (Math.abs(dy) > r) {
                continue;
            }
            double half = Math.sqrt(r * r - dy * dy);
            g.fill((int) Math.round(cx - half), y, (int) Math.round(cx + half), y + 1, color);
        }
    }

    public static void dot(GuiGraphics g, double x, double y, int color) {
        int ix = (int) Math.round(x), iy = (int) Math.round(y);
        g.fill(ix, iy, ix + 1, iy + 1, color);
    }

    /** A 2 px line. */
    public static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        int steps = (int) Math.max(1, Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(x, y, x + 2, y + 2, color);
        }
    }

    // --- odometer drums ----------------------------------------------------------------

    /** Width of {@link #signedDrums}: a sign cell before the drums. */
    public static int signedDrumsWidth(int drums, int decimals) {
        return SIGN_W + 2 + drumsWidth(drums, decimals);
    }

    private static final int SIGN_W = 7;

    /**
     * {@link #drums} with a sign cell in front (temperatures): a cream cell that shows a minus while
     * {@code value} is below zero, blank otherwise. {@code x} is the sign cell's left edge.
     */
    public static void signedDrums(GuiGraphics g, Font font, int x, int y, double value, int drums, int decimals) {
        g.fill(x - 2, y - 2, x + SIGN_W + 2, y + DRUM_H + 2, METER_DARK);
        g.fill(x, y, x + SIGN_W, y + DRUM_H, 0xFFF8F8EC);
        if (value < 0) {
            g.fill(x + 1, y + DRUM_H / 2 - 1, x + SIGN_W - 1, y + DRUM_H / 2 + 1, 0xFF2F2E2E);
        }
        g.fill(x, y, x + SIGN_W, y + 2, 0x55000000);
        g.fill(x, y + DRUM_H - 2, x + SIGN_W, y + DRUM_H, 0x55000000);
        drums(g, font, x + SIGN_W + 2, y, Math.abs(value), drums, decimals);
    }

    public static final int DRUM_W = 13, DRUM_H = 20, DRUM_PITCH = 15;

    /** Width of a drum group, decimal point included. */
    public static int drumsWidth(int drums, int decimals) {
        return drums * DRUM_PITCH + (decimals > 0 ? 3 : 0);
    }

    /**
     * {@code drums} odometer drums showing {@code value} (in units of the last drum), a decimal point
     * before the last {@code decimals}. Each drum rolls as an odometer's: the lowest with the value, a
     * higher one only while all below it pass 9 to 0. With CEE, the Energy Meter's own digit strip
     * (u 243, 13 wide; digit v is centred at y 230 - 21v); without it, cream drums with printed digits.
     */
    public static void drums(GuiGraphics g, Font font, int x, int y, double value, int drums, int decimals) {
        double v = Math.max(0, Math.min(Math.pow(10, drums) - 1, value));
        g.fill(x - 2, y - 2, x + drumsWidth(drums, decimals), y + DRUM_H + 2, METER_DARK);
        boolean strip = true;
        for (int i = 0; i < drums; i++) {
            int power = drums - 1 - i;
            double unit = Math.pow(10, power);
            double digit = Math.floor(v / unit) % 10;
            double roll = power == 0 ? v - Math.floor(v) : Math.max(0, (v % unit) - (unit - 1));
            double shown = (digit + roll) % 10;
            int dx = x + i * DRUM_PITCH + (decimals > 0 && i >= drums - decimals ? 3 : 0);
            if (strip) {
                int vTop = (int) Math.round(230 - 21 * shown - DRUM_H / 2.0);
                g.blit(CEE_METER, dx, y, 243, vTop, DRUM_W, DRUM_H, 256, 256);
            } else {
                g.fill(dx, y, dx + DRUM_W, y + DRUM_H, 0xFFF8F8EC);
                String d = String.valueOf((int) Math.round(shown) % 10);
                g.drawString(font, d, dx + (DRUM_W - font.width(d)) / 2 + 1, y + 6, 0xFF2F2E2E, false);
            }
            g.fill(dx, y, dx + DRUM_W, y + 2, 0x55000000);
            g.fill(dx, y + DRUM_H - 2, dx + DRUM_W, y + DRUM_H, 0x55000000);
        }
        if (decimals > 0) {
            int px = x + (drums - decimals) * DRUM_PITCH - 1;
            g.fill(px, y + DRUM_H - 4, px + 2, y + DRUM_H - 2, 0xFFF8F8EC);
        }
    }

    // --- seven-segment readout ------------------------------------------------------------

    /** Segments a..g (top, upper right, lower right, bottom, lower left, upper left, middle) lit per digit. */
    private static final int[] SEVEN_SEG = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    /** Segment rectangles {x0, y0, x1, y1} inside a 13 x 20 cell. */
    private static final int[][] SEG_RECT = {
            {4, 2, 9, 4}, {9, 4, 11, 9}, {9, 11, 11, 16}, {4, 16, 9, 18}, {2, 11, 4, 16}, {2, 4, 4, 9}, {4, 9, 9, 11}};
    private static final int SEG_GLASS = 0xFF0A130C, SEG_GHOST = 0xFF14241A, SEG_LIT = 0xFF7CF29A, SEG_HALO = 0x2E52FF7A;

    /**
     * A low-tech green seven-segment readout the same size as {@link #drums} (cells {@link #DRUM_W} x
     * {@link #DRUM_H}, pitch {@link #DRUM_PITCH}, a 3 px decimal gap): dark glass, ghost segments, lit
     * segments with a faint halo, and a flicker - each digit wavers in brightness and now and then dips.
     * Leading zeros are blank (the one before the decimal point stays). {@code value} is in units of
     * the last digit and is rounded, so eased values count rather than roll.
     */
    public static void digits(GuiGraphics g, int x, int y, double value, int count, int decimals) {
        long n = Math.max(0, Math.min((long) Math.pow(10, count) - 1, Math.round(value)));
        g.fill(x - 2, y - 2, x + drumsWidth(count, decimals), y + DRUM_H + 2, METER_DARK);
        long now = net.minecraft.Util.getMillis();
        int firstShown = count - 1 - decimals;
        for (int i = 0; i < count; i++) {
            int power = count - 1 - i;
            int digit = (int) (n / (long) Math.pow(10, power) % 10);
            boolean blank = i < firstShown && n < (long) Math.pow(10, power);
            int dx = x + i * DRUM_PITCH + (decimals > 0 && i >= count - decimals ? 3 : 0);
            g.fill(dx, y, dx + DRUM_W, y + DRUM_H, SEG_GLASS);
            float bright = flicker(now, i * 31 + x * 7 + y);
            int lit = scale(SEG_LIT, bright);
            int mask = blank ? 0 : SEVEN_SEG[digit];
            for (int s = 0; s < 7; s++) {
                int[] r = SEG_RECT[s];
                if ((mask & (1 << s)) != 0) {
                    g.fill(dx + r[0] - 1, y + r[1] - 1, dx + r[2] + 1, y + r[3] + 1, SEG_HALO);
                    g.fill(dx + r[0], y + r[1], dx + r[2], y + r[3], lit);
                } else {
                    g.fill(dx + r[0], y + r[1], dx + r[2], y + r[3], SEG_GHOST);
                }
            }
            for (int sy = y + 1; sy < y + DRUM_H; sy += 2) {
                g.fill(dx, sy, dx + DRUM_W, sy + 1, 0x14000000);
            }
        }
        if (decimals > 0) {
            int px = x + (count - decimals) * DRUM_PITCH - 1;
            g.fill(px, y + DRUM_H - 4, px + 2, y + DRUM_H - 2, scale(SEG_LIT, flicker(now, 977 + x)));
        }
    }

    /**
     * {@link #digits} with a sign cell in front, the same width as {@link #signedDrums}: dark glass that lights a
     * minus segment while {@code value} is below zero. {@code x} is the sign cell's left edge.
     */
    public static void signedDigits(GuiGraphics g, int x, int y, double value, int count, int decimals) {
        g.fill(x - 2, y - 2, x + SIGN_W + 2, y + DRUM_H + 2, METER_DARK);
        g.fill(x, y, x + SIGN_W, y + DRUM_H, SEG_GLASS);
        int mid = y + DRUM_H / 2;
        if (Math.round(value) < 0) {
            int lit = scale(SEG_LIT, flicker(net.minecraft.Util.getMillis(), 541 + x));
            g.fill(x, mid - 2, x + SIGN_W, mid + 2, SEG_HALO);
            g.fill(x + 1, mid - 1, x + SIGN_W - 1, mid + 1, lit);
        } else {
            g.fill(x + 1, mid - 1, x + SIGN_W - 1, mid + 1, SEG_GHOST);
        }
        digits(g, x + SIGN_W + 2, y, Math.abs(value), count, decimals);
    }

    /** Brightness 0..1 for one digit: a steady waver, a fast shimmer, and a rare short dip. */
    private static float flicker(long millis, int seed) {
        long frame = millis / 45;
        float shimmer = (hash(frame, seed) & 0xFF) / 255f;
        float waver = (float) Math.sin(millis / 380.0 + seed) * 0.5f + 0.5f;
        float b = 0.80f + 0.10f * waver + 0.10f * shimmer;
        if ((hash(millis / 90, seed * 13) & 0x3F) == 0) {
            b *= 0.45f;
        }
        return b;
    }

    private static int hash(long a, int b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return (int) (h ^ (h >>> 32));
    }

    /** {@code argb}'s colour scaled by {@code f} towards the glass. */
    private static int scale(int argb, float f) {
        int r = (int) (((argb >> 16) & 0xFF) * f), gr = (int) (((argb >> 8) & 0xFF) * f), b = (int) ((argb & 0xFF) * f);
        r = Math.max(r, (SEG_GHOST >> 16) & 0xFF);
        gr = Math.max(gr, (SEG_GHOST >> 8) & 0xFF);
        b = Math.max(b, SEG_GHOST & 0xFF);
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    /** Eases {@code shown} towards {@code target} so drums roll, landing exactly on it within a hundredth of a step. */
    public static double settle(double shown, double target, float ease, double step) {
        if (Double.isNaN(shown)) {
            return target;
        }
        double next = shown + (target - shown) * ease;
        return Math.abs(target - next) < step * 0.01 ? target : next;
    }

    // --- paper notes ---------------------------------------------------------------------

    /**
     * Paper notes pinned on a dark panel (the Interoperable Manual): body, darker edge, ink for
     * text and an accent ink for highlighted words. Text on paper is drawn without shadow.
     */
    public enum Paper {
        /** Cream, ruled in faint blue, held by a red pin. */
        NOTE(0xFFF3EBD6, 0xFFCDBE9A, 0xFF3B3226, 0xFF1F5E8C, 0xFFC8392E),
        /** A yellow sticky note, taped on. */
        STICKY(0xFFF6E28A, 0xFFD2B94A, 0xFF3D3414, 0xFF9A4A10, 0),
        /** A pale blue index card with a red head rule, held by a blue pin. */
        TIP(0xFFE4EEF6, 0xFFAFC2D3, 0xFF26323D, 0xFF1D6B5C, 0xFF3A78C8),
        /** Pink, with a hazard band along the top: limits and things that break. */
        WARN(0xFFF6DED6, 0xFFD3A293, 0xFF4A2620, 0xFFA3261C, 0xFFC8392E);

        public final int body, edge, ink, accent, pin;

        Paper(int body, int edge, int ink, int accent, int pin) {
            this.body = body;
            this.edge = edge;
            this.ink = ink;
            this.accent = accent;
            this.pin = pin;
        }
    }

    /**
     * A paper note at (x, y), w x h, on a panel of colour {@code behind}: a drop shadow, the paper
     * with a darker edge, a folded bottom-right corner, ruled lines from {@code ruleY} every
     * {@code ruleStep} px (NOTE / TIP; {@code ruleStep} 0 = none) and its fastening: a pin
     * ({@code seed} picks where along the top), tape (STICKY) or a hazard band (WARN).
     */
    public static void paper(GuiGraphics g, int x, int y, int w, int h, Paper paper, int seed, int behind, int ruleY, int ruleStep) {
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x60000000);
        g.fill(x, y, x + w, y + h, paper.edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, paper.body);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, mix(paper.body, paper.edge, 0.4f));
        if (ruleStep > 0 && (paper == Paper.NOTE || paper == Paper.TIP)) {
            int rule = paper == Paper.TIP ? 0x30406A90 : 0x2E3E6EA8;
            for (int ly = ruleY; ly < y + h - 5; ly += ruleStep) {
                g.fill(x + 3, ly, x + w - 3, ly + 1, rule);
            }
        }
        if (paper == Paper.TIP && ruleStep > 0) {
            g.fill(x + 3, ruleY - ruleStep - 1, x + w - 3, ruleY - ruleStep, 0x80D04A40);
        }
        if (paper == Paper.WARN) {
            for (int row = 0; row < 3; row++) {
                for (int sx = x + 1; sx < x + w - 1; sx++) {
                    if (((sx - x + row) / 3) % 2 == 0) {
                        int run = 1;
                        while (sx + run < x + w - 1 && ((sx + run - x + row) / 3) % 2 == 0) {
                            run++;
                        }
                        g.fill(sx, y + 1 + row, sx + run, y + 2 + row, 0xFFE2B022);
                        sx += run - 1;
                    } else {
                        g.fill(sx, y + 1 + row, sx + 1, y + 2 + row, 0xFF2E2A26);
                    }
                }
            }
        }
        // Folded corner: the flap in the paper's edge colour, the cut showing the panel behind.
        int c = 6, cx = x + w - c, cy = y + h - c;
        for (int i = 0; i < c; i++) {
            int split = cx + (c - 1 - i);
            g.fill(cx, cy + i, split, cy + i + 1, i == c - 1 ? paper.edge : mix(paper.body, paper.edge, 0.7f));
            g.fill(split, cy + i, split + 1, cy + i + 1, paper.edge);
            g.fill(split + 1, cy + i, x + w + 2, cy + i + 1, behind);
        }
        g.fill(cx, y + h, x + w + 2, y + h + 2, behind);
        g.fill(cx - 4, y + h, cx, y + h + 2, 0x30000000);
        // Fastening.
        int px = x + w / 4 + Math.floorMod(seed * 37, Math.max(1, w / 2));
        if (paper == Paper.STICKY) {
            int tx = x + w / 2 - 12 + Math.floorMod(seed * 7, 9) - 4;
            g.fill(tx, y - 3, tx + 24, y + 5, 0xA0EFE6C8);
            g.fill(tx, y - 3, tx + 24, y - 2, 0x60FFFFFF);
        } else {
            int py = paper == Paper.WARN ? y + 6 : y + 4;
            disc(g, px + 0.5, py + 1.5, 3, 0x70000000);
            disc(g, px, py, 3, mix(paper.pin, 0xFF000000, 0.35f));
            disc(g, px - 0.5, py - 0.5, 2, paper.pin);
            g.fill(px - 1, py - 2, px, py - 1, 0xC0FFFFFF);
        }
    }

    /** {@code a} blended towards {@code b} by {@code f} (opaque). */
    public static int mix(int a, int b, float f) {
        int r = Math.round((a >> 16 & 255) * (1 - f) + (b >> 16 & 255) * f);
        int gg = Math.round((a >> 8 & 255) * (1 - f) + (b >> 8 & 255) * f);
        int bl = Math.round((a & 255) * (1 - f) + (b & 255) * f);
        return 0xFF000000 | r << 16 | gg << 8 | bl;
    }

    /** A thin scrollbar on a dark panel: the track from y0 to y1 and a thumb for {@code view} of {@code total} at {@code offset}. */
    public static void scrollbar(GuiGraphics g, int x, int y0, int y1, double offset, double view, double total, boolean hover) {
        if (total <= view) {
            return;
        }
        g.fill(x, y0, x + 3, y1, METER_DARK);
        int track = y1 - y0;
        int thumb = Math.max(12, (int) Math.round(track * view / total));
        int ty = y0 + (int) Math.round((track - thumb) * Math.max(0, Math.min(1, offset / (total - view))));
        g.fill(x, ty, x + 3, ty + thumb, hover ? 0xFFF0EEEA : 0xFFC8C6C2);
        g.fill(x + 2, ty, x + 3, ty + thumb, 0xFF8A8884);
    }

    /** A solid arrow head pointing left ({@code dir} -1) or right (+1), {@code size} px tall either side of {@code cy}. */
    public static void arrow(GuiGraphics g, int cx, int cy, int size, int dir, int color) {
        for (int i = 0; i <= size; i++) {
            int x = cx + dir * (i - size / 2);
            int half = size - i;
            g.fill(x, cy - half, x + 1, cy + half + 1, color);
        }
    }

    // --- text ------------------------------------------------------------------------

    /** {@code text} from {@code x}, shrunk to {@code maxWidth} if wider. */
    public static void fitLeft(GuiGraphics g, Font font, String text, double x, double y, int maxWidth, int color, boolean shadow) {
        drawScaled(g, font, text, x, y, maxWidth, color, shadow, 0);
    }

    public static void fitCentered(GuiGraphics g, Font font, String text, double centerX, double y, int maxWidth, int color, boolean shadow) {
        drawScaled(g, font, text, centerX, y, maxWidth, color, shadow, 1);
    }

    public static void fitRight(GuiGraphics g, Font font, String text, double right, double y, int maxWidth, int color, boolean shadow) {
        drawScaled(g, font, text, right, y, maxWidth, color, shadow, 2);
    }

    private static void drawScaled(GuiGraphics g, Font font, String text, double anchor, double y, int maxWidth, int color,
                                   boolean shadow, int align) {
        int w = font.width(text);
        float scale = w > maxWidth && maxWidth > 0 ? maxWidth / (float) w : 1f;
        double x = align == 0 ? anchor : align == 1 ? anchor - w * scale / 2.0 : anchor - w * scale;
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, color, shadow);
        g.pose().popPose();
    }

    public static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
