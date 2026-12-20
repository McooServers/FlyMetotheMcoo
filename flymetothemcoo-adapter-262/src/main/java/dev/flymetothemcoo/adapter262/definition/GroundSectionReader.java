package dev.flymetothemcoo.adapter262.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.finiteFloat;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.number;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optBool;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.optString;
import static dev.flymetothemcoo.adapter262.definition.DefinitionJsonSupport.requireArray;

/**
 * Parses the optional {@code ground} section ({@code VEHICLE_PACK_SPEC.md} §9.3).
 *
 * <p>Every field is optional and falls back to the selected profile template, so a pack may only
 * declare {@code {"profile": "OFFROAD"}} or override a single value. Missing sections keep the
 * historical behaviour: {@code GROUND} vehicles get {@code STREET} defaults, {@code AIR} vehicles
 * stay {@code null}. Invalid names or numbers raise a structured {@code GROUND_INVALID} error so
 * the pack loader can isolate and skip exactly one package.</p>
 */
final class GroundSectionReader {
    private static final Set<String> KNOWN_KEYS = Set.of(
            "profile", "step_height", "max_forward_speed", "max_reverse_speed", "acceleration",
            "braking", "engine_braking", "handbrake_decel", "turn_rate_max",
            "turn_rate_high_speed_factor", "steering_smoothing", "grip", "drift_grip",
            "drift_yaw_gain", "surface_friction_sensitivity", "suspension_travel",
            "suspension_stiffness", "suspension_damping",
            "body_pitch_factor", "body_roll_factor", "mass_kg", "rolling_resistance",
            "drag_coefficient", "steering_deadzone", "climb_speed", "wheel_radius", "wheelbase",
            "track_width", "max_pitch_deg", "max_roll_deg", "wheel_positions", "body_length",
            "launch_control_enabled", "launch_charge_seconds", "launch_speed_ratio", "tire_type",
            "tuning_bounds", "drivetrain");

    private GroundSectionReader() {
    }

