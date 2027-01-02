package dev.flymetothemcoo.adapter262.client.gui;

import dev.flymetothemcoo.adapter262.VehicleNetworking.HudPayload;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHud;
import dev.flymetothemcoo.adapter262.client.hud.VehicleHudState.Corner;
import dev.flymetothemcoo.adapter262.client.input.VehicleKeyBindings;
import dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry.ClientProxyState;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TypeRole;
import net.minecraft.locale.Language;

import static dev.flymetothemcoo.adapter262.client.gui.HudPlacement.WIDTH;
import static dev.flymetothemcoo.adapter262.client.hud.VehicleHud.alertPercent;
import static dev.hiore.theme.TypeRole.BODY;
import static dev.hiore.theme.TypeRole.HEADING;
import static dev.hiore.theme.TypeRole.TITLE;

/** Read-only dashboard. Each field owns only its last formatted value and measured glyphs. */
final class DrivingInstruments {
    static final float AIR_SPEED = 2.85f;
    static final float ROAD_SPEED = 2.5f;
    static final float FRACTION = .675f;
    static final float HEIGHT = 1.65f;
    static final float ROAD_MPS = 1.3f;
    private static final int WHITE = 0xfffcfdff, ICE = 0xffa3dfff, MUTED = 0xffdeedff;
    private static final int FUEL = 0xffffce72, HEALTH = 0xff7af1bd, WARNING = 0xffffa08a;
    private static final IconKey PUMP = svg("pump", "M4 21V4Q4 3 5 3H13Q14 3 14 4V21M2 21H16M4 10H14M14 12H16Q18 12 18 14V17Q18 19 20 19Q22 19 22 17V9L18 5M19 7V10H21");
    private static final IconKey SHIELD = svg("shield", "M12 2L21 6V12Q20 18 12 22Q4 18 3 12V6ZM8 12L11 15L16 9");
    private static final IconKey ALTITUDE = svg("height", "M6 7L12 2L18 7M12 3V16M3 20H21M4 11H6M18 11H20");
    private static final IconKey LIGHT = svg("light", "M11 6Q21 6 21 12Q21 18 11 18Q8 12 11 6M2 9L7 7M2 13L7 11M2 17L7 15");
    private static final IconKey RIGHT = svg("right", "M3 12H21M14 5L21 12L14 19");
    private static final IconKey LEFT = svg("left", "M21 12H3M10 5L3 12L10 19");
    private static final IconKey WARN = svg("warn", "M12 3L22 21H2ZM12 9V14M12 17V18");

    private final ComponentContext context;
    private final Rect2f scratch = new Rect2f();
    private final Field whole = new Field(TITLE), fraction = new Field(TITLE), unit = new Field(HEADING);
    private final Field secondary = new Field(TITLE), secondaryUnit = new Field(HEADING);
    private final Field fuel = new Field(HEADING), health = new Field(HEADING), percent = new Field(BODY);
    private final Field power = new Field(HEADING), left = new Field(HEADING), right = new Field(HEADING);
    private final Field vertical = new Field(HEADING), stall = new Field(HEADING);
    private final Field status = new Field(HEADING), hint = new Field(BODY);
    private HudPayload last;
    private Language language;
    private boolean car, rotor, aero, stalling, lights, turnLeft, turnRight, hazard;
    private int fuelValue, healthValue, fuelColor, healthColor, extraRows;
    private int previousSpeed = -1;
    private int previousFlags = -1;
    private int previousCharge = -1;
    private int brakeKey, driftKey;
    private int previousSecondary = Integer.MIN_VALUE;

    DrivingInstruments(ComponentContext context) {
        this.context = context;
    }

    static int speedTenths(float speed, boolean ground) {
        return Float.isFinite(speed) ? Math.max(0, Math.round(speed * (ground ? 36f : 10f))) : 0;
    }

    static String decimal(int tenths, boolean signed) {
        long magnitude = Math.abs((long) tenths);
        String sign = tenths < 0 ? "-" : signed && tenths > 0 ? "+" : "";
        return sign + magnitude / 10 + "." + magnitude % 10;
    }

