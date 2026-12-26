package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.net.VehicleViews.TuningStockView;
import java.util.Locale;

/**
 * Converts the eight persisted tuning axes into the real physical value shown next to a slider.
 *
 * <p>The formulas mirror {@link GroundTuningMath} and {@link AirTuningMath} exactly, so the number
 * a player reads is the effective value the server will apply: no invented units, no "stock"
 * placeholder. Formatting is allocation-light and only runs on a slider change or a snapshot
 * rebuild, never per rendered frame.</p>
 */
public final class TuningReadouts {
    private TuningReadouts() {
    }

    /** Ground axes 0..4; {@code value} is the clamped {@code [-1, 1]} offset. */
    public static String groundAxis(TuningStockView stock, int axis, float value) {
        if (stock == null || stock.isEmpty()) {
            return "--";
        }
        float v = finiteOrZero(value);
        return switch (axis) {
            case 0 -> format("%.1f m/s",
                    clamp(stock.maxForwardSpeedMps() * (1f + 0.22f * v), 1f, 80f));
            case 1 -> format("%.2f G", clamp(stock.gripG() * (1f - 0.30f * v), 0.05f, 1f));
            case 2 -> format("%.1f m/s\u00B2",
                    clamp(stock.brakingMps2() * (1f - 0.22f * v), 0.5f, 60f));
            case 3 -> format("%.0f%%",
                    clamp(stock.suspensionStiffness() * (1f + 0.40f * v), 0.05f, 1f) * 100f);
            case 4 -> format("%.0f\u00B0/s",
                    clamp(stock.turnRateMaxDegPerSec() * (1f + 0.22f * v), 5f, 360f));
            default -> "--";
        };
    }

    /**
     * Air axes 0..4 for a normalized flight profile. Unknown profiles use the fixed-wing mapping,
     * matching {@link AirTuningMath}'s fallback branch.
     */
    public static String airAxis(String flightProfile, TuningStockView stock, int axis,
                                 float value) {
        if (stock == null || stock.isEmpty()) {
            return "--";
        }
        float v = finiteOrZero(value);
        String profile = AirPhysicsSolver.normalizeFlightProfile(flightProfile);
        if (VehicleDefinition.FLIGHT_PROFILE_SPACESHIP.equals(profile)) {
            return spaceshipAxis(stock, axis, v);
        }
        if (VehicleDefinition.FLIGHT_PROFILE_HELICOPTER.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_ROTORCRAFT.equals(profile)
                || VehicleDefinition.FLIGHT_PROFILE_QUADCOPTER.equals(profile)) {
            return rotorAxis(stock, axis, v);
        }
        return wingAxis(stock, axis, v);
    }

    private static String wingAxis(TuningStockView stock, int axis, float v) {
        return switch (axis) {
            case 0 -> format("%.1f m/s",
                    clamp(stock.maxForwardSpeedMps() * (1f + 0.18f * v), 0.5f, 500f));
            case 1 -> format("%.0f\u00B0/s",
                    clamp(stock.turnRateMaxDegPerSec() * (1f + 0.30f * v), 0f, 90f));
            case 2 -> format("%.0f\u00B0/s",
                    clamp(stock.brakingMps2() * (1f + 0.18f * v), 0.05f, 45f));
            case 3 -> format("%.2f",
                    clamp(stock.suspensionStiffness() * (1f + 0.06f * v), 0.80f, 0.998f));
            case 4 -> format("%.0f%%", clamp(1f + 0.25f * v, 0f, 2f) * 100f);
            default -> "--";
        };
    }

