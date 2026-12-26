package dev.flymetothemcoo.core.physics;

import dev.flymetothemcoo.core.VehicleType;
import java.util.List;
import java.util.Locale;

/**
 * Built-in tuning presets for the tuning workshop (Phase 7A / FR-16).
 *
 * <p>Presets are presentation-safe pure data: the GUI can list them without a server round-trip,
 * and applying one still goes through the authoritative validation/clamping pipeline like any
 * hand-edited value. Every numeric axis is inside the global {@code [-1, 1]} spectrum; the two
 * one-sided advanced axes ({@code downforce*} and {@code lsdPreload}) stay inside {@code [0, 1]}.</p>
 *
 * <p>Ground presets tune both the legacy eight axes and the advanced {@link GroundTuningAxes}
 * module axes. Fixed-wing presets additionally carry the twelve {@link AirAdvancedAxes} in slots
 * {@code 0..11} of the same carrier; rotorcraft and spaceship presets keep every advanced slot at
 * {@link GroundTuningAxes#STOCK} because those modules are fixed-wing only. The legacy five axes
 * are reused by {@link AirTuningMath} for the airborne handling envelope.</p>
 */
public final class OfficialTuningPresets {
    /** Stable descriptor shown by the tuning GUI. */
    public record TuningPreset(
            String id,
            String nameKey,
            String fallbackName,
            String descKey,
            String fallbackDesc,
            VehicleTuning tuning) {
    }

    /** Maximum number of official/pack presets exposed by one workshop list. */
    public static final int MAX_PRESETS = 4;

    private static final List<TuningPreset> GROUND = List.of(
            preset("track_grip", "赛道抓地", "高机械抓地与强支撑，弯道稳健不甩尾",
                    tune(-0.15f, -0.75f, -0.25f, 0.65f, -0.10f, 0f, 0.55f, 0.45f,
                            new GroundTuningAxes(
                                    0.15f, 0.10f, -0.10f, -0.30f, -0.35f, 0.05f, 0.10f,
                                    0.60f, 0.40f, 0.60f, 0.50f, 0.45f, 0.40f,
                                    0.50f, 0.45f, -0.30f, 0.60f, 0.70f,
                                    -0.25f, 0.45f, 0.55f))),
            preset("drift_spec", "漂移甩尾", "后轴松滑偏后手刹，轻松起漂持续横滑",
                    tune(-0.05f, 0.85f, 0.55f, -0.10f, 0.35f, 0.50f, 0.85f, 0.30f,
                            new GroundTuningAxes(
                                    0.20f, 0.05f, 0.15f, -0.35f, -0.10f, 0.30f, -0.20f,
                                    0.15f, 0.55f, 0.25f, 0.15f, 0.20f, 0.15f,
                                    0.15f, 0.10f, -0.20f, 0.05f, 0.10f,
                                    0.45f, 0.55f, 0.80f))),
            preset("offroad", "越野软悬", "柔韧长行程悬架与强低扭，起伏路面更稳",
                    tune(-0.35f, -0.20f, -0.10f, -0.85f, 0.20f, 0.10f, 0.30f, 0.40f,
                            new GroundTuningAxes(
                                    -0.35f, -0.35f, 0.80f, 0f, 0f, 0.05f, 0.05f,
                                    -0.50f, -0.55f, -0.80f, -0.80f, -0.60f, -0.60f,
                                    -0.45f, -0.45f, 0.85f, 0f, 0f,
                                    -0.10f, 0.10f, 0.35f))),
            preset("highway_cruise", "高速巡航", "长终传高极速与沉稳转向，长途巡航省心",
                    tune(0.70f, -0.20f, -0.10f, 0.10f, -0.55f, 0f, 0.20f, 0.30f,
                            new GroundTuningAxes(
                                    0.20f, 0.20f, -0.25f, -0.10f, -0.10f, 0f, 0f,
                                    0.15f, 0.10f, 0.05f, 0.05f, 0.30f, 0.30f,
                                    0.35f, 0.35f, -0.10f, 0.20f, 0.25f,
                                    -0.10f, 0.20f, 0.20f))));