    float update(HudPayload hud, ClientProxyState state) {
        boolean ground = !state.config.airplane();
        if (last != hud || language != Language.getInstance() || ground != car) {
            boolean reset = last == null || language != Language.getInstance() || ground != car;
            last = hud;
            car = ground;
            if (reset) {
                language = Language.getInstance();
                unit.set(car ? tr("unit.kmh", "km/h") : tr("unit.mps", "m/s"));
                secondaryUnit.set(car ? tr("unit.mps", "m/s") : tr("unit.meters", "m"));
                percent.set(tr("unit.percent", "%"));
                stall.set(tr("aero.stall", "STALL"));
                previousSpeed = previousFlags = previousCharge = -1;
                previousSecondary = Integer.MIN_VALUE;
            }
            int speed = speedTenths(hud.speed(), car);
            if (speed != previousSpeed) {
                whole.set(Integer.toString(speed / 10));
                fraction.set("." + speed % 10);
                previousSpeed = speed;
            }
            int value = car ? speedTenths(hud.speed(), false) : Math.round(hud.altitude());
            if (value != previousSecondary || reset) {
                secondary.set(car ? decimal(value, false) : Integer.toString(value));
                previousSecondary = value;
            }
            fuelValue = hud.maxFuel() > 0 ? alertPercent(hud.fuel(), hud.maxFuel()) : -1;
            healthValue = alertPercent(hud.health(), hud.maxHealth());
            fuel.set(fuelValue < 0 ? "—" : Integer.toString(fuelValue));
            health.set(Integer.toString(healthValue));
            fuelColor = hud.lowFuelAlert() ? WARNING : FUEL;
            healthColor = hud.lowHealthAlert() ? WARNING : HEALTH;
            if (car) updateGround(state);
            else updateAir(hud, state);
        }
        return 56 + 21 * extraRows + (rotor ? 17 : 0);
    }

    private void updateAir(HudPayload hud, ClientProxyState state) {
        var r = state.liveRotor();
        var a = state.liveAeroFlightStatus();
        rotor = r != null;
        aero = !rotor && a != null;
        stalling = aero && VehicleHud.stallWarning(a.stalling(), a.stallFactor());
        extraRows = 1;
        if (rotor) {
            power.set(tr("collective", "Collective") + " " + alertPercent(r.collective(), 1) + "%");
            right.set(tr("rotor_rpm", "Rotor RPM") + " " + alertPercent(r.rotorRpm(), 1) + "%");
            left.set(tr("rotor_load", "Load") + " " + alertPercent(r.engineLoad(), 1) + "%");
            int vy = Float.isFinite(state.vy) ? Math.round(state.vy * 200f) : 0;
            vertical.set(tr("vertical_speed", "V/S") + " " + decimal(vy, true) + " " + tr("unit.mps", "m/s"));
        } else {
            power.set(tr("throttle", "Throttle") + " " + alertPercent(hud.throttle(), 1) + "%");
            if (aero) {
                left.set(tr("aoa", "AoA") + " " + VehicleHud.aoaText(a.aoaDeg()) + tr("unit.degrees", "°"));
                String label = tr("load_factor", "G"), g = tr("unit.g", "G");
                right.set((label.equals(g) ? "" : label + " ") + VehicleHud.loadFactorText(a.loadFactorG()) + " " + g);
            }
        }
    }