    private static String rotorAxis(TuningStockView stock, int axis, float v) {
        return switch (axis) {
            case 0 -> format("%.1f m/s",
                    clamp(stock.maxForwardSpeedMps() * (1f + 0.25f * v), 0.5f, 16f));
            case 1 -> format("%.2f",
                    clamp(stock.auxiliary() * (1f + 0.30f * v), 0.1f, 4f));
            case 2 -> format("%.0f%%",
                    clamp(stock.brakingMps2() * (1f + 0.30f * v), 0f, 1f) * 100f);
            case 3 -> format("%.0f\u00B0/s",
                    clamp(stock.turnRateMaxDegPerSec() * (1f + 0.22f * v), 0.05f, 45f));
            case 4 -> format("%.0f%%", clamp(1f + 0.25f * v, 0f, 2f) * 100f);
            default -> "--";
        };
    }

    private static String spaceshipAxis(TuningStockView stock, int axis, float v) {
        return switch (axis) {
            case 0 -> format("%.1f m/s",
                    clamp(stock.maxForwardSpeedMps() * (1f + 0.18f * v), 0.5f, 55f));
            case 1 -> format("%.0f\u00B0/s",
                    clamp(stock.turnRateMaxDegPerSec() * (1f + 0.22f * v), 0.05f, 45f));
            case 2 -> format("%.1f m/s\u00B2",
                    clamp(stock.brakingMps2() * (1f + 0.30f * v), 1f, 100f));
            case 3 -> format("%.1f m/s",
                    clamp(stock.auxiliary() * (1f + 0.25f * v), 0.5f, 30f));
            case 4 -> format("%.0f%%", clamp(1f + 0.25f * v, 0f, 2f) * 100f);
            default -> "--";
        };
    }

    // ------------------------------------------------------------ advanced units

    /** Baseline front/rear tire pressure shown at stock, in PSI. */
    public static final float STOCK_TIRE_PRESSURE_PSI = 32.0f;
    /** Baseline camber at stock, in degrees. */
    public static final float STOCK_CAMBER_DEGREES = -1.0f;
    /** Baseline anti-roll bar stiffness shown at stock. */
    public static final float STOCK_ARB_STIFFNESS = 33.0f;
    /** Baseline spring rate shown at stock, in N/mm. */
    public static final float STOCK_SPRING_RATE_N_PER_MM = 70.0f;
    /** Baseline damper rate shown at stock, in kN·s/m. */
    public static final float STOCK_DAMPING_KN_S_PER_M = 4.5f;

    /** Maps a normalized tire-pressure axis to the displayed PSI (24..40, baseline 32). */
    public static float tirePressurePsi(float axis) {
        return STOCK_TIRE_PRESSURE_PSI + 8f * clamp(axis, -1f, 1f);
    }

    /**
     * Maps a normalized camber axis to degrees: {@code -5°..+1°} with the stock {@code -1°}.
     * Negative half-travel is wider so the realistic negative-camber range fits.
     */
    public static float camberDegrees(float axis) {
        float v = clamp(axis, -1f, 1f);
        return v >= 0f ? STOCK_CAMBER_DEGREES + 2f * v
                : STOCK_CAMBER_DEGREES + 4f * v;
    }

    /** Maps a normalized toe axis to degrees ({@code -1°..+1°}, baseline {@code 0°}). */
    public static float toeDegrees(float axis) {
        return clamp(axis, -1f, 1f);
    }

    /** Maps a normalized anti-roll-bar axis to its displayed stiffness (1..65). */
    public static float arbStiffness(float axis) {
        return STOCK_ARB_STIFFNESS + 32f * clamp(axis, -1f, 1f);
    }

    /** Maps a normalized spring axis to N/mm (20..120). */
    public static float springRateNPerMm(float axis) {
        return STOCK_SPRING_RATE_N_PER_MM + 50f * clamp(axis, -1f, 1f);
    }

    /** Maps a normalized damper axis to kN·s/m (1..8). */
    public static float dampingKnSPerM(float axis) {
        return STOCK_DAMPING_KN_S_PER_M + 3.5f * clamp(axis, -1f, 1f);
    }

    /** Maps a non-negative downforce axis to a display-only kgf figure at 30 m/s. */
    public static float downforceKgf(float axis) {
        return Math.max(0f, clamp(axis, -1f, 1f)) * 120f;
    }

