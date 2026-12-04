package de.yumii.electrosynchronics.cee;

import de.yumii.electrosynchronics.Lang;
import de.yumii.electrosynchronics.VisorText;
import de.yumii.electrosynchronics.ui.CreateStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * The CEE Rectifier's panel, in the CEE Inverter's Create style (see the cio-create-style-ui
 * skill), reading the other way: AC in, DC out.
 *
 * <ul>
 *   <li><b>Header</b>: the state's colour (slate running, amber limiting or waiting for AC, red
 *   tripped or over-voltage, grey off).</li>
 *   <li><b>Drums</b>: AC IN (volts between phases), DC OUT volts, kW, over the load glow line.</li>
 *   <li><b>Instruments</b>: the RTI LCD (state, input, each phase, DC out) and the phasor dial of
 *   the input, drawn in the order it was measured.</li>
 *   <li><b>Controls</b>: the OUTPUT knob (DC setpoint), the regulator's tap gauge with the most the
 *   bridge can give, CEE's connect / disconnect icon as the switch, RUN / LIMIT / TRIP lamps.</li>
 *   <li><b>Footer</b>: lamp, what it is doing or what to fix, Done.</li>
 * </ul>
 */
public class CeeRectifierScreen extends Screen {
    private static final int EXTRA = 24, FRAME_H = CreateStyle.BG_H + EXTRA;
    static final int[] PRESETS = {0, 12, 24, 48, 110, 120, 220, 240, 300, 400, 500, 600, 750, 800, 1000, 1500, 2000, 3000, 4000};

    // Layout, GUI px from the frame's top left (as CeeInverterScreen's).
    private static final int DRUMS_X0 = 18, DRUMS_Y0 = 18, DRUMS_X1 = 233, DRUMS_Y1 = 83;
    private static final int DRUM_Y = 31, DRUM_H = CreateStyle.DRUM_H, DRUM_PITCH = CreateStyle.DRUM_PITCH;
    private static final int IN_DRUMS_X = 26, DC_DRUMS_X = 104, LOAD_DRUMS_X = 178;
    private static final int GLOW_Y = 79;
    private static final int LCD_X0 = 18, LCD_Y0 = 86, LCD_X1 = 139, LCD_Y1 = 160;
    private static final int DIAL_X0 = 143, DIAL_Y0 = 86, DIAL_X1 = 233, DIAL_Y1 = 160;
    private static final int CARD_X0 = 18, CARD_Y0 = 164, CARD_X1 = 233, CARD_Y1 = 210;
    private static final int KNOB_X = 40, KNOB_Y = 178, KNOB_R = 11;
    private static final int POWER_X = 144, POWER_Y = 175;
    private static final int LAMPS_X = 168, LAMPS_Y = 170, LAMP_STEP = 12;
    private static final float SWEEP = RectifierState.KNOB_SWEEP;
    private static final int ICON_OFF_U = 211, ICON_ON_U = 227, ICON_V = 121, ICON_W = 15, ICON_H = 16;
    private static final int TEXT = CreateStyle.TEXT_DARK;
    static final int LCD_LIT = 0xFF8BA2B8, LCD_LIT_LOW = 0xFF7F97AE, DIAL_FACE = 0xFF1E2024;
    static final int[] PHASE_INK = {VisorText.LCD_INK, 0xFF7A1C1C, 0xFF1D5B2A};
    static final int[] PHASE = {0xFFF0F0E6, 0xFFE8574A, 0xFF5CD27A};

    private final BlockPos pos;
    private boolean enabled;
    private int setpoint;
    private boolean setpointDirty, dragging;
    private int pendingTicks;
    private double inShown = Double.NaN, dcShown, loadShown;

    CeeRectifierScreen(RectifierState rectifier) {
        super(rectifier.blockEntity().getBlockState().getBlock().getName());
        this.pos = rectifier.blockEntity().getBlockPos();
        this.enabled = rectifier.isEnabled();
        this.setpoint = rectifier.setpoint();
    }

    @Nullable
    private RectifierState rectifier() {
        return minecraft != null && minecraft.level != null ? RectifierState.of(minecraft.level.getBlockEntity(pos)) : null;
    }

    private int left() {
        return (width - CreateStyle.BG_W) / 2;
    }

    private int top() {
        return (height - FRAME_H) / 2;
    }

