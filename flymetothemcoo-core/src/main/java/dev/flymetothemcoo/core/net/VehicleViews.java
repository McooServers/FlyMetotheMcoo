package dev.flymetothemcoo.core.net;

import dev.flymetothemcoo.core.appearance.OfficialAppearancePresets;
import dev.flymetothemcoo.core.appearance.VehicleAppearance;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import java.util.List;

/**
 * Immutable GUI view models shared by the adapter protocol codec, the server snapshots and the
 * pure-Java garage rules.
 *
 * <p>They contain no Minecraft, Fabric or HiOre types so both sides can be unit-tested on the core
 * test source set; the adapter keeps only the {@code CustomPacketPayload} wrappers and codecs.</p>
 */
public final class VehicleViews {
    private VehicleViews() {
    }

    /**
     * Authoritative material preview. {@code itemOrTag} is either an exact item id or a
     * {@code #tag} reference; {@code available} is the maximum-flow allocation so overlapping
     * tag/exact requirements never double-count one stack. {@code submitted} is the persisted
     * craft credit for this slot.
     */
    public record MatView(String itemOrTag, int required, int available, int submitted) {
        public MatView {
            itemOrTag = itemOrTag == null ? "" : itemOrTag;
            required = Math.max(0, required);
            available = Math.max(0, available);
            submitted = Math.max(0, submitted);
        }

        /** Legacy accessor used by the PoC screen. */
        public String itemId() {
            return itemOrTag;
        }

        public boolean satisfied() {
            return submitted + available >= required;
        }
    }

    /** One accepted fuel entry preview. */
    public record FuelView(String itemOrTag, int required, int available, float fuelValue) {
        public FuelView {
            itemOrTag = itemOrTag == null ? "" : itemOrTag;
            required = Math.max(0, required);
            available = Math.max(0, available);
            fuelValue = Math.max(0f, fuelValue);
        }

        public boolean satisfied() {
            return available >= required;
        }
    }