    private void updateGround(ClientProxyState state) {
        rotor = aero = stalling = false;
        lights = state.lightsOn();
        hazard = state.groundHazard;
        turnLeft = !hazard && state.groundTurnLeft;
        turnRight = !hazard && state.groundTurnRight;
        boolean slow = !state.hasGroundTelemetry || Math.abs(state.groundTelemetry.speedMps(1f)) < 2.5f;
        int flags = (state.groundReversing ? 1 : 0) | (state.groundBraking ? 2 : 0)
                | (state.groundDrifting ? 4 : 0) | (state.groundHandbraking ? 8 : 0) | (hazard ? 16 : 0);
        if (flags != previousFlags) {
            StringBuilder tags = new StringBuilder();
            if (state.groundReversing) tags.append(tr("status.rev", "REV")).append("  ");
            if (state.groundBraking) tags.append(tr("status.brake", "BRAKE")).append("  ");
            if (state.groundDrifting) tags.append(tr("status.drift", "DRIFT")).append("  ");
            if (state.groundHandbraking) tags.append(tr("status.handbrake", "HANDBRAKE")).append("  ");
            if (hazard) tags.append(tr("status.hazard", "HAZARD"));
            status.set(tags.toString().stripTrailing());
            previousFlags = flags;
        }
        float charge = state.groundTelemetry.launchCharge(1);
        int level = charge >= .95f ? 100 : charge > .05f ? Math.round(charge * 100) : slow ? 0 : -1;
        int brake = VehicleKeyBindings.boundKeyCode(VehicleKeyBindings.THROTTLE_UP_KEY);
        int drift = VehicleKeyBindings.boundKeyCode(VehicleKeyBindings.THROTTLE_DOWN_KEY);
        if (level != previousCharge || (level == 0 && (brake != brakeKey || drift != driftKey))) {
            brakeKey = brake;
            driftKey = drift;
            if (level == 100) hint.set(tr("status.launch_ready", "LAUNCH READY"));
            else if (level > 0) hint.set(VehicleHud.formatAlertText(tr("status.launch", "LAUNCH %s%%"), level));
            else if (slow) {
                hint.set(GarageTexts.tr("hud.flymetothemcoo.ground.bindings", "%s brake · %s drift",
                        VehicleKeyBindings.THROTTLE_UP_KEY.getTranslatedKeyMessage().getString(),
                        VehicleKeyBindings.THROTTLE_DOWN_KEY.getTranslatedKeyMessage().getString()));
            }
            previousCharge = level;
        }
        extraRows = (flags != 0 ? 1 : 0) + (level >= 0 ? 1 : 0);
    }

    private static String tr(String suffix, String fallback) {
        return GarageTexts.tr("hud.flymetothemcoo." + suffix, fallback);
    }

    void draw(IRenderContext ctx, Corner corner) {
        boolean bottom = corner == Corner.BOTTOM_LEFT || corner == Corner.BOTTOM_RIGHT;
        float dy = car && bottom ? extraRows * 21 : 0;
        float scale = car ? ROAD_SPEED : AIR_SPEED;
        float available = 106 - unit.width() - 4;
        scale = Math.min(scale, available / Math.max(1, whole.width() + fraction.width() * FRACTION));
        float end = whole.draw(ctx, 0, 15 + dy, scale, WHITE);
        end += fraction.draw(ctx, end, 15 + dy + 1.52f * scale, scale * FRACTION, WHITE);
        unit.draw(ctx, end + 4, 10.2f + dy + 4.82f * scale, 1, MUTED);

        float y = 45 + dy;
        if (car) {
            float icons = (lights ? 19 : 0) + (turnLeft ? 19 : 0) + (turnRight ? 19 : 0);
            secondary(ctx, 1, y, 109 - icons, ROAD_MPS);
            float x = 110 - icons;
            if (lights) {
                icon(ctx, LIGHT, x, y, 15, ICE);
                x += 19;
            }
            if (turnLeft) {
                icon(ctx, LEFT, x, y, 15, HEALTH);
                x += 19;
            }
            if (turnRight) icon(ctx, RIGHT, x, y, 15, HEALTH);
            float row = bottom ? 7 : 69;
            if (previousFlags != 0) {
                if (hazard) icon(ctx, WARN, 0, row, 14, FUEL);
                status.fit(ctx, hazard ? 17 : 0, row, WIDTH, hazard ? FUEL : WHITE, false);
                row += 21;
            }
            if (previousCharge >= 0) hint.fit(ctx, 0, row, WIDTH, previousCharge == 0 ? MUTED : HEALTH, false);
        } else {
            icon(ctx, ALTITUDE, 0, y, 15, ICE);
            secondary(ctx, 21, y, stalling ? 66 : 109, HEIGHT);
            if (stalling) {
                icon(ctx, WARN, 69, y, 13, FUEL);
                stall.fit(ctx, 85, y, 112, FUEL, false);
            }
            if (rotor) {
                power.fit(ctx, 0, 69, 81, WHITE, false);
                right.fit(ctx, 87, 69, WIDTH, WHITE, true);
                left.fit(ctx, 0, 86, 67, WHITE, false);
                vertical.fit(ctx, 72, 86, WIDTH, ICE, true);
            } else if (aero) {
                power.fit(ctx, 0, 69, 51, WHITE, false);
                left.fit(ctx, 56, 69, 116, stalling ? FUEL : WHITE, false);
                right.fit(ctx, 121, 69, WIDTH, WHITE, true);
            } else {
                power.fit(ctx, 0, 69, WIDTH, WHITE, false);
            }
        }
        dial(ctx, 14 + dy, PUMP, fuel, fuelValue, fuelColor);
        dial(ctx, 45 + dy, SHIELD, health, healthValue, healthColor);
    }

