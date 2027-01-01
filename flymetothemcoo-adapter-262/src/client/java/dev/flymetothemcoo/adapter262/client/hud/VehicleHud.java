package dev.flymetothemcoo.adapter262.client.hud;

import dev.flymetothemcoo.adapter262.VehicleNetworking;
import dev.flymetothemcoo.adapter262.client.camera.MouseFlight;
import dev.flymetothemcoo.adapter262.client.config.ClientSettings;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Lightweight speed/fuel/health/throttle/altitude HUD. Rotor telemetry adds collective, rotor
 * RPM, load and vertical speed rows. The optional HiOre adapter owns the warning banners.
 * Vanilla clients without the dependency keep the existing text fallback.
 *
 * <p>The panel is laid out as three fixed-width, left-aligned columns (label, value, unit) so the
 * unit column never shifts as digits change and the total width never jumps.</p>
 *
 * <p>Low-fuel and low-durability alerts also draw a top-centre banner (vertically stacked when both
 * trigger) that stays visible even when the corner panel is disabled. The server already folds the
 * owner's per-instance alert toggles into those two booleans, so a disabled toggle never fires.</p>
 */
public final class VehicleHud implements HudElement {
    /** Installed by the optional GUI adapter after the version gate succeeds. */
    @FunctionalInterface
    public interface Alerts {
        void show(String fuel, String health, float top, float pulse);
    }

    private static Alerts display;
    private static boolean showing;

    public static void installAlerts(Alerts next) {
        display = next;
    }

    static void clearAlerts() {
        if (showing && display != null) {
            display.show(null, null, 0, 0);
            showing = false;
        }
    }

    private static final int PANEL_COLOR = 0x90000000;
    private static final int SPEED_COLOR = 0xFFFFFFFF;
    private static final int FUEL_COLOR = 0xFFFFC857;
    private static final int HEALTH_COLOR = 0xFFFF6B6B;
    private static final int THROTTLE_COLOR = 0xFF4ADE80;
    private static final int ALTITUDE_COLOR = 0xFFB8BBC0;
    private static final int STATUS_COLOR = 0xFF7DD3FC;
    private static final int AERO_COLOR = 0xFF86EFAC;
    private static final int AERO_STALL_COLOR = 0xFFFFB86B;
    private static final int MARGIN = 6;
    private static final int PADDING = 3;
    private static final String VALUE_WIDTH_SAMPLE = "100.0";

    private static final int ALERT_BANNER_TOP = 14;
    private static final int ALERT_BANNER_GAP = 3;
    private static final int ALERT_BANNER_PADDING_X = 8;
    private static final int ALERT_BANNER_PADDING_Y = 4;
    private static final int ALERT_FUEL_BOX_COLOR = 0xC8331A00;
    private static final int ALERT_FUEL_BORDER_COLOR = 0xFFFFC857;
    private static final int ALERT_FUEL_TEXT_COLOR = 0xFFFFD166;
    private static final int ALERT_HEALTH_BOX_COLOR = 0xC83B0A0A;
    private static final int ALERT_HEALTH_BORDER_COLOR = 0xFFFF6B6B;
    private static final int ALERT_HEALTH_TEXT_COLOR = 0xFFFF7A7A;
    private static final long ALERT_PULSE_PERIOD_MILLIS = 667L;
    private static final float ALERT_PULSE_MIN = 0.58f;
    private static final String LOW_FUEL_KEY = "hud.flymetothemcoo.alert.low_fuel";
    private static final String LOW_HEALTH_KEY = "hud.flymetothemcoo.alert.low_health";