    /**
     * Per-vehicle ground-tuning capability view (Phase 7B / FR-16).
     *
     * <p>Five authored {@code [min, max]} ranges define the legal handling spectrum; the optional
     * drivetrain snapshot drives the second L2 group. Non-ground definitions carry
     * {@link #LOCKED}, whose zero-width axes render every slider disabled. Unknown drivetrain
     * tokens are normalized to {@code ""} and hostile bounds are repaired defensively so a
     * malformed packet can never crash the GUI.</p>
     *
     * @param gearMin              shortest allowed gear-ratio offset
     * @param gearMax              tallest allowed gear-ratio offset
     * @param driftMin             most grip-biased allowed drift balance
     * @param driftMax             most drift-biased allowed drift balance
     * @param brakeMin             most front/stable allowed brake bias
     * @param brakeMax             most rear/handbrake allowed brake bias
     * @param suspensionMin        softest allowed suspension setting
     * @param suspensionMax        stiffest allowed suspension setting
     * @param steeringMin          calmest allowed steering ratio
     * @param steeringMax          most agile allowed steering ratio
     * @param hasDrivetrain        whether the pack declares an opt-in drivetrain
     * @param drivetrainType       {@code ""}, {@code "FWD"}, {@code "RWD"} or {@code "AWD"}
     * @param stockFrontTorqueRatio authored AWD front torque share, else zero
     * @param stockLsdAccel        authored power-on LSD lock, else zero
     * @param stockLsdCoast        authored coast LSD lock, else zero
     */
    public record TuningBoundsView(float gearMin, float gearMax, float driftMin, float driftMax,
                                   float brakeMin, float brakeMax, float suspensionMin,
                                   float suspensionMax, float steeringMin, float steeringMax,
                                   boolean hasDrivetrain, String drivetrainType,
                                   float stockFrontTorqueRatio, float stockLsdAccel,
                                   float stockLsdCoast) {
        /** Every axis locked and no drivetrain; used for AIR and pre-7B definitions. */
        public static final TuningBoundsView LOCKED = new TuningBoundsView(
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, false, "", 0f, 0f, 0f);

        public TuningBoundsView {
            float[] gear = normalizeAxis(gearMin, gearMax);
            float[] drift = normalizeAxis(driftMin, driftMax);
            float[] brake = normalizeAxis(brakeMin, brakeMax);
            float[] suspension = normalizeAxis(suspensionMin, suspensionMax);
            float[] steering = normalizeAxis(steeringMin, steeringMax);
            gearMin = gear[0];
            gearMax = gear[1];
            driftMin = drift[0];
            driftMax = drift[1];
            brakeMin = brake[0];
            brakeMax = brake[1];
            suspensionMin = suspension[0];
            suspensionMax = suspension[1];
            steeringMin = steering[0];
            steeringMax = steering[1];
            drivetrainType = normalizeDrivetrain(drivetrainType);
            hasDrivetrain = hasDrivetrain && !drivetrainType.isEmpty();
            if (!hasDrivetrain) {
                drivetrainType = "";
                stockFrontTorqueRatio = 0f;
                stockLsdAccel = 0f;
                stockLsdCoast = 0f;
            } else {
                stockFrontTorqueRatio = unitOrZero(stockFrontTorqueRatio);
                stockLsdAccel = unitOrZero(stockLsdAccel);
                stockLsdCoast = unitOrZero(stockLsdCoast);
            }
        }

        /** {@return true when at least one axis has a non-zero tuning window} */
        public boolean tunable() {
            return gearMin != gearMax || driftMin != driftMax || brakeMin != brakeMax
                    || suspensionMin != suspensionMax || steeringMin != steeringMax;
        }

        /** Alias for the authored AWD front torque share. */
        public float frontTorqueRatio() {
            return stockFrontTorqueRatio;
        }

        /** Alias for the authored power-on LSD lock. */
        public float lsdAccel() {
            return stockLsdAccel;
        }

        /** Alias for the authored coast LSD lock. */
        public float lsdCoast() {
            return stockLsdCoast;
        }

        private static float[] normalizeAxis(float min, float max) {
            if (!Float.isFinite(min) || !Float.isFinite(max)) {
                return new float[] {0f, 0f};
            }
            float clampedMin = Math.max(-1f, Math.min(1f, min));
            float clampedMax = Math.max(-1f, Math.min(1f, max));
            return clampedMin <= clampedMax
                    ? new float[] {clampedMin, clampedMax} : new float[] {0f, 0f};
        }

        private static String normalizeDrivetrain(String value) {
            if (value == null) {
                return "";
            }
            return switch (value.trim().toUpperCase(java.util.Locale.ROOT)) {
                case "FWD", "RWD", "AWD" -> value.trim().toUpperCase(java.util.Locale.ROOT);
                default -> "";
            };
        }

        private static float unitOrZero(float value) {
            return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
        }
    }