    private static final List<TuningPreset> AIR_WING = List.of(
            preset("air_cruise", "平稳巡航", "高阻尼稳态飞控，长途巡航更省油",
                    airWingTune(0.30f, -0.40f, -0.10f, 0.45f, -0.40f,
                            new AirAdvancedAxes(0.40f, 0.55f, -0.10f, 0.15f, -0.20f,
                                    -0.25f, -0.25f, -0.15f, 0.75f, 0.65f, 0.80f, 0.60f))),
            preset("air_aerobatic", "特技机动", "高滚转敏捷与快油门响应，适合翻滚拉烟",
                    airWingTune(-0.10f, 0.80f, 0.25f, -0.20f, 0.60f,
                            new AirAdvancedAxes(-0.85f, -0.45f, 0.80f, -0.25f, 0.50f,
                                    0.75f, 0.70f, 0.65f, -0.85f, -0.50f, -0.40f, -0.75f))),
            preset("air_stol", "短距起降", "偏高升力与强俯仰刹车，短跑道轻松起落",
                    airWingTune(-0.70f, -0.15f, 0.70f, 0.30f, 0.20f,
                            new AirAdvancedAxes(0.70f, 0.40f, 0.10f, -0.65f, -0.10f,
                                    0.15f, 0.35f, 0.40f, 0.35f, 0.40f, 0.35f, 0.50f))),
            preset("air_racer", "高速竞速", "极速倾向与全功率响应，冲刺表现拉满",
                    airWingTune(0.75f, 0.15f, 0.10f, -0.30f, 0.70f,
                            new AirAdvancedAxes(-0.10f, 0.20f, 0.15f, 0.75f, 0.65f,
                                    0.55f, 0.40f, 0.20f, -0.35f, 0.20f, 0.10f, -0.30f))));

    private static final List<TuningPreset> AIR_ROTOR = List.of(
            preset("rotor_hover", "稳态悬停", "高偏航阻尼与柔和倾转，悬停降落更稳",
                    airTune(0f, -0.55f, 0f, 0.55f, -0.35f)),
            preset("rotor_agile", "灵活机动", "高倾转敏捷与强横移制动，低空穿梭轻快",
                    airTune(0f, 0.75f, 0.65f, -0.20f, 0.30f)),
            preset("rotor_climb", "高速爬升", "强化垂直爬升与动力输出，快速拉升高度",
                    airTune(0.80f, -0.15f, 0f, 0.10f, 0.60f)));

    private static final List<TuningPreset> AIR_SPACESHIP = List.of(
            preset("ship_cruise", "星际巡航", "极速优先与平稳姿态，长距航行更节能",
                    airTune(0.65f, -0.35f, 0f, 0.25f, -0.40f)),
            preset("ship_agile", "敏捷格斗", "高三轴敏捷与强横移反推，机动转向犀利",
                    airTune(-0.15f, 0.80f, 0.45f, 0.70f, 0.20f)),
            preset("ship_sprint", "爆发冲刺", "全功率加速响应，快速拉满前向推进",
                    airTune(0.20f, 0.10f, 0f, 0f, 0.85f)));

    private OfficialTuningPresets() {
    }

    /**
     * Returns the immutable official preset list for one vehicle type/profile.
     *
     * @param type          vehicle type; {@code null} behaves like {@link VehicleType#AIR}
     * @param flightProfile pack flight profile; rotorcraft and spaceship profiles select their
     *                      dedicated sets, every other AIR profile uses the fixed-wing set
     */
    public static List<TuningPreset> forVehicle(VehicleType type, String flightProfile) {
        if (type == VehicleType.GROUND) {
            return GROUND;
        }
        String profile = flightProfile == null ? ""
                : flightProfile.trim().toUpperCase(Locale.ROOT);
        if ("HELICOPTER".equals(profile) || "ROTORCRAFT".equals(profile)
                || "QUADCOPTER".equals(profile) || "QUADROCOPTER".equals(profile)
                || "GYRODYNE".equals(profile)) {
            return AIR_ROTOR;
        }
        if ("SPACESHIP".equals(profile)) {
            return AIR_SPACESHIP;
        }
        return AIR_WING;
    }

    private static TuningPreset preset(String id, String fallbackName, String fallbackDesc,
                                       VehicleTuning tuning) {
        return new TuningPreset(id, "flymetothemcoo.preset.tuning." + id, fallbackName,
                "flymetothemcoo.preset.tuning." + id + ".desc", fallbackDesc, tuning);
    }

    private static VehicleTuning airTune(float gearRatio, float driftBalance, float brakeBias,
                                         float suspension, float steeringRatio) {
        return new VehicleTuning(gearRatio, driftBalance, brakeBias, suspension, steeringRatio,
                0f, 0f, 0f, "");
    }

    private static VehicleTuning airWingTune(float gearRatio, float driftBalance, float brakeBias,
                                             float suspension, float steeringRatio,
                                             AirAdvancedAxes advanced) {
        return new VehicleTuning(gearRatio, driftBalance, brakeBias, suspension, steeringRatio,
                0f, 0f, 0f, "", advanced.toGroundAxes());
    }

    private static VehicleTuning tune(float gearRatio, float driftBalance, float brakeBias,
                                      float suspension, float steeringRatio, float diffSplit,
                                      float diffAccel, float diffCoast,
                                      GroundTuningAxes advanced) {
        return new VehicleTuning(gearRatio, driftBalance, brakeBias, suspension, steeringRatio,
                diffSplit, diffAccel, diffCoast, "", advanced);
    }
}