    // --- drawing --------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CreateStyle.frame(g, left(), top(), EXTRA);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        RectifierState r = rectifier();
        if (r == null) {
            return;
        }
        int l = left(), t = top();
        drawHeader(g, r, l, t);
        drawDrums(g, r, l, t);
        drawLcd(g, r, l, t);
        drawDial(g, r, l, t);
        drawControls(g, r, l, t, mouseX, mouseY);
        CreateStyle.footer(g, font, l, t, EXTRA, lampColour(r), statusLine(r), mouseX, mouseY);
    }

    private void drawHeader(GuiGraphics g, RectifierState r, int l, int t) {
        RectifierDevice.State state = r.state();
        CreateStyle.Header colour = switch (state) {
            case RUNNING, READY -> CreateStyle.Header.SLATE;
            case LIMIT, NO_AC, UNSTEADY -> CreateStyle.Header.AMBER;
            case OFF -> CreateStyle.Header.GRAY;
            default -> CreateStyle.Header.RED;
        };
        CreateStyle.header(g, font, l, t, colour, title, Lang.component("rectifier.visor." + state.key()).getString());
    }

    private boolean inKilo;

    private void drawDrums(GuiGraphics g, RectifierState r, int l, int t) {
        CreateStyle.sunken(g, l + DRUMS_X0, t + DRUMS_Y0, l + DRUMS_X1, t + DRUMS_Y1);
        // Targets on whole display steps, so the drums stand still when the reading does.
        // L-L voltage; above 9999 V the four drums switch to kV with two decimals
        boolean kilo = r.lineAvg() >= 9999.5;
        double in = kilo ? Math.round(r.lineAvg() / 10.0) / 100.0 : Math.round(r.lineAvg());
        if (kilo != inKilo) {
            inKilo = kilo;
            inShown = in;
        }
        double dc = r.isRunning() ? Math.round(r.dcVolts()) : 0;
        double kw = r.isRunning() ? Math.round(r.dcWatts() / 100.0) / 10.0 : 0;
        inShown = CreateStyle.settle(inShown, in, 0.12f, kilo ? 0.01 : 1);
        dcShown = CreateStyle.settle(dcShown, dc, 0.12f, 1);
        loadShown = CreateStyle.settle(loadShown, kw, 0.12f, 0.1);

        drumCaption(g, l + IN_DRUMS_X, 4, kilo ? "AC IN kV" : "AC IN V", t);
        drumCaption(g, l + DC_DRUMS_X, 4, "DC OUT", t);
        drumCaption(g, l + LOAD_DRUMS_X, 3, "kW", t);
        CreateStyle.drums(g, font, l + IN_DRUMS_X, t + DRUM_Y, kilo ? inShown * 100 : inShown, 4, kilo ? 2 : 0);
        CreateStyle.drums(g, font, l + DC_DRUMS_X, t + DRUM_Y, dcShown, 4, 0);
        CreateStyle.drums(g, font, l + LOAD_DRUMS_X, t + DRUM_Y, loadShown * 10, 3, 1);
        CreateStyle.glowLine(g, l + DRUMS_X0 + 5, l + DRUMS_X1 - 5, t + GLOW_Y, r.isRunning() ? r.dcWatts() / r.maxPower() : 0);
    }

    private void drumCaption(GuiGraphics g, int x, int drums, String label, int t) {
        int w = drums * DRUM_PITCH;
        CreateStyle.fitCentered(g, font, label, x + w / 2.0, t + DRUMS_Y0 + 3, w + 8, CreateStyle.CAPTION, false);
    }

    private void drawLcd(GuiGraphics g, RectifierState r, int l, int t) {
        int x0 = l + LCD_X0, y0 = t + LCD_Y0, x1 = l + LCD_X1, y1 = t + LCD_Y1;
        CeeRectifierScreen.bezel(g, x0, y0, x1, y1);
        int ix0 = x0 + 5, iy0 = y0 + 5, ix1 = x1 - 5, iy1 = y1 - 5;
        g.fillGradient(ix0, iy0, ix1, iy1, LCD_LIT, LCD_LIT_LOW);
        String[][] rows = {
                {"L1", phase(r, 0)},
                {"L2", phase(r, 1)},
                {"L3", phase(r, 2)},
                {Lang.component("rectifier.cee_screen.row.dc").getString(), r.isRunning()
                        ? Math.round(r.dcVolts()) + " V" : "-- V"},
        };
        for (int i = 0; i < rows.length; i++) {
            int y = iy0 + 3 + i * 10;
            int ink = i < 3 ? PHASE_INK[i] : VisorText.LCD_INK_DIM;
            VisorText.drawGui(g, font, rows[i][0], ix0 + 3, y, ink, VisorText.LCD_SHADOW);
            String value = rows[i][1];
            float scale = Math.min(1f, (ix1 - ix0 - 30) / (float) Math.max(1, font.width(value)));
            g.pose().pushPose();
            g.pose().translate(ix1 - 3 - font.width(value) * scale, y + (1 - scale) * 4, 0);
            g.pose().scale(scale, scale, 1f);
            VisorText.drawGui(g, font, value, 0, 0, VisorText.LCD_INK, VisorText.LCD_SHADOW);
            g.pose().popPose();
        }
    }

    private static String phase(RectifierState r, int i) {
        return Math.round(r.phaseVolts(i)) + " V " + String.format("%.1f", r.phaseAmps(i)) + " A";
    }

    /** The input's phases, in the order measured (L1 up, the others behind it clockwise). */
    private void drawDial(GuiGraphics g, RectifierState r, int l, int t) {
        CreateStyle.sunken(g, l + DIAL_X0, t + DIAL_Y0, l + DIAL_X1, t + DIAL_Y1);
        double cx = l + (DIAL_X0 + DIAL_X1) / 2.0, cy = t + (DIAL_Y0 + DIAL_Y1) / 2.0 + 4;
        double rad = Math.min(DIAL_X1 - DIAL_X0, DIAL_Y1 - DIAL_Y0) / 2.0 - 10;
        CeeRectifierScreen.disc(g, cx, cy, rad + 2, 0xFF8E9298);
        CeeRectifierScreen.disc(g, cx, cy, rad, DIAL_FACE);
        for (int a = 0; a < 360; a += 30) {
            double ar = Math.toRadians(a);
            for (double d = rad - (a % 90 == 0 ? 5 : 3); d < rad - 1; d += 0.5) {
                CeeRectifierScreen.dot(g, cx + Math.sin(ar) * d, cy - Math.cos(ar) * d, 0xFF6A6E74);
            }
        }
        if (r.inputHz() > 0) {
            double max = Math.max(1, Math.max(r.phaseVolts(0), Math.max(r.phaseVolts(1), r.phaseVolts(2))));
            for (int i = 0; i < 3; i++) {
                double length = (rad - 6) * r.phaseVolts(i) / max;
                double angle = Math.toRadians(-r.phaseOffset(i));
                CeeRectifierScreen.line(g, cx, cy, cx + Math.sin(angle) * length, cy - Math.cos(angle) * length, PHASE[i]);
                double lx = cx + Math.sin(angle) * (rad - 12), ly = cy - Math.cos(angle) * (rad - 12) + (i == 0 ? 8 : 0);
                CreateStyle.fitCentered(g, font, "L" + (i + 1), lx + 6 * Math.sin(angle + Math.PI / 2), ly - 4, 20,
                        PHASE[i], false);
            }
        }
        CeeRectifierScreen.disc(g, cx, cy, 2.5, 0xFFB8BCC2);
        CreateStyle.fitLeft(g, font, Lang.component("rectifier.cee_screen.phase").getString(), l + DIAL_X0 + 4, t + DIAL_Y0 + 3,
                DIAL_X1 - DIAL_X0 - 8, CreateStyle.CAPTION, false);
    }

    private void drawControls(GuiGraphics g, RectifierState r, int l, int t, int mouseX, int mouseY) {
        CreateStyle.card(g, l + CARD_X0, t + CARD_Y0, CARD_X1 - CARD_X0, CARD_Y1 - CARD_Y0);
        CeeRectifierScreen.knob(g, l + KNOB_X, t + KNOB_Y, presetIndex(setpoint) / (float) (PRESETS.length - 1), 0xFF2E2E30);
        CreateStyle.fitCentered(g, font, Lang.component("rectifier.screen.output").getString(),
                l + KNOB_X, t + CARD_Y1 - 17, 48, CreateStyle.CAPTION, false);
        CreateStyle.fitCentered(g, font, setpoint + " V", l + KNOB_X, t + CARD_Y1 - 8, 52, TEXT, false);

        g.blit(CreateStyle.CEE_METER, l + POWER_X, t + POWER_Y, enabled ? ICON_ON_U : ICON_OFF_U, ICON_V, ICON_W, ICON_H, 256, 256);
        if (CreateStyle.in(mouseX, mouseY, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
            g.fill(l + POWER_X, t + POWER_Y, l + POWER_X + ICON_W, t + POWER_Y + ICON_H, 0x30FFFFFF);
        }
        RectifierDevice.State state = r.state();
        boolean[] on = {r.isRunning() || state == RectifierDevice.State.READY,
                state == RectifierDevice.State.LIMIT, state == RectifierDevice.State.TRIPPED};
        int[] colours = {CreateStyle.LAMP_GREEN, CreateStyle.LAMP_AMBER, CreateStyle.LAMP_RED};
        String[] keys = {state == RectifierDevice.State.READY ? "rectifier.visor.ready" : "inverter.screen.lamp.run",
                "inverter.screen.lamp.limit", "inverter.screen.lamp.trip"};
        for (int i = 0; i < 3; i++) {
            int lx = l + LAMPS_X, ly = t + LAMPS_Y + i * LAMP_STEP;
            CreateStyle.lamp(g, lx, ly, 6, colours[i], on[i]);
            CreateStyle.fitLeft(g, font, Lang.component(keys[i]).getString(), lx + 10, ly - 1, 50, TEXT, false);
        }
    }

    private static int lampColour(RectifierState r) {
        return switch (r.state()) {
            case RUNNING, READY -> CreateStyle.LAMP_GREEN;
            case LIMIT, NO_AC, UNSTEADY -> CreateStyle.LAMP_AMBER;
            case OFF -> 0xFF5A5A5A;
            default -> CreateStyle.LAMP_RED;
        };
    }

    /** The footer: what's wrong with the input if anything, else the state. */
    private Component statusLine(RectifierState r) {
        if (r.state() == RectifierDevice.State.UNSTEADY) {
            return Lang.component("rectifier.state.unsteady");
        }
        if (r.state() == RectifierDevice.State.LIMIT && setpoint > 0 && setpoint > r.dcNatural() + 2) {
            return Lang.component("rectifier.cee_screen.status.short_of", setpoint, Math.round(r.dcNatural()));
        }
        return Lang.component("rectifier.state." + r.state().key());
    }

    // --- input ------------------------------------------------------------------------

    private static int presetIndex(int volts) {
        int best = 0;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] <= volts) {
                best = i;
            }
        }
        return best;
    }

    private boolean overKnob(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        return dx * dx + dy * dy <= (KNOB_R + 2) * (KNOB_R + 2);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int l = left(), t = top();
            if (overKnob(mx, my)) {
                dragging = true;
                turnTo(mx, my);
                return true;
            }
            if (CreateStyle.in(mx, my, l + POWER_X, t + POWER_Y, ICON_W, ICON_H)) {
                enabled = !enabled;
                pendingTicks = 10;
                send(RectifierSettingsPacket.ENABLED, enabled ? 1 : 0);
                click(enabled ? 1.2f : 0.9f);
                return true;
            }
            if (CreateStyle.overDone(mx, my, l, t, EXTRA)) {
                click(1f);
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragging) {
            turnTo(mx, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int step = (int) Math.signum(scrollY);
        if (step == 0 || !overKnob(mx, my)) {
            return false;
        }
        if (hasShiftDown() || hasControlDown()) {
            setSetpoint(setpoint + step * (hasShiftDown() ? 10 : 1));
        } else {
            int index = presetIndex(setpoint);
            int next = step < 0 && PRESETS[index] != setpoint ? index : index + step;
            setSetpoint(PRESETS[Math.max(0, Math.min(PRESETS.length - 1, next))]);
        }
        return true;
    }

    private void turnTo(double mx, double my) {
        double dx = mx - (left() + KNOB_X), dy = my - (top() + KNOB_Y);
        if (dx * dx + dy * dy < 9) {
            return;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        double fraction = Math.max(0, Math.min(1, (degrees + SWEEP / 2) / SWEEP));
        setSetpoint(PRESETS[(int) Math.round(fraction * (PRESETS.length - 1))]);
    }

    private void setSetpoint(int volts) {
        int clamped = RectifierState.clampSetpoint(volts);
        if (clamped != setpoint) {
            setpoint = clamped;
            setpointDirty = true;
            click(1.4f);
        }
    }

    private void send(int setting, double value) {
        PacketDistributor.sendToServer(new RectifierSettingsPacket(pos, setting, value));
    }

    private void click(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4f));
        }
    }

    @Override
    public void tick() {
        super.tick();
        flush();
        RectifierState r = rectifier();
        if (r == null) {
            onClose();
            return;
        }
        if (pendingTicks > 0) {
            pendingTicks--;
        } else if (!dragging) {
            // A trip switches it off server side; the icon follows. So does the in-world knob or a computer.
            enabled = r.isEnabled();
            if (!setpointDirty) {
                setpoint = r.setpoint();
            }
        }
    }

    private void flush() {
        if (setpointDirty) {
            setpointDirty = false;
            pendingTicks = 10;
            send(RectifierSettingsPacket.SETPOINT, setpoint);
        }
    }

    @Override
    public void removed() {
        flush();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    static void bezel(GuiGraphics graphics, int x0, int y0, int x1, int y1) { CreateStyle.bezel(graphics, x0, y0, x1, y1); }
    static void knob(GuiGraphics graphics, int cx, int cy, float fraction, int pointer) { CreateStyle.knob(graphics, cx, cy, 11, SWEEP, fraction, pointer); }
    static void disc(GuiGraphics graphics, double cx, double cy, double radius, int color) { CreateStyle.disc(graphics, cx, cy, radius, color); }
    static void dot(GuiGraphics graphics, double x, double y, int color) { CreateStyle.dot(graphics, x, y, color); }
    static void line(GuiGraphics graphics, double x0, double y0, double x1, double y1, int color) { CreateStyle.line(graphics, x0, y0, x1, y1, color); }
}