    private void secondary(IRenderContext ctx, float x, float y, float edge, float desired) {
        float scale = Math.min(desired, (edge - x - 3 - secondaryUnit.width()) / Math.max(1, secondary.width()));
        float w = secondary.draw(ctx, x, y, scale, WHITE);
        secondaryUnit.draw(ctx, x + w + 3, y + 4.82f * scale - 4.8f, 1, MUTED);
    }

    private void dial(IRenderContext ctx, float y, IconKey key, Field value, int level, int color) {
        float x = WIDTH - 45;
        ctx.submitArc(x, y + .55f, 10.2f, 133, 274, 0x5f071221, 4.7f, true);
        ctx.submitArc(x, y, 10.2f, 133, 274, 0xa6071221, 3.1f, true);
        ctx.submitArc(x, y, 10.2f, 133, 274, 0x83cfdbed, 1.65f, true);
        if (level > 0) ctx.submitArc(x, y, 10.2f, 133, 274 * level / 100f, color, 1.95f, true);
        icon(ctx, key, x - 5.75f, y + .15f, 11.5f, WHITE);
        float edge = WIDTH;
        if (level >= 0) {
            edge -= percent.width() * 1.08f;
            percent.draw(ctx, edge, y + 1, 1.08f, MUTED);
        }
        float scale = Math.min(1.18f, (edge - x - 13) / Math.max(1, value.width()));
        value.draw(ctx, edge - value.width() * scale - .6f, y, scale, WHITE);
    }

    private static IconKey svg(String name, String path) {
        IconKey key = IconKey.of("flymetothemcoo:svg/hud_" + name);
        IconRegistry.registerSvg(key, """
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
                     stroke-linecap="round" stroke-linejoin="round"><path d="%s"/></svg>
                """.formatted(path));
        return key;
    }

    private void icon(IRenderContext ctx, IconKey key, float x, float cy, float size, int color) {
        var svg = IconRegistry.getSvg(key);
        float y = cy - size / 2;
        ctx.submitSvg(svg, scratch.set(x, y + 1, size, size), 0xb007121e);
        ctx.submitSvg(svg, scratch.set(x, y, size, size), color);
    }

    private final class Field {
        private final TypeRole role;
        private LiteralText text;
        private TextMetrics metrics;

        Field(TypeRole role) {
            this.role = role;
        }

        void set(String value) {
            if (text != null && text.text().equals(value)) return;
            text = new LiteralText(value);
            metrics = context.textMeasurer().measure(text, role, 0);
        }

        float width() {
            return metrics.width();
        }

        void fit(IRenderContext ctx, float x, float y, float end, int color, boolean alignRight) {
            float scale = Math.min(1, (end - x) / Math.max(1, width()));
            draw(ctx, alignRight ? end - width() * scale : x, y, scale, color);
        }

        float draw(IRenderContext ctx, float x, float cy, float size, int color) {
            float top = cy - size * (metrics.inkTop() + metrics.inkHeight() * .5f);
            ctx.pushTransform(x, top, size);
            try {
                ctx.submitTextArgb(text, 0, 0, role, color, OreTokens.HUD_TEXT);
            } finally {
                ctx.popTransform();
            }
            return width() * size;
        }
    }
}