    /** Maps a normalized brake-bias axis to the front axle share percentage (40..70). */
    public static float brakeFrontPercent(float axis) {
        return 55f + 15f * clamp(axis, -1f, 1f);
    }

    /** Maps a normalized brake-pressure axis to the displayed percentage (65..135). */
    public static float brakePressurePercent(float axis) {
        return 100f + 35f * clamp(axis, -1f, 1f);
    }

    /** Maps a non-negative LSD-preload axis to the displayed percentage (0..100). */
    public static float lsdPreloadPercent(float axis) {
        return Math.max(0f, clamp(axis, -1f, 1f)) * 100f;
    }

    // ----------------------------------------------------- fixed-wing advanced units

    /**
     * Fixed-wing advanced axes {@code 0..11}; {@code value} is the clamped {@code [-1, 1]}
     * offset. The physical value is computed by applying only that one axis on top of the
     * supplied stock aero config, so the number a player reads is exactly what the server will
     * apply. Formatting is deliberately concise because the readout sits next to the slider.
     *
     * @param baseAero  pack stock fixed-wing aero config; {@code null} returns {@code "--"}
     * @param axisIndex advanced axis index {@code 0..11}
     * @param value     normalized slider value
     * @return the formatted physical readout, or {@code "--"} for an unknown axis
     */
    public static String airAdvancedAxis(FixedWingAeroConfig baseAero, int axisIndex, float value) {
        if (baseAero == null || axisIndex < 0 || axisIndex >= AirAdvancedAxes.AXIS_COUNT) {
            return "--";
        }
        float v = clamp(finiteOrZero(value), -1f, 1f);
        FixedWingAeroConfig tuned = AirTuningMath.tuneWingAeroAdvanced(baseAero,
                AirAdvancedAxes.STOCK.withAxis(axisIndex, v));
        if (tuned == null) {
            return "--";
        }
        return switch (axisIndex) {
            case 0 -> format("%.0f%%", tuned.invertedLiftRatio() * 100f);
            case 1 -> format("%.1fG", tuned.maxLiftG());
            case 2 -> format("%.0f%%", tuned.knifeEdgeLift() * 100f);
            case 3 -> format("%.1f m/s", tuned.cornerSpeed());
            case 4 -> format("%.0f%%", tuned.highSpeedAuthority() * 100f);
            case 5 -> format("%.0f%%", tuned.rollResponse() * 100f);
            case 6 -> format("%.0f%%", tuned.pitchResponse() * 100f);
            case 7 -> format("%.0f%%", tuned.yawResponse() * 100f);
            case 8 -> format("%.0f%%", tuned.assistAutoLevel() * 100f);
            case 9 -> format("%.0f%%", tuned.assistCoordTurn() * 100f);
            case 10 -> format("%.0f%%", tuned.assistAutoTrim() * 100f);
            case 11 -> format("%.0f%%", tuned.assistAoaCushion() * 100f);
            default -> "--";
        };
    }

    /**
     * Convenience overload for GUI clients that only have the synced stock view: a representative
     * fixed-wing aero config is inferred from the same physical values the server exposes, so the
     * readouts stay correct without the full {@code VehicleDefinition}.
     *
     * @param stock     synced stock physical baseline; {@code null} or empty returns {@code "--"}
     * @param axisIndex advanced axis index {@code 0..11}
     * @param value     normalized slider value
     * @return the formatted physical readout, or {@code "--"} when no baseline is available
     */
    public static String airAdvancedAxis(TuningStockView stock, int axisIndex, float value) {
        if (stock == null || stock.isEmpty()) {
            return "--";
        }
        return airAdvancedAxis(
                TuningTelemetrySimulator.inferFixedWingAeroFromStock(stock), axisIndex, value);
    }

    private static String format(String pattern, float value) {
        return String.format(Locale.ROOT, pattern, value);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