    static GroundPhysicsConfig read(JsonObject root, VehicleType type,
                                    DefinitionJsonSupport.UnknownKeys unknownKeys) {
        JsonElement element = root.get("ground");
        if (element == null || element.isJsonNull()) {
            return type == VehicleType.GROUND
                    ? GroundPhysicsConfig.defaultsFor(GroundProfile.STREET) : null;
        }
        JsonObject ground = DefinitionJsonSupport.requireObject(element, "ground");
        for (String key : ground.keySet()) {
            if (!KNOWN_KEYS.contains(key)) {
                unknownKeys.add("ground." + key);
            }
        }
        GroundProfile profile = GroundProfile.parse(optString(ground, "profile", "STREET"));
        GroundPhysicsConfig defaults = GroundPhysicsConfig.defaultsFor(profile);
        try {
            List<GroundPhysicsConfig.WheelPosition> wheels = ground.has("wheel_positions")
                    ? readWheelPositions(ground.get("wheel_positions"))
                    : defaults.wheelPositions();
            return new GroundPhysicsConfig(profile,
                    finiteFloat(ground, "step_height", defaults.stepHeight(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "max_forward_speed", defaults.maxForwardSpeed(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "max_reverse_speed", defaults.maxReverseSpeed(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "acceleration", defaults.acceleration(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "braking", defaults.braking(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "engine_braking", defaults.engineBraking(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "handbrake_decel", defaults.handbrakeDecel(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "turn_rate_max", defaults.turnRateMax(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "turn_rate_high_speed_factor",
                            defaults.turnRateHighSpeedFactor(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "steering_smoothing", defaults.steeringSmoothing(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "grip", defaults.grip(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "drift_grip", defaults.driftGrip(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "drift_yaw_gain", defaults.driftYawGain(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "surface_friction_sensitivity",
                            defaults.surfaceFrictionSensitivity(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "suspension_travel", defaults.suspensionTravel(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "suspension_stiffness", defaults.suspensionStiffness(),
                            true, "GROUND_INVALID"),
                    finiteFloat(ground, "suspension_damping", defaults.suspensionDamping(),
                            true, "GROUND_INVALID"),
                    finiteFloat(ground, "body_pitch_factor", defaults.bodyPitchFactor(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "body_roll_factor", defaults.bodyRollFactor(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "mass_kg", defaults.massKg(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "rolling_resistance", defaults.rollingResistance(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "drag_coefficient", defaults.dragCoefficient(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "steering_deadzone", defaults.steeringDeadzone(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "climb_speed", defaults.climbSpeed(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "wheel_radius", defaults.wheelRadius(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "wheelbase", defaults.wheelbase(), true, "GROUND_INVALID"),
                    finiteFloat(ground, "track_width", defaults.trackWidth(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "max_pitch_deg", defaults.maxPitchDeg(), true,
                            "GROUND_INVALID"),
                    finiteFloat(ground, "max_roll_deg", defaults.maxRollDeg(), true,
                            "GROUND_INVALID"),
                    wheels,
                    // Zero means "derive from this pack's wheel positions"; using the profile
                    // template default here would ignore the pack's own axle geometry.
                    finiteFloat(ground, "body_length", 0f, true, "GROUND_INVALID"),
                    optBool(ground, "launch_control_enabled", defaults.launchControlEnabled()),
                    finiteFloat(ground, "launch_charge_seconds", defaults.launchChargeSeconds(),
                            true, "GROUND_INVALID"),
                    finiteFloat(ground, "launch_speed_ratio", defaults.launchSpeedRatio(), true,
                            "GROUND_INVALID"), dev.flymetothemcoo.core.physics.TireType.valueOf(
                                    optString(ground, "tire_type", "DEFAULT")),
                    readTuningBounds(ground.get("tuning_bounds"), defaults.tuningBounds(), unknownKeys),
                    readDrivetrain(ground.get("drivetrain"), unknownKeys));
        } catch (IllegalArgumentException exception) {
            String message = exception.getMessage();
            if (message != null && message.startsWith("GROUND_INVALID:")) {
                throw exception;
            }
            throw new IllegalArgumentException("GROUND_INVALID: " + message, exception);
        }
    }

    private static List<GroundPhysicsConfig.WheelPosition> readWheelPositions(JsonElement element) {
        JsonArray array = requireArray(element, "ground.wheel_positions");
        if (array.size() != 4) {
            throw new IllegalArgumentException(
                    "GROUND_INVALID: wheel_positions must contain exactly 4 [x,y,z] arrays");
        }
        List<GroundPhysicsConfig.WheelPosition> wheels = new ArrayList<>(4);
        for (int index = 0; index < array.size(); index++) {
            JsonElement entry = array.get(index);
            JsonArray triplet = requireArray(entry, "ground.wheel_positions[" + index + "]");
            if (triplet.size() != 3) {
                throw new IllegalArgumentException("GROUND_INVALID: wheel_positions[" + index
                        + "] must contain exactly 3 numbers");
            }
            wheels.add(new GroundPhysicsConfig.WheelPosition(
                    number(triplet.get(0), "ground.wheel_positions[" + index + "].x").floatValue(),
                    number(triplet.get(1), "ground.wheel_positions[" + index + "].y").floatValue(),
                    number(triplet.get(2), "ground.wheel_positions[" + index + "].z").floatValue()));
        }
        return wheels;
    }

    private static final Set<String> KNOWN_TUNING_BOUNDS_KEYS = Set.of(
            "gear_ratio", "drift_balance", "brake_bias", "suspension", "steering_ratio");

    /**
     * Parses the optional {@code ground.tuning_bounds} object. Every axis may carry an explicit
     * {@code [min, max]} pair; omitted axes inherit the profile's default sub-range, so an old pack
     * that never writes this block is byte-for-byte behaviour-compatible.
     */
    private static GroundTuningBounds readTuningBounds(JsonElement element,
                                                       GroundTuningBounds defaults,
                                                       DefinitionJsonSupport.UnknownKeys unknownKeys) {
        if (element == null || element.isJsonNull()) {
            return defaults;
        }
        JsonObject obj = DefinitionJsonSupport.requireObject(element, "ground.tuning_bounds");
        for (String key : obj.keySet()) {
            if (!KNOWN_TUNING_BOUNDS_KEYS.contains(key)) {
                unknownKeys.add("ground.tuning_bounds." + key);
            }
        }
        float[] gear = readAxisBound(obj, "gear_ratio", defaults.gearMin(), defaults.gearMax());
        float[] drift = readAxisBound(obj, "drift_balance", defaults.driftMin(), defaults.driftMax());
        float[] brake = readAxisBound(obj, "brake_bias", defaults.brakeMin(), defaults.brakeMax());
        float[] suspension = readAxisBound(obj, "suspension", defaults.suspensionMin(),
                defaults.suspensionMax());
        float[] steering = readAxisBound(obj, "steering_ratio", defaults.steeringMin(),
                defaults.steeringMax());
        return new GroundTuningBounds(
                gear[0], gear[1], drift[0], drift[1], brake[0], brake[1],
                suspension[0], suspension[1], steering[0], steering[1]);
    }

    private static float[] readAxisBound(JsonObject obj, String key, float defaultMin,
                                         float defaultMax) {
        JsonElement element = obj.get(key);
        if (element == null || element.isJsonNull()) {
            return new float[] {defaultMin, defaultMax};
        }
        JsonArray array = requireArray(element, "ground.tuning_bounds." + key);
        if (array.size() != 2) {
            throw new IllegalArgumentException("GROUND_INVALID: ground.tuning_bounds." + key
                    + " must be a [min, max] array");
        }
        return new float[] {
                number(array.get(0), "ground.tuning_bounds." + key + "[0]").floatValue(),
                number(array.get(1), "ground.tuning_bounds." + key + "[1]").floatValue()
        };
    }

    private static final Set<String> KNOWN_DRIVETRAIN_KEYS = Set.of(
            "layout", "front_torque_ratio", "lsd_accel", "lsd_coast");

    /**
     * Parses the optional {@code ground.drivetrain} object. The block is strictly opt-in: a missing
     * block returns {@code null} and keeps the historical single-axle solver behaviour. FWD/RWD
     * have fixed 1/0 torque shares and reject {@code front_torque_ratio}; only AWD accepts an
     * adjustable front share inside {@code [0.05, 0.95]}.
     */
    private static DriveLayout readDrivetrain(JsonElement element,
                                              DefinitionJsonSupport.UnknownKeys unknownKeys) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        JsonObject obj = DefinitionJsonSupport.requireObject(element, "ground.drivetrain");
        for (String key : obj.keySet()) {
            if (!KNOWN_DRIVETRAIN_KEYS.contains(key)) {
                unknownKeys.add("ground.drivetrain." + key);
            }
        }
        String rawLayout = optString(obj, "layout", "").trim().toUpperCase(Locale.ROOT);
        DriveLayout.Type type = switch (rawLayout) {
            case "FWD" -> DriveLayout.Type.FWD;
            case "RWD" -> DriveLayout.Type.RWD;
            case "AWD" -> DriveLayout.Type.AWD;
            default -> throw new IllegalArgumentException(
                    "GROUND_INVALID: ground.drivetrain.layout must be FWD, RWD or AWD, got "
                            + rawLayout);
        };
        float lsdAccel = finiteFloat(obj, "lsd_accel", 0f, true, "GROUND_INVALID");
        float lsdCoast = finiteFloat(obj, "lsd_coast", 0f, true, "GROUND_INVALID");
        if (type == DriveLayout.Type.AWD) {
            float frontTorqueRatio = finiteFloat(obj, "front_torque_ratio", 0.5f, true,
                    "GROUND_INVALID");
            return new DriveLayout(type, frontTorqueRatio, lsdAccel, lsdCoast);
        }
        if (obj.has("front_torque_ratio")) {
            throw new IllegalArgumentException(
                    "GROUND_INVALID: ground.drivetrain.front_torque_ratio is only valid for AWD");
        }
        return new DriveLayout(type, type == DriveLayout.Type.FWD ? 1f : 0f, lsdAccel, lsdCoast);
    }
}