    /** Alert kinds in the order they stack from the top of the screen. */
    enum AlertKind {
        LOW_FUEL,
        LOW_HEALTH
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker) {
        MouseFlight.renderHud(extractor);
        VehicleNetworking.HudPayload payload = VehicleHudState.payload();
        if (payload == null) {
            clearAlerts();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        float pulse = pulseAlpha(System.currentTimeMillis());
        String percent = tr("hud.flymetothemcoo.unit.percent", "%");
        int fuelColor = payload.lowFuelAlert()
                ? pulseTint(ALERT_FUEL_TEXT_COLOR, pulse) : FUEL_COLOR;
        int healthColor = payload.lowHealthAlert()
                ? pulseTint(ALERT_HEALTH_TEXT_COLOR, pulse) : HEALTH_COLOR;
        ClientProxyState pilotState = ClientProxyStateRegistry.currentPilot();
        boolean ground = pilotState != null && pilotState.config != null
                && !pilotState.config.airplane();
        List<Row> rows = ground
                ? groundRows(payload, pilotState, fuelColor, healthColor, percent)
                : airRows(payload, pilotState, fuelColor, healthColor, percent, pulse);

        renderAlertBanners(extractor, font, payload, pulse, rows.size());
        VehicleHudState.Corner corner = VehicleHudState.corner();
        if (!showCornerPanel(ClientSettings.get().hudEnabled(), VehicleHudState.panelVisible(),
                corner)) {
            return;
        }

        // Font-measured columns: compact but stable, so changing digits never shifts the unit column.
        float labelWidth = 0f;
        float valueWidth = font.width(VALUE_WIDTH_SAMPLE);
        float unitWidth = 0f;
        for (Row row : rows) {
            labelWidth = Math.max(labelWidth, font.width(row.label()));
            valueWidth = Math.max(valueWidth, font.width(row.value()));
            unitWidth = Math.max(unitWidth, font.width(row.unit()));
        }
        float labelToValueGap = font.width("  ");
        float valueToUnitGap = font.width(" ");
        int contentWidth = Math.round(labelWidth + labelToValueGap + valueWidth + valueToUnitGap
                + unitWidth);
        int contentHeight = font.lineHeight * rows.size() + 2;
        int panelWidth = contentWidth + PADDING * 2;
        int panelHeight = contentHeight + PADDING * 2;
        int guiWidth = extractor.guiWidth();
        int guiHeight = extractor.guiHeight();
        int panelX = switch (corner) {
            case TOP_LEFT, BOTTOM_LEFT -> MARGIN;
            default -> Math.max(MARGIN, guiWidth - panelWidth - MARGIN);
        };
        int panelY = switch (corner) {
            case TOP_LEFT, TOP_RIGHT -> MARGIN;
            default -> Math.max(MARGIN, guiHeight - panelHeight - MARGIN);
        };
        int x = panelX + PADDING;
        int y = panelY + PADDING;

        extractor.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, PANEL_COLOR);
        int labelX = x;
        int valueX = Math.round(labelX + labelWidth + labelToValueGap);
        int unitX = Math.round(valueX + valueWidth + valueToUnitGap);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int rowY = y + i * font.lineHeight;
            extractor.text(font, row.label(), labelX, rowY, row.color());
            extractor.text(font, row.value(), valueX, rowY, row.color());
            extractor.text(font, row.unit(), unitX, rowY, row.color());
        }
    }

    /**
     * Shared panel gate for AIR and GROUND rows. The top-centre alert banners are rendered before
     * this check, so an external dashboard can hide only the corner numbers while keeping the
     * low-fuel and low-durability warnings visible.
     *
     * @param hudEnabled  player preference
     * @param panelVisible per-session override from {@code setVehicleHudPanelVisible}
     * @param corner      configured corner
     * @return whether the five numeric rows may render
     */
    static boolean showCornerPanel(boolean hudEnabled, boolean panelVisible,
                                   VehicleHudState.Corner corner) {
        return hudEnabled && panelVisible && corner != VehicleHudState.Corner.OFF;
    }

    /** Aircraft rows: speed, fuel, durability, throttle/collective, optional rotor/aero data, altitude. */
    private static List<Row> airRows(VehicleNetworking.HudPayload payload, ClientProxyState state, int fuelColor,
                                     int healthColor, String percent, float pulse) {
        var rotor = state == null ? null : state.liveRotor();
        List<Row> rows = new ArrayList<>(rotor == null ? 5 : 8);
        rows.add(new Row(tr("hud.flymetothemcoo.speed", "Speed"),
                String.format(Locale.ROOT, "%.1f", payload.speed()),
                tr("hud.flymetothemcoo.unit.mps", "m/s"), SPEED_COLOR));
        rows.add(new Row(tr("hud.flymetothemcoo.fuel", "Fuel"),
                payload.maxFuel() > 0f ? Integer.toString(percent(payload.fuel(), payload.maxFuel())) : "—",
                percent, fuelColor));
        rows.add(new Row(tr("hud.flymetothemcoo.health", "Durability"),
                Integer.toString(percent(payload.health(), payload.maxHealth())),
                percent, healthColor));
        rows.add(rotor != null ? new Row(tr("hud.flymetothemcoo.collective", "Collective"),
                Integer.toString(percent(rotor.collective(),1f)),percent,THROTTLE_COLOR) :
                new Row(tr("hud.flymetothemcoo.throttle", "Throttle"),
                        Integer.toString(percent(payload.throttle(), 1f)), percent, THROTTLE_COLOR));
        if (rotor != null) {
            float vertical = Float.isFinite(state.vy) ? Math.round(state.vy * 200f) / 10f : 0f;
            if (Math.abs(vertical) < 0.05f) {
                vertical = 0f;
            }
            rows.add(new Row(tr("hud.flymetothemcoo.rotor_rpm","Rotor RPM"),
                    Integer.toString(percent(rotor.rotorRpm(),1f)),percent,0xff91ffe2));
            rows.add(new Row(tr("hud.flymetothemcoo.rotor_load","Load"),
                    Integer.toString(percent(rotor.engineLoad(),1f)),percent,0xffffcd75));
            rows.add(new Row(tr("hud.flymetothemcoo.vertical_speed","V/S"),
                    String.format(Locale.ROOT,vertical==0?"%.1f":"%+.1f",vertical),
                    tr("hud.flymetothemcoo.unit.mps","m/s"),SPEED_COLOR));
        }
        // Fixed-wing simcade instruments (API 1.12): compact AoA and load factor readouts that only
        // appear while the airplane is actually in the airborne aero phase. Other profiles keep
        // their original rows untouched.
        var aero = state == null ? null : state.liveAeroFlightStatus();
        if (aero != null) {
            rows.add(new Row(tr("hud.flymetothemcoo.aoa", "AoA"),
                    aoaText(aero.aoaDeg()), tr("hud.flymetothemcoo.unit.degrees", "°"), AERO_COLOR));
            rows.add(new Row(tr("hud.flymetothemcoo.load_factor", "G"),
                    loadFactorText(aero.loadFactorG()), tr("hud.flymetothemcoo.unit.g", "G"),
                    AERO_COLOR));
            if (stallWarning(aero.stalling(), aero.stallFactor())) {
                rows.add(new Row("", tr("hud.flymetothemcoo.aero.stall", "STALL"), "",
                        pulseTint(AERO_STALL_COLOR, pulse)));
            }
        }
        rows.add(new Row(tr("hud.flymetothemcoo.altitude", "Altitude"),
                Long.toString(Math.round(payload.altitude())),
                tr("hud.flymetothemcoo.unit.meters", "m"), ALTITUDE_COLOR));
        return rows;
    }

    /** Signed one-decimal AoA text; non-finite input falls back to a neutral value. */
    static String aoaText(float aoaDeg) {
        return Float.isFinite(aoaDeg)
                ? String.format(Locale.ROOT, "%+.1f", Math.clamp(aoaDeg, -180f, 180f))
                : "+0.0";
    }

    /** One-decimal load-factor text; non-finite input falls back to zero. */
    static String loadFactorText(float loadFactorG) {
        return Float.isFinite(loadFactorG)
                ? String.format(Locale.ROOT, "%.1f", Math.clamp(loadFactorG, -20f, 20f))
                : "0.0";
    }

    /** Stall banner threshold shared by the HUD and its contract tests. */
    static boolean stallWarning(boolean stalling, float stallFactor) {
        return stalling || (Float.isFinite(stallFactor) && stallFactor >= 0.45f);
    }

    /**
     * Ground rows: m/s and km/h speeds, fuel, durability and the concise ground status tag. The
     * airborne-only altitude/throttle rows are deliberately hidden ({@code VEHICLE_PACK_SPEC.md}
     * §9.3 ground HUD).
     */
    private static List<Row> groundRows(VehicleNetworking.HudPayload payload,
                                        ClientProxyState state, int fuelColor, int healthColor,
                                        String percent) {
        List<Row> rows = new ArrayList<>(6);
        rows.add(new Row(tr("hud.flymetothemcoo.speed", "Speed"),
                String.format(Locale.ROOT, "%.1f", payload.speed()),
                tr("hud.flymetothemcoo.unit.mps", "m/s"), SPEED_COLOR));
        rows.add(new Row(tr("hud.flymetothemcoo.speed_kmh", "Speed"),
                String.format(Locale.ROOT, "%.1f", payload.speed() * 3.6f),
                tr("hud.flymetothemcoo.unit.kmh", "km/h"), SPEED_COLOR));
        rows.add(new Row(tr("hud.flymetothemcoo.fuel", "Fuel"),
                payload.maxFuel() > 0f
                        ? Integer.toString(percent(payload.fuel(), payload.maxFuel())) : "—",
                percent, fuelColor));
        rows.add(new Row(tr("hud.flymetothemcoo.health", "Durability"),
                Integer.toString(percent(payload.health(), payload.maxHealth())),
                percent, healthColor));
        rows.add(new Row(tr("hud.flymetothemcoo.status", "Status"), groundStatus(state), "",
                STATUS_COLOR));
        // Parking/slow-speed only: a compact default-key reminder that Space is now the brake and
        // Shift is the dedicated drift handbrake. At speed it would permanently widen the panel.
        if (state == null || !state.hasGroundTelemetry
                || Math.abs(state.groundTelemetry.speedMps(1f)) < 2.5f) {
            rows.add(new Row("", tr("hud.flymetothemcoo.ground.controls",
                    "Space brake · Shift drift"), "", STATUS_COLOR));
        }
        return rows;
    }

    /** Concise ground driving tags: REV / BRAKE / DRIFT / HANDBRAKE / LIGHTS. */
    static String groundStatus(ClientProxyState state) {
        if (state == null) {
            return tr("hud.flymetothemcoo.status.idle", "—");
        }
        StringBuilder status = new StringBuilder();
        appendStatus(status, state.groundReversing,
                tr("hud.flymetothemcoo.status.rev", "REV"));
        appendStatus(status, state.groundBraking,
                tr("hud.flymetothemcoo.status.brake", "BRAKE"));
        appendStatus(status, state.groundDrifting,
                tr("hud.flymetothemcoo.status.drift", "DRIFT"));
        appendStatus(status, state.groundHandbraking,
                tr("hud.flymetothemcoo.status.handbrake", "HANDBRAKE"));
        // P6-8 batch 14: below 20% durability the server drives both indicators as hazards.
        // Hazards replace the single-side arrow so the HUD never shows an ambiguous combination.
        if (state.groundHazard) {
            appendStatus(status, true, tr("hud.flymetothemcoo.status.hazard", "HAZARD"));
        } else {
            appendStatus(status, state.groundTurnLeft,
                    tr("hud.flymetothemcoo.status.turn_left", "◀"));
            appendStatus(status, state.groundTurnRight,
                    tr("hud.flymetothemcoo.status.turn_right", "▶"));
        }
        float launchCharge = state.groundTelemetry.launchCharge(1f);
        if (launchCharge > 0.05f) {
            String label = launchCharge >= 0.95f
                    ? tr("hud.flymetothemcoo.status.launch_ready", "LAUNCH READY")
                    : formatAlertText(
                            tr("hud.flymetothemcoo.status.launch", "LAUNCH %s%%"),
                            Math.round(launchCharge * 100f));
            appendStatus(status, true, label);
        }
        appendStatus(status, state.lightsOn(),
                tr("hud.flymetothemcoo.status.lights", "LIGHTS"));
        return status.length() == 0 ? tr("hud.flymetothemcoo.status.idle", "—") : status.toString();
    }

    private static void appendStatus(StringBuilder status, boolean active, String label) {
        if (!active || label == null || label.isBlank()) {
            return;
        }
        if (status.length() > 0) {
            status.append(' ');
        }
        status.append(label);
    }

    /**
     * Draws the top-centre warning banners for every active alert. Banners stack vertically so two
     * simultaneous alerts never overlap and never overflow the screen width, even at low
     * resolutions; the text is trimmed only when the window is narrower than the localised string.
     */
    private static void renderAlertBanners(GuiGraphicsExtractor extractor, Font font,
            VehicleNetworking.HudPayload payload, float pulse, int panelRows) {
        List<AlertKind> alerts = activeAlerts(payload.lowFuelAlert(), payload.lowHealthAlert());
        if (alerts.isEmpty()) {
            clearAlerts();
            return;
        }
        int fuelPercent = alertPercent(payload.fuel(), payload.maxFuel());
        int healthPercent = alertPercent(payload.health(), payload.maxHealth());
        if (display != null) {
            String fuel = payload.lowFuelAlert() ? alertText(AlertKind.LOW_FUEL, fuelPercent) : null;
            String health = payload.lowHealthAlert() ? alertText(AlertKind.LOW_HEALTH, healthPercent) : null;
            display.show(withoutIcon(fuel), withoutIcon(health), alertBannerTop(font, panelRows), pulse);
            showing = true;
            return;
        }
        int guiWidth = extractor.guiWidth();
        int maxBannerWidth = Math.max(2, guiWidth - MARGIN * 2);
        int bannerHeight = font.lineHeight + ALERT_BANNER_PADDING_Y * 2;
        int bannerTop = alertBannerTop(font, panelRows);
        for (int i = 0; i < alerts.size(); i++) {
            AlertKind kind = alerts.get(i);
            int percent = kind == AlertKind.LOW_FUEL ? fuelPercent : healthPercent;
            String text = alertText(kind, percent);
            int bannerWidth = Math.min(maxBannerWidth,
                    font.width(text) + ALERT_BANNER_PADDING_X * 2);
            int innerWidth = Math.max(1, bannerWidth - ALERT_BANNER_PADDING_X * 2);
            if (font.width(text) > innerWidth) {
                text = font.plainSubstrByWidth(text, innerWidth);
            }
            int bannerX = Math.max(MARGIN, (guiWidth - bannerWidth) / 2);
            int bannerY = bannerTop + i * (bannerHeight + ALERT_BANNER_GAP);
            int textX = bannerX + Math.max(0, (bannerWidth - font.width(text)) / 2);
            int textY = bannerY + Math.max(0, (bannerHeight - font.lineHeight) / 2);
            extractor.fill(bannerX, bannerY, bannerX + bannerWidth, bannerY + bannerHeight,
                    pulseTint(alertBorderColor(kind), pulse));
            extractor.fill(bannerX + 1, bannerY + 1, bannerX + bannerWidth - 1,
                    bannerY + bannerHeight - 1, alertBoxColor(kind));
            extractor.text(font, text, textX, textY, pulseTint(alertTextColor(kind), pulse));
        }
    }

    /**
     * Banners sit at the top centre. When the corner panel is pinned to a top corner it is moved
     * below the panel so the warning can never cover the values it is warning about.
     */
    private static int alertBannerTop(Font font, int panelRows) {
        if (ClientSettings.get().hudEnabled()) {
            VehicleHudState.Corner corner = VehicleHudState.corner();
            if (corner == VehicleHudState.Corner.TOP_LEFT
                    || corner == VehicleHudState.Corner.TOP_RIGHT) {
                return MARGIN + font.lineHeight * panelRows + 2 + PADDING * 2 + 4;
            }
        }
        return ALERT_BANNER_TOP;
    }

    private static String withoutIcon(String text) {
        return text != null && text.startsWith("⚠") ? text.substring(1).stripLeading() : text;
    }

    private static String alertText(AlertKind kind, int percent) {
        return switch (kind) {
            case LOW_FUEL -> formatAlertText(tr(LOW_FUEL_KEY, "⚠ Low Fuel (%s%%)"), percent);
            case LOW_HEALTH -> formatAlertText(tr(LOW_HEALTH_KEY,
                    "⚠ Low Durability (%s%%)"), percent);
        };
    }

    private static int alertBoxColor(AlertKind kind) {
        return kind == AlertKind.LOW_FUEL ? ALERT_FUEL_BOX_COLOR : ALERT_HEALTH_BOX_COLOR;
    }

    private static int alertBorderColor(AlertKind kind) {
        return kind == AlertKind.LOW_FUEL ? ALERT_FUEL_BORDER_COLOR : ALERT_HEALTH_BORDER_COLOR;
    }

    private static int alertTextColor(AlertKind kind) {
        return kind == AlertKind.LOW_FUEL ? ALERT_FUEL_TEXT_COLOR : ALERT_HEALTH_TEXT_COLOR;
    }

    /** Pure rule used by the render path and unit tests: which banners should stack, in order. */
    static List<AlertKind> activeAlerts(boolean lowFuel, boolean lowHealth) {
        if (!lowFuel && !lowHealth) {
            return List.of();
        }
        if (lowFuel && lowHealth) {
            return List.of(AlertKind.LOW_FUEL, AlertKind.LOW_HEALTH);
        }
        return List.of(lowFuel ? AlertKind.LOW_FUEL : AlertKind.LOW_HEALTH);
    }

    /** Substitutes the percent into a localised template ({@code %%} stays a literal percent). */
    static String formatAlertText(String template, int percent) {
        if (template == null || template.isBlank()) {
            return "";
        }
        try {
            return String.format(Locale.ROOT, template, percent);
        } catch (IllegalFormatException ignored) {
            return template;
        }
    }

    /** Clamped 0..100 percentage with a zero/negative maximum falling back to 0. */
    static int alertPercent(float value, float max) {
        return Math.round(ratio(value, max) * 100f);
    }

    /**
     * Soft 1.5 Hz breathing pulse in {@code [0.58, 1.0]}; never drops to fully transparent so the
     * warning stays readable at all times.
     */
    static float pulseAlpha(long nowMillis) {
        double phase = Math.floorMod(nowMillis, ALERT_PULSE_PERIOD_MILLIS)
                / (double) ALERT_PULSE_PERIOD_MILLIS;
        double wave = 0.5 - 0.5 * Math.cos(phase * Math.PI * 2.0);
        return ALERT_PULSE_MIN + (1f - ALERT_PULSE_MIN) * (float) wave;
    }

    /** Scales the RGB channels by {@code factor} while preserving the original alpha channel. */
    static int pulseTint(int argb, float factor) {
        float scale = Math.max(0f, Math.min(1f, factor));
        int alpha = (argb >>> 24) & 0xFF;
        int red = Math.round(((argb >>> 16) & 0xFF) * scale);
        int green = Math.round(((argb >>> 8) & 0xFF) * scale);
        int blue = Math.round((argb & 0xFF) * scale);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int percent(float value, float max) {
        return Math.round(ratio(value, max) * 100f);
    }

    private static float ratio(float value, float max) {
        return max <= 0f ? 0f : Math.max(0f, Math.min(1f, value / max));
    }

    private static String tr(String key, String fallback) {
        String value = Component.translatable(key).getString();
        return value == null || value.isBlank() || value.equals(key) ? fallback : value;
    }

    private record Row(String label, String value, String unit, int color) {
    }
}