    /**
     * Server-authored stock physical baseline for the L2 tuning readouts.
     *
     * <p>Ground vehicles fill the six real physics values straight from their
     * {@code GroundPhysicsConfig}; air vehicles map the profile-specific IA stats onto the same
     * slots so the client can render real units without inventing numbers. Fixed-wing airplanes
     * additionally expose their aero lift limit in {@code gripG} and stall AoA in {@code auxiliary}
     * so the GUI can derive physical advanced-axis readouts without the server definition.
     * {@link #EMPTY} keeps old constructors and old cached snapshots binary-compatible.</p>
     *
     * @param maxForwardSpeedMps      ground top speed or the profile cruise/climb basis (m/s)
     * @param accelerationMps2        ground acceleration or air throttle acceleration
     * @param gripG                   ground mechanical grip or fixed-wing max lift G (rotor/ship zero)
     * @param brakingMps2             ground braking or the profile pitch/brake basis
     * @param suspensionStiffness     ground spring stiffness or air damping retention (0..1)
     * @param turnRateMaxDegPerSec    ground steering rate or air yaw/roll authority (°/s)
     * @param fuelConsumption         authored fuel consumption basis
     * @param auxiliary               profile extra (rotor tilt / ship vertical / fixed-wing stall AoA)
     */
    public record TuningStockView(float maxForwardSpeedMps, float accelerationMps2, float gripG,
                                  float brakingMps2, float suspensionStiffness,
                                  float turnRateMaxDegPerSec, float fuelConsumption,
                                  float auxiliary) {
        public static final TuningStockView EMPTY =
                new TuningStockView(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

        public TuningStockView {
            maxForwardSpeedMps = nonNegative(maxForwardSpeedMps);
            accelerationMps2 = nonNegative(accelerationMps2);
            gripG = nonNegative(gripG);
            brakingMps2 = nonNegative(brakingMps2);
            suspensionStiffness = unit(suspensionStiffness);
            turnRateMaxDegPerSec = nonNegative(turnRateMaxDegPerSec);
            fuelConsumption = nonNegative(fuelConsumption);
            auxiliary = nonNegative(auxiliary);
        }

        public boolean isEmpty() {
            return maxForwardSpeedMps == 0f && accelerationMps2 == 0f && gripG == 0f
                    && brakingMps2 == 0f && suspensionStiffness == 0f
                    && turnRateMaxDegPerSec == 0f && fuelConsumption == 0f && auxiliary == 0f;
        }

        private static float nonNegative(float value) {
            return Float.isFinite(value) ? Math.max(0f, value) : 0f;
        }

        private static float unit(float value) {
            return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
        }
    }

    public record DefView(String id, String name, String nameKey, String type, int researchLevels,
                          boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                          List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                          String description, float maxSpeed, int maxAltitude, float maxHealth,
                          int maxOwned, boolean hasAfterburner, float fuelCapacity,
                          TuningBoundsView tuningBounds, String flightProfile,
                          TuningStockView stockValues,
                          List<OfficialTuningPresets.TuningPreset> packTuningPresets,
                          List<OfficialAppearancePresets.AppearancePreset> packAppearancePresets) {
        public DefView {
            name = name == null ? "" : name;
            nameKey = nameKey == null ? "" : nameKey;
            flightProfile = flightProfile == null ? "" : flightProfile;
            craftMaterials = craftMaterials == null ? List.of() : List.copyOf(craftMaterials);
            repairMaterials = repairMaterials == null ? List.of() : List.copyOf(repairMaterials);
            fuels = fuels == null ? List.of() : List.copyOf(fuels);
            description = description == null ? "" : description;
            maxSpeed = Float.isFinite(maxSpeed) ? Math.max(0f, maxSpeed) : 0f;
            maxAltitude = Math.max(-64, Math.min(2048, maxAltitude));
            maxHealth = Float.isFinite(maxHealth) && maxHealth > 0f ? maxHealth : 100f;
            maxOwned = maxOwned <= 0 ? 1 : maxOwned;
            fuelCapacity = Float.isFinite(fuelCapacity) && fuelCapacity > 0f ? fuelCapacity : 100f;
            tuningBounds = tuningBounds == null ? TuningBoundsView.LOCKED : tuningBounds;
            stockValues = stockValues == null ? TuningStockView.EMPTY : stockValues;
            packTuningPresets = packTuningPresets == null
                    ? List.of() : List.copyOf(packTuningPresets.subList(0,
                    Math.min(packTuningPresets.size(), OfficialTuningPresets.MAX_PRESETS)));
            packAppearancePresets = packAppearancePresets == null
                    ? List.of() : List.copyOf(packAppearancePresets.subList(0,
                    Math.min(packAppearancePresets.size(),
                            OfficialAppearancePresets.MAX_PRESETS)));
        }

        /** Compatibility constructor for callers that predate pack-authored presets. */
        public DefView(String id, String name, String nameKey, String type, int researchLevels,
                       boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner, float fuelCapacity,
                       TuningBoundsView tuningBounds, String flightProfile,
                       TuningStockView stockValues) {
            this(id, name, nameKey, type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner, fuelCapacity, tuningBounds, flightProfile,
                    stockValues, List.of(), List.of());
        }

        /** Compatibility constructor for callers that do not carry stock physical values. */
        public DefView(String id, String name, String nameKey, String type, int researchLevels,
                       boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner, float fuelCapacity,
                       TuningBoundsView tuningBounds, String flightProfile) {
            this(id, name, nameKey, type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner, fuelCapacity, tuningBounds, flightProfile,
                    TuningStockView.EMPTY);
        }

        /** Compatibility constructor for callers that do not carry a flight profile. */
        public DefView(String id, String name, String nameKey, String type, int researchLevels,
                       boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner, float fuelCapacity,
                       TuningBoundsView tuningBounds) {
            this(id, name, nameKey, type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner, fuelCapacity, tuningBounds, "");
        }

        /** Compatibility constructor for callers that do not carry a tuning capability view. */
        public DefView(String id, String name, String nameKey, String type, int researchLevels,
                       boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner, float fuelCapacity) {
            this(id, name, nameKey, type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner, fuelCapacity, TuningBoundsView.LOCKED);
        }

        /** Compatibility constructor for callers that do not carry a fuel capacity. */
        public DefView(String id, String name, String nameKey, String type, int researchLevels,
                       boolean unlocked, boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner) {
            this(id, name, nameKey, type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner, 100f);
        }

        /** Compatibility constructor for callers that do not carry a localization key. */
        public DefView(String id, String name, String type, int researchLevels, boolean unlocked,
                       boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable,
                       String description, float maxSpeed, int maxAltitude, float maxHealth,
                       int maxOwned, boolean hasAfterburner) {
            this(id, name, "", type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, description, maxSpeed, maxAltitude,
                    maxHealth, maxOwned, hasAfterburner);
        }

        /** Compatibility constructor for callers that do not carry display/performance fields. */
        public DefView(String id, String name, String type, int researchLevels, boolean unlocked,
                       boolean submitted, List<MatView> craftMaterials,
                       List<MatView> repairMaterials, List<FuelView> fuels, boolean craftable) {
            this(id, name, "", type, researchLevels, unlocked, submitted, craftMaterials,
                    repairMaterials, fuels, craftable, "", 0f, 0, 100f, 1, false);
        }

        /** Legacy accessor: craft materials. */
        public List<MatView> materials() {
            return craftMaterials;
        }

        /** True when every craft slot is covered by inventory or persisted credit. */
        public boolean materialsAvailable() {
            for (MatView material : craftMaterials) {
                if (!material.satisfied()) {
                    return false;
                }
            }
            return true;
        }
    }

    public record ToggleView(boolean afterburner, boolean flightSimulator, boolean lowFuelAlert,
                             boolean lowHealthAlert) {
    }

    public record StatsView(double distanceTraveled, double fuelConsumed, long repairMaterialsUsed,
                            int refuelCount, int summonCount, int repairCount) {
    }

    public record InstView(String instanceId, String defId, String name, String nameKey, float health,
                           float maxHealth, float fuel, float maxFuel, String state,
                           ToggleView toggles, StatsView stats, long lastUsedAt,
                           VehicleTuning tuning, VehicleAppearance appearance) {
        public InstView {
            name = name == null ? "" : name;
            nameKey = nameKey == null ? "" : nameKey;
            tuning = tuning == null ? VehicleTuning.STOCK : tuning;
            appearance = appearance == null ? VehicleAppearance.DEFAULT : appearance;
        }

        /** Compatibility constructor for callers that do not carry the persisted tuning. */
        public InstView(String instanceId, String defId, String name, String nameKey, float health,
                        float maxHealth, float fuel, float maxFuel, String state,
                        ToggleView toggles, StatsView stats, long lastUsedAt) {
            this(instanceId, defId, name, nameKey, health, maxHealth, fuel, maxFuel, state, toggles,
                    stats, lastUsedAt, VehicleTuning.STOCK, VehicleAppearance.DEFAULT);
        }

        /** Compatibility constructor for callers that do not carry the persisted tuning/appearance. */
        public InstView(String instanceId, String defId, String name, String nameKey, float health,
                        float maxHealth, float fuel, float maxFuel, String state,
                        ToggleView toggles, StatsView stats, long lastUsedAt, VehicleTuning tuning) {
            this(instanceId, defId, name, nameKey, health, maxHealth, fuel, maxFuel, state, toggles,
                    stats, lastUsedAt, tuning, VehicleAppearance.DEFAULT);
        }

        /** Compatibility constructor for callers that do not carry a localization key. */
        public InstView(String instanceId, String defId, String name, float health, float maxHealth,
                        float fuel, float maxFuel, String state, ToggleView toggles,
                        StatsView stats, long lastUsedAt) {
            this(instanceId, defId, name, "", health, maxHealth, fuel, maxFuel, state, toggles,
                    stats, lastUsedAt);
        }
    }
}
