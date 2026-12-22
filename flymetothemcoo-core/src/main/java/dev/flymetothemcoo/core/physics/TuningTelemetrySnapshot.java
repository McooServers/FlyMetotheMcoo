package dev.flymetothemcoo.core.physics;

/**
 * Immutable, GUI-ready telemetry snapshot produced by {@link TuningTelemetrySimulator}.
 *
 * <p>The professional tuning workshop renders these cached arrays directly; it never recomputes
 * physics per frame. Arrays are defensively copied on construction and must be treated as
 * read-only by consumers.</p>
 *
 * @param vehicleId    definition id the snapshot belongs to
 * @param ground       {@code true} for a ground vehicle, {@code false} for an aircraft
 * @param stockMetrics stock (factory) simulated performance readouts
 * @param tunedMetrics current tuning simulated performance readouts
 * @param powerCurve   speed/throttle to acceleration curve
 * @param suspensionCurve time to suspension/attitude step response
 * @param corneringCurve speed to cornering grip / lift envelope
 * @param wheelBalance four-wheel drive/brake/alignment summary (ground only)
 */
public record TuningTelemetrySnapshot(String vehicleId, boolean ground, Metrics stockMetrics,
                                      Metrics tunedMetrics, CurveSeries powerCurve,
                                      CurveSeries suspensionCurve, CurveSeries corneringCurve,
                                      WheelBalanceSummary wheelBalance) {

    public TuningTelemetrySnapshot {
        vehicleId = vehicleId == null ? "" : vehicleId;
        stockMetrics = stockMetrics == null ? Metrics.EMPTY : stockMetrics;
        tunedMetrics = tunedMetrics == null ? Metrics.EMPTY : tunedMetrics;
        powerCurve = powerCurve == null ? CurveSeries.empty("m/s", "m/s\u00B2") : powerCurve;
        suspensionCurve = suspensionCurve == null
                ? CurveSeries.empty("s", "blocks") : suspensionCurve;
        corneringCurve = corneringCurve == null
                ? CurveSeries.empty("m/s", "G") : corneringCurve;
        wheelBalance = wheelBalance == null ? WheelBalanceSummary.EMPTY : wheelBalance;
    }

    /**
     * Simulated readouts. Ground fields are meaningful for ground vehicles and air fields for
     * aircraft; the unused half stays {@code 0} and is never rendered by the matching view.
     */
    public record Metrics(
            float topSpeedMps,
            float zeroTo100Seconds,
            float brakeDistance100To0,
            float maxLateralG,
            float handlingBalance,
            float cruiseSpeedMps,
            float climbOrThrustIndex,
            float rollRateDegPerSec,
            float pitchRateDegPerSec,
            float fuelEfficiencyIndex) {

        public static final Metrics EMPTY =
                new Metrics(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);

        public Metrics {
            topSpeedMps = nonNegative(topSpeedMps);
            zeroTo100Seconds = nonNegative(zeroTo100Seconds);
            brakeDistance100To0 = nonNegative(brakeDistance100To0);
            maxLateralG = nonNegative(maxLateralG);
            handlingBalance = Float.isFinite(handlingBalance)
                    ? Math.max(-1f, Math.min(1f, handlingBalance)) : 0f;
            cruiseSpeedMps = nonNegative(cruiseSpeedMps);
            climbOrThrustIndex = nonNegative(climbOrThrustIndex);
            rollRateDegPerSec = nonNegative(rollRateDegPerSec);
            pitchRateDegPerSec = nonNegative(pitchRateDegPerSec);
            fuelEfficiencyIndex = nonNegative(fuelEfficiencyIndex);
        }

        private static float nonNegative(float value) {
            return Float.isFinite(value) ? Math.max(0f, value) : 0f;
        }
    }

    /** One 28-point line chart: stock baseline and current tuning sampled on the same X grid. */
    public record CurveSeries(String xUnit, String yUnit, float xMin, float xMax,
                              float yMin, float yMax, float[] stockY, float[] tunedY) {

        public CurveSeries {
            xUnit = xUnit == null ? "" : xUnit;
            yUnit = yUnit == null ? "" : yUnit;
            stockY = stockY == null ? new float[0] : stockY.clone();
            tunedY = tunedY == null ? new float[0] : tunedY.clone();
            xMin = Float.isFinite(xMin) ? xMin : 0f;
            xMax = Float.isFinite(xMax) ? Math.max(xMin, xMax) : xMin;
            yMin = Float.isFinite(yMin) ? yMin : 0f;
            yMax = Float.isFinite(yMax) ? Math.max(yMin, yMax) : yMin;
        }

        /** Empty curve used by compatibility constructors. */
        public static CurveSeries empty(String xUnit, String yUnit) {
            return new CurveSeries(xUnit, yUnit, 0f, 1f, 0f, 1f,
                    new float[0], new float[0]);
        }

        /** {@return number of points in each series} */
        public int pointCount() {
            return Math.min(stockY.length, tunedY.length);
        }
    }

    /**
     * Four-wheel summary rendered as a top-down 2x2 diagram.
     *
     * <p>{@code drivetrainType} is {@code ""} when the pack does not declare an opt-in
     * {@code ground.drivetrain}; in that legacy case the two drive percentages stay {@code 0} and
     * the GUI must render a neutral "default" label instead of a fake adjustable 50/50 split.</p>
     *
     * @param frontDrivePercent front axle drive torque share (0..100)
     * @param rearDrivePercent  rear axle drive torque share (0..100)
     * @param frontBrakePercent front axle brake share (0..100)
     * @param rearBrakePercent  rear axle brake share (0..100)
     * @param frontCamberDeg    front camber in degrees
     * @param rearCamberDeg     rear camber in degrees
     * @param frontArbStiffness front anti-roll bar stiffness
     * @param rearArbStiffness  rear anti-roll bar stiffness
     * @param drivetrainType    {@code ""}, {@code "FWD"}, {@code "RWD"} or {@code "AWD"}
     */
    public record WheelBalanceSummary(float frontDrivePercent, float rearDrivePercent,
                                      float frontBrakePercent, float rearBrakePercent,
                                      float frontCamberDeg, float rearCamberDeg,
                                      float frontArbStiffness, float rearArbStiffness,
                                      String drivetrainType) {

        public static final WheelBalanceSummary EMPTY = new WheelBalanceSummary(
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, "");

        public WheelBalanceSummary {
            drivetrainType = normalizeDrivetrain(drivetrainType);
            frontDrivePercent = percentage(frontDrivePercent);
            rearDrivePercent = percentage(rearDrivePercent);
            frontBrakePercent = percentage(frontBrakePercent);
            rearBrakePercent = percentage(rearBrakePercent);
        }

        /** Legacy eight-component constructor for callers written before the drivetrain split. */
        public WheelBalanceSummary(float frontDrivePercent, float rearDrivePercent,
                                   float frontBrakePercent, float rearBrakePercent,
                                   float frontCamberDeg, float rearCamberDeg,
                                   float frontArbStiffness, float rearArbStiffness) {
            this(frontDrivePercent, rearDrivePercent, frontBrakePercent, rearBrakePercent,
                    frontCamberDeg, rearCamberDeg, frontArbStiffness, rearArbStiffness, "");
        }

        /** {@return true when the pack declares a drivetrain and the diagram may show torque shares} */
        public boolean hasDrivetrain() {
            return !drivetrainType.isEmpty();
        }

        private static String normalizeDrivetrain(String value) {
            if (value == null) {
                return "";
            }
            String upper = value.trim().toUpperCase(java.util.Locale.ROOT);
            return switch (upper) {
                case "FWD", "RWD", "AWD" -> upper;
                default -> "";
            };
        }

        private static float percentage(float value) {
            return Float.isFinite(value) ? Math.max(0f, Math.min(100f, value)) : 0f;
        }
    }
}
