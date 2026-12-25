package dev.flymetothemcoo.core;

import dev.flymetothemcoo.core.actuator.ActuatorConfig;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.BoundingBoxDescriptor;
import dev.flymetothemcoo.core.ia.FlightSimulatorConfig;
import dev.flymetothemcoo.core.ia.FuelEntry;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.ia.SeatCameraConfig;
import dev.flymetothemcoo.core.ia.SoundConfig;
import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import dev.flymetothemcoo.core.physics.AirTuningMath;
import dev.flymetothemcoo.core.physics.FixedWingAeroConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundTuningBounds;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import dev.flymetothemcoo.core.render.RenderConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pure-Java vehicle definition synced from configuration/packs.
 *
 * <p>The first 25 components are the PoC-compatible surface. Schema v3 additions are appended at
 * the end so existing callers keep compiling and existing behavior stays unchanged.
 */
public record VehicleDefinition(
        String id,
        VehicleType type,
        String displayName,
        String modelFile,
        String textureFile,
        VehicleProperties iaProperties,
        boolean fuelEnabled,
        float fuelCapacity,
        float fuelConsumption,
        int researchLevels,
        List<MaterialRequirement> craftMaterials,
        List<MaterialRequirement> repairMaterials,
        float maxHealth,
        float minDurability,
        double maxAltitudeY,
        int maxOwned,
        String proxyEntity,
        boolean proxyBaby,
        String glowColor,
        BoundingBoxDescriptor.UnifiedHitbox hitbox,
        List<BoundingBoxDescriptor> boundingBoxes,
        SeatCameraConfig seatCamera,
        String author,
        String license,
        List<String> acceptedFuels,
        String packId,
        String description,
        Map<String, String> performanceSummary,
        String flightProfile,
        AfterburnerConfig afterburner,
        FlightSimulatorConfig flightSimulator,
        ModelConfig model,
        List<FuelEntry> fuelItems,
        Map<String, Map<String, String>> lang,
        float repairHealthPerBatch,
        float blocksPerFuel,
        List<String> allowedDimensions,
        float collisionSafeSpeed,
        float collisionDamageScale,
        List<TrailEmitterConfig> trails,
        SoundConfig sound,
        ActuatorConfig actuators,
        RenderConfig render,
        float engineReactionSpeed,
        GroundPhysicsConfig groundPhysics,
        GroundTuningBounds airTuningBounds,
        List<TrailEmitterConfig> smokeEmitters,
        List<OfficialTuningPresets.TuningPreset> tuningPresets,
        List<OfficialAppearancePresets.AppearancePreset> appearancePresets,
        VehicleCollisionBox collisionBox,
        FixedWingAeroConfig aero) {

    /** Hard cap on pack-declared performance smoke nozzles. */
    public static final int MAX_SMOKE_EMITTERS = 4;

    /** Default impact speed (blocks/second) at or below which no durability is lost. */
    public static final float DEFAULT_COLLISION_SAFE_SPEED = 5.0f;

    /** Default durability damage per excess block/second of impact speed. */
    public static final float DEFAULT_COLLISION_DAMAGE_SCALE = 3.0f;

    public static final String FLIGHT_PROFILE_AIRPLANE = "AIRPLANE";
    public static final String FLIGHT_PROFILE_ROTORCRAFT = "ROTORCRAFT";
    public static final String FLIGHT_PROFILE_AIRSHIP = "AIRSHIP";
    public static final String FLIGHT_PROFILE_QUADCOPTER = "QUADCOPTER";
    public static final String FLIGHT_PROFILE_HELICOPTER = "HELICOPTER";
    public static final String FLIGHT_PROFILE_SPACESHIP = "SPACESHIP";
    public static final String FLIGHT_PROFILE_GROUND_BASIC = "GROUND_BASIC";
    public static final List<String> AIR_FLIGHT_PROFILES = List.of(
            FLIGHT_PROFILE_AIRPLANE, FLIGHT_PROFILE_ROTORCRAFT,
            FLIGHT_PROFILE_AIRSHIP, FLIGHT_PROFILE_QUADCOPTER, FLIGHT_PROFILE_HELICOPTER, FLIGHT_PROFILE_SPACESHIP);

    /** Reserved performance-summary key carrying {@code display.description_key} to the GUI layer. */
    public static final String DESCRIPTION_KEY_SUMMARY = "__description_key";

    /** Reserved performance-summary key carrying {@code display.name_key} to the GUI layer. */
    public static final String NAME_KEY_SUMMARY = "__name_key";

    /** Dimensions a vehicle may be summoned in when the pack omits {@code limits.allowed_dimensions}. */
    public static final List<String> DEFAULT_ALLOWED_DIMENSIONS = List.of("minecraft:overworld");

    private static final Pattern DIMENSION_ID_PATTERN =
            Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final int MAX_DIMENSION_ID_LENGTH = 128;

    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth, minDurability,
                maxAltitudeY, maxOwned, proxyEntity, proxyBaby, glowColor,
                hitbox, boundingBoxes, seatCamera, "", "", List.of("vanilla_furnace_fuel"));
    }

    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth, minDurability,
                maxAltitudeY, maxOwned, proxyEntity, proxyBaby, glowColor,
                hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels,
                "", "", Map.of(), "", AfterburnerConfig.DISABLED, null, null, List.of(), Map.of(), 0f,
                0f, DEFAULT_ALLOWED_DIMENSIONS, DEFAULT_COLLISION_SAFE_SPEED,
                DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null, ActuatorConfig.NONE,
                RenderConfig.DEFAULT, 0f, null, null, List.of());
    }

    /** Compatibility constructor matching the pre-v3.1 full surface (no distance fuel/dimensions). */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                 fuelItems, lang, repairHealthPerBatch, 0f, DEFAULT_ALLOWED_DIMENSIONS,
                 DEFAULT_COLLISION_SAFE_SPEED, DEFAULT_COLLISION_DAMAGE_SCALE, List.of(), null,
                 ActuatorConfig.NONE, RenderConfig.DEFAULT, 0f, null, null, List.of());
    }

    /** Compatibility constructor matching the v3.2 full surface (before actuators/render). */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                 fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                 collisionSafeSpeed, collisionDamageScale, trails, sound, ActuatorConfig.NONE,
                 RenderConfig.DEFAULT, 0f, null, null, List.of());
    }

    /** Compatibility constructor matching the full pre-ground-solver surface. */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound,
            ActuatorConfig actuators,
            RenderConfig render,
            float engineReactionSpeed) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                 fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                  collisionSafeSpeed, collisionDamageScale, trails, sound, actuators, render,
                  engineReactionSpeed, null, null, List.of());
    }

    /** Compatibility constructor matching the pre-air-tuning surface (ground physics only). */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound,
            ActuatorConfig actuators,
            RenderConfig render,
            float engineReactionSpeed,
            GroundPhysicsConfig groundPhysics) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                 fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                 collisionSafeSpeed, collisionDamageScale, trails, sound, actuators, render,
                 engineReactionSpeed, groundPhysics, null, List.of());
    }

    /** Compatibility constructor matching the pre-smoke-emitter canonical surface. */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound,
            ActuatorConfig actuators,
            RenderConfig render,
            float engineReactionSpeed,
            GroundPhysicsConfig groundPhysics,
            GroundTuningBounds airTuningBounds) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                collisionSafeSpeed, collisionDamageScale, trails, sound, actuators, render,
                 engineReactionSpeed, groundPhysics, airTuningBounds, List.of());
    }

    /** Compatibility constructor matching the pre-pack-preset canonical surface. */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound,
            ActuatorConfig actuators,
            RenderConfig render,
            float engineReactionSpeed,
            GroundPhysicsConfig groundPhysics,
            GroundTuningBounds airTuningBounds,
            List<TrailEmitterConfig> smokeEmitters) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                collisionSafeSpeed, collisionDamageScale, trails, sound, actuators, render,
                 engineReactionSpeed, groundPhysics, airTuningBounds, smokeEmitters,
                 List.of(), List.of(), null, null);
    }

    /**
     * Compatibility constructor matching the canonical surface before {@code physics.aero} was
     * introduced (Issue #14). The aero config is inferred from the IA properties.
     */
    public VehicleDefinition(
            String id,
            VehicleType type,
            String displayName,
            String modelFile,
            String textureFile,
            VehicleProperties iaProperties,
            boolean fuelEnabled,
            float fuelCapacity,
            float fuelConsumption,
            int researchLevels,
            List<MaterialRequirement> craftMaterials,
            List<MaterialRequirement> repairMaterials,
            float maxHealth,
            float minDurability,
            double maxAltitudeY,
            int maxOwned,
            String proxyEntity,
            boolean proxyBaby,
            String glowColor,
            BoundingBoxDescriptor.UnifiedHitbox hitbox,
            List<BoundingBoxDescriptor> boundingBoxes,
            SeatCameraConfig seatCamera,
            String author,
            String license,
            List<String> acceptedFuels,
            String packId,
            String description,
            Map<String, String> performanceSummary,
            String flightProfile,
            AfterburnerConfig afterburner,
            FlightSimulatorConfig flightSimulator,
            ModelConfig model,
            List<FuelEntry> fuelItems,
            Map<String, Map<String, String>> lang,
            float repairHealthPerBatch,
            float blocksPerFuel,
            List<String> allowedDimensions,
            float collisionSafeSpeed,
            float collisionDamageScale,
            List<TrailEmitterConfig> trails,
            SoundConfig sound,
            ActuatorConfig actuators,
            RenderConfig render,
            float engineReactionSpeed,
            GroundPhysicsConfig groundPhysics,
            GroundTuningBounds airTuningBounds,
            List<TrailEmitterConfig> smokeEmitters,
            List<OfficialTuningPresets.TuningPreset> tuningPresets,
            List<OfficialAppearancePresets.AppearancePreset> appearancePresets,
            VehicleCollisionBox collisionBox) {
        this(id, type, displayName, modelFile, textureFile, iaProperties, fuelEnabled, fuelCapacity,
                fuelConsumption, researchLevels, craftMaterials, repairMaterials, maxHealth,
                minDurability, maxAltitudeY, maxOwned, proxyEntity, proxyBaby,
                glowColor, hitbox, boundingBoxes, seatCamera, author, license, acceptedFuels, packId,
                description, performanceSummary, flightProfile, afterburner, flightSimulator, model,
                fuelItems, lang, repairHealthPerBatch, blocksPerFuel, allowedDimensions,
                collisionSafeSpeed, collisionDamageScale, trails, sound, actuators, render,
                engineReactionSpeed, groundPhysics, airTuningBounds, smokeEmitters,
                tuningPresets, appearancePresets, collisionBox, null);
    }

    public VehicleDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("vehicle definition id must not be blank");
        }
        iaProperties = iaProperties == null ? new VehicleProperties(Map.of()) : iaProperties;
        craftMaterials = craftMaterials == null ? List.of() : List.copyOf(craftMaterials);
        repairMaterials = repairMaterials == null ? List.of() : List.copyOf(repairMaterials);
        boundingBoxes = boundingBoxes == null ? List.of() : List.copyOf(boundingBoxes);
        displayName = displayName == null || displayName.isBlank() ? id : displayName;
        type = type == null ? VehicleType.AIR : type;
        fuelCapacity = fuelCapacity <= 0f ? 100f : fuelCapacity;
        fuelConsumption = Math.max(0f, fuelConsumption);
        maxHealth = maxHealth <= 0f ? 100f : maxHealth;
        minDurability = Math.max(0f, minDurability);
        if (Double.isFinite(maxAltitudeY)) {
            maxAltitudeY = Math.max(-64.0, Math.min(2048.0, maxAltitudeY));
        } else {
            maxAltitudeY = 256.0;
        }
        maxOwned = maxOwned <= 0 ? 1 : maxOwned;
        proxyEntity = proxyEntity == null || proxyEntity.isBlank()
                ? (type == VehicleType.AIR ? "minecraft:happy_ghast" : "minecraft:minecart")
                : proxyEntity;
        glowColor = glowColor == null || glowColor.isBlank()
                ? (type == VehicleType.AIR ? "red" : "yellow")
                : glowColor;
        hitbox = hitbox == null
                ? BoundingBoxDescriptor.computeUnified(boundingBoxes, 0f, 0f,
                        type == VehicleType.AIR ? 1.75f : 1.2f, type == VehicleType.AIR ? 0.85f : 0.9f)
                : hitbox;
        seatCamera = seatCamera == null
                ? (type == VehicleType.AIR ? SeatCameraConfig.airDefault() : SeatCameraConfig.groundDefault())
                : seatCamera;
        author = author == null ? "" : author;
        license = license == null ? "" : license;
        packId = packId == null || packId.isBlank() ? derivePackId(id) : packId;
        description = description == null ? "" : description;
        performanceSummary = performanceSummary == null
                ? Map.of() : Map.copyOf(new LinkedHashMap<>(performanceSummary));
        flightProfile = flightProfile == null || flightProfile.isBlank()
                ? (type == VehicleType.AIR ? FLIGHT_PROFILE_AIRPLANE : FLIGHT_PROFILE_GROUND_BASIC)
                : flightProfile;
        airTuningBounds = airTuningBounds == null
                ? AirTuningMath.defaultBoundsFor(flightProfile) : airTuningBounds;
        afterburner = afterburner == null ? AfterburnerConfig.DISABLED : afterburner;
        flightSimulator = flightSimulator == null
                ? (type == VehicleType.AIR ? FlightSimulatorConfig.AIR_DEFAULT : FlightSimulatorConfig.DISABLED)
                : flightSimulator;
        model = model == null ? ModelConfig.legacy(modelFile, textureFile) : model;
        if ((modelFile == null || modelFile.isBlank()) && !model.file().isBlank()) {
            modelFile = model.file();
        }
        if ((textureFile == null || textureFile.isBlank()) && !model.textures().isEmpty()) {
            textureFile = model.textures().get(0).file();
        }
        List<FuelEntry> normalizedFuels = new ArrayList<>();
        if (fuelItems != null) {
            normalizedFuels.addAll(fuelItems);
        }
        fuelItems = List.copyOf(normalizedFuels);
        List<String> normalizedAccepted = new ArrayList<>();
        if (acceptedFuels != null) {
            normalizedAccepted.addAll(acceptedFuels);
        }
        if (normalizedAccepted.isEmpty()) {
            if (fuelItems.isEmpty()) {
                normalizedAccepted.add(FuelEntry.VANILLA_FURNACE_FUEL_PRESET);
            } else {
                for (FuelEntry entry : fuelItems) {
                    normalizedAccepted.add(entry.item());
                }
            }
        }
        acceptedFuels = List.copyOf(normalizedAccepted);
        lang = lang == null ? Map.of() : deepCopyLang(lang);
        repairHealthPerBatch = Float.isFinite(repairHealthPerBatch) && repairHealthPerBatch > 0f
                ? repairHealthPerBatch
                : maxHealth;
        blocksPerFuel = Float.isFinite(blocksPerFuel) && blocksPerFuel > 0f ? blocksPerFuel : 0f;
        LinkedHashSet<String> normalizedDimensions = new LinkedHashSet<>();
        if (allowedDimensions != null) {
            for (String raw : allowedDimensions) {
                normalizedDimensions.add(normalizeDimensionId(raw));
            }
        }
        allowedDimensions = normalizedDimensions.isEmpty()
                ? DEFAULT_ALLOWED_DIMENSIONS
                : List.copyOf(normalizedDimensions);
        collisionSafeSpeed = Float.isFinite(collisionSafeSpeed) && collisionSafeSpeed >= 0f
                ? collisionSafeSpeed : DEFAULT_COLLISION_SAFE_SPEED;
        collisionDamageScale = Float.isFinite(collisionDamageScale) && collisionDamageScale >= 0f
                ? collisionDamageScale : DEFAULT_COLLISION_DAMAGE_SCALE;
        if (trails == null || trails.isEmpty()) {
            trails = List.of();
        } else {
            List<TrailEmitterConfig> normalizedTrails = new ArrayList<>(
                    Math.min(trails.size(), TrailEmitterConfig.MAX_TRAILS));
            for (TrailEmitterConfig emitter : trails) {
                if (emitter != null && normalizedTrails.size() < TrailEmitterConfig.MAX_TRAILS) {
                    normalizedTrails.add(emitter);
                }
            }
            trails = List.copyOf(normalizedTrails);
        }
        sound = sound == null ? SoundConfig.defaultsFor(flightProfile, type) : sound;
        actuators = actuators == null ? ActuatorConfig.NONE : actuators;
        render = render == null ? RenderConfig.DEFAULT : render;
        engineReactionSpeed = Float.isFinite(engineReactionSpeed) && engineReactionSpeed > 0f
                ? engineReactionSpeed : 0f;
        if (type == VehicleType.GROUND && groundPhysics == null) {
            groundPhysics = GroundPhysicsConfig.defaultsFor(GroundProfile.STREET);
        }
        if (smokeEmitters == null || smokeEmitters.isEmpty()) {
            smokeEmitters = List.of();
        } else {
            List<TrailEmitterConfig> normalizedSmoke = new ArrayList<>(
                    Math.min(smokeEmitters.size(), MAX_SMOKE_EMITTERS));
            for (TrailEmitterConfig emitter : smokeEmitters) {
                if (emitter != null && normalizedSmoke.size() < MAX_SMOKE_EMITTERS) {
                    normalizedSmoke.add(emitter);
                }
            }
            smokeEmitters = List.copyOf(normalizedSmoke);
        }
        if (tuningPresets == null || tuningPresets.isEmpty()) {
            tuningPresets = List.of();
        } else {
            tuningPresets = List.copyOf(tuningPresets.subList(0,
                    Math.min(tuningPresets.size(), OfficialTuningPresets.MAX_PRESETS)));
        }
        if (appearancePresets == null || appearancePresets.isEmpty()) {
            appearancePresets = List.of();
        } else {
            appearancePresets = List.copyOf(appearancePresets.subList(0,
                    Math.min(appearancePresets.size(), OfficialAppearancePresets.MAX_PRESETS)));
        }
        if (aero == null) {
            aero = type == VehicleType.AIR && FLIGHT_PROFILE_AIRPLANE.equals(flightProfile)
                    ? FixedWingAeroConfig.inferFrom(iaProperties) : null;
        }
    }

    /**
     * Pure, allocation-free impact damage curve shared by both physics solvers and unit tests.
     *
     * <p>Impacts at or below {@code safeSpeedMps} never damage the hull. Above the threshold the
     * damage grows strictly monotonically and super-linearly, so a high-speed crash hurts far more
     * than a light scrape. Invalid or disabled inputs (non-finite speed, non-positive scale) return
     * zero instead of propagating NaN into health.</p>
     *
     * @param impactSpeedMps measured impact speed in blocks per second
     * @param safeSpeedMps    pack-configured safe impact speed in blocks per second
     * @param damageScale     durability lost per excess block/second
     * @return damage to subtract from durability; {@code 0f} when no damage applies
     */
    public static float computeCollisionDamage(double impactSpeedMps, float safeSpeedMps,
                                               float damageScale) {
        if (!Double.isFinite(impactSpeedMps) || !Float.isFinite(safeSpeedMps)
                || !Float.isFinite(damageScale) || damageScale <= 0f
                || impactSpeedMps <= safeSpeedMps) {
            return 0f;
        }
        double excess = impactSpeedMps - safeSpeedMps;
        double raw = excess * damageScale * (1.0 + excess * 0.08);
        return Double.isFinite(raw) ? (float) raw : Float.MAX_VALUE;
    }

    /**
     * Normalizes a dimension id for pack configuration.
     *
     * <p>Friendly shorthands ({@code overworld}, {@code nether}/{@code the_nether},
     * {@code end}/{@code the_end}) expand to their {@code minecraft:} ids; full custom ids are
     * validated against the namespaced-id grammar and the 128-character pack hard cap.</p>
     *
     * @throws IllegalArgumentException when the id is blank, too long or not namespaced
     */
    public static String normalizeDimensionId(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("dimension id must not be null");
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("dimension id must not be blank");
        }
        value = switch (value) {
            case "overworld" -> "minecraft:overworld";
            case "nether", "the_nether" -> "minecraft:the_nether";
            case "end", "the_end" -> "minecraft:the_end";
            default -> value;
        };
        if (value.length() > MAX_DIMENSION_ID_LENGTH) {
            throw new IllegalArgumentException("dimension id exceeds " + MAX_DIMENSION_ID_LENGTH
                    + " characters");
        }
        if (value.contains("..") || !DIMENSION_ID_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid dimension id: " + value);
        }
        return value;
    }

    /** @return true when {@code dimensionId} normalizes to one of this definition's allowed ids */
    public boolean isDimensionAllowed(String dimensionId) {
        if (dimensionId == null || dimensionId.isBlank()) {
            return false;
        }
        try {
            return allowedDimensions.contains(normalizeDimensionId(dimensionId));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public float researchCost() {
        return researchLevels;
    }

    public boolean isGround() {
        return type == VehicleType.GROUND;
    }

    /**
     * The extraction-derived OBB when the pack provided a usable model, otherwise a conservative
     * box built from the vanilla proxy hitbox and the ground {@code body_length}. Never null.
     */
    public VehicleCollisionBox effectiveCollisionBox() {
        if (collisionBox != null) {
            return collisionBox;
        }
        float bodyLength = type == VehicleType.GROUND && groundPhysics != null
                ? groundPhysics.bodyLength() : 0f;
        return VehicleCollisionBox.fallbackFromHitbox(hitbox.width(), hitbox.height(), bodyLength);
    }

    /** @return a copy of this definition carrying the extracted collision envelope */
    public VehicleDefinition withCollisionBox(VehicleCollisionBox box) {
        return new VehicleDefinition(id, type, displayName, modelFile, textureFile, iaProperties,
                fuelEnabled, fuelCapacity, fuelConsumption, researchLevels, craftMaterials,
                repairMaterials, maxHealth, minDurability, maxAltitudeY, maxOwned, proxyEntity,
                proxyBaby, glowColor, hitbox, boundingBoxes, seatCamera, author, license,
                acceptedFuels, packId, description, performanceSummary, flightProfile, afterburner,
                flightSimulator, model, fuelItems, lang, repairHealthPerBatch, blocksPerFuel,
                allowedDimensions, collisionSafeSpeed, collisionDamageScale, trails, sound,
                actuators, render, engineReactionSpeed, groundPhysics, airTuningBounds,
                smokeEmitters, tuningPresets, appearancePresets, box, aero);
    }

    /** @return true for AIR definitions (the only type that may enable performance smoke) */
    public boolean isAir() {
        return type == VehicleType.AIR;
    }

    /**
     * Fixed-wing stall speed in m/s, kept in sync with the effective aero config.
     *
     * @return the stall speed, or {@code NaN} for non-fixed-wing vehicles
     */
    public float stallSpeed() {
        return aero != null ? aero.stallSpeed()
                : iaProperties.get(dev.flymetothemcoo.core.ia.VehicleStat.STALL_SPEED);
    }

    /**
     * Returns the tuning bounds that currently apply to this definition: the optional
     * {@code ground.tuning_bounds} for GROUND physics and the optional {@code physics.tuning_bounds}
     * (or the profile default) for AIR vehicles.
     */
    public GroundTuningBounds tuningBounds() {
        if (type == VehicleType.GROUND && groundPhysics != null) {
            return groundPhysics.tuningBounds();
        }
        return airTuningBounds;
    }

    private static String derivePackId(String definitionId) {
        int colon = definitionId.indexOf(':');
        return colon > 0 ? definitionId.substring(0, colon) : "";
    }

    private static Map<String, Map<String, String>> deepCopyLang(Map<String, Map<String, String>> source) {
        Map<String, Map<String, String>> copy = new LinkedHashMap<>();
        source.forEach((locale, entries) ->
                copy.put(locale, entries == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(entries))));
        return Map.copyOf(copy);
    }
}
