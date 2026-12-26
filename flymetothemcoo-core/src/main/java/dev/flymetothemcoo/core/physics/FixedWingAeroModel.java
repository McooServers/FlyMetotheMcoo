package dev.flymetothemcoo.core.physics;

/**
 * Stateless fixed-wing simcade aerodynamics (Issue #14).
 *
 * <p>This is the single authoritative 20 Hz fixed-wing model used by
 * {@link AirPhysicsSolver#step}. Every value is computed with scalar arithmetic into the reusable
 * {@link FixedWingAeroState}, so the hot path allocates nothing. The coordinate convention follows
 * {@link AircraftAttitude} exactly:</p>
 *
 * <pre>
 *   q = R_y(-yaw) R_x(pitch) R_z(roll)
 *   forward = q * (0, 0, 1)   (positive pitch = nose down)
 *   up      = q * (0, 1, 0)   (positive roll = right wing down)
 *   right   = q * (-1, 0, 0)
 * </pre>
 *
 * <p>Signs are deliberately never mirrored here: {@code 45 deg} of right bank must produce a
 * horizontal acceleration towards {@code -X} at {@code yaw = 0}.</p>
 */
public final class FixedWingAeroModel {
    /** Fixed-wing simcade gravity in blocks per tick squared (0.05 = 20 m/s&sup2; at 20 Hz). */
    public static final double GRAVITY = 0.05;
    /**
     * Reference level-flight lift coefficient used to normalise every template.
     *
     * <p>Normalising by {@code cl0} itself would make near-symmetric aerobatic wings explode in
     * load factor and induced drag at a few degrees of AoA. A shared 0.36 baseline keeps the
     * physical scale comparable across templates; a template with a larger {@code cl0} uses its
     * own value as the baseline so level flight at the reference speed still carries exactly 1 G.</p>
     */
    public static final double REFERENCE_CL = 0.36;
    /** Authoritative simulation frequency. */
    public static final double TICKS_PER_SECOND = 20.0;
    /** Parasite drag coefficient at the reference speed. */
    public static final double BASE_DRAG_COEFFICIENT = 0.20;
    /** Additional drag caused by a fully stalled wing. */
    public static final double STALL_DRAG_COEFFICIENT = 0.55;
    /** Side-slip drag quadratic coefficient. */
    public static final double SIDESLIP_DRAG_COEFFICIENT = 0.60;
    /** Dynamic-pressure soft cap; lift may never exceed maxLiftG but softens above the reference. */
    public static final double DYNAMIC_PRESSURE_CAP = 3.0;
    /** Fraction of the stall angle used as the negative (inverted) critical angle. */
    public static final double NEGATIVE_STALL_RATIO = 0.70;

    private static final double EPSILON = 1.0E-6;
    private static final double RADIANS_PER_DEGREE = Math.PI / 180.0;
    private static final double DEGREES_PER_RADIAN = 180.0 / Math.PI;
    /** Converts a side-slip velocity in blocks/tick into a lateral correction acceleration. */
    private static final double SIDE_FORCE_ACCEL_SCALE = 0.0025;

    private FixedWingAeroModel() {
    }

    /**
     * Advances one fixed-wing tick in place.
     *
     * <p>The produced {@link FixedWingAeroState#accelX()}/{@code accelY}/{@code accelZ} already
     * contain gravity plus thrust, lift, drag and side force; the solver only adds them to the
     * world velocity. Angular rates are written separately so the solver can apply them through
     * {@link AircraftAttitude#step(double, double, double)} in body-axis mode.</p>
     *
     * @param config       validated pack configuration
     * @param state        reusable state/telemetry object to update
     * @param vx           world velocity X in blocks/tick
     * @param vy           world velocity Y in blocks/tick
     * @param vz           world velocity Z in blocks/tick
     * @param yaw          current yaw in degrees
     * @param pitch        current pitch in degrees (positive = nose down)
     * @param roll         current roll in degrees (positive = right wing down)
     * @param pitchInput   pilot pitch input, negative = nose up
     * @param yawInput     pilot yaw input, positive = right yaw
     * @param rollInput    pilot roll input, positive = right roll
     * @param thrustAccel  engine thrust acceleration along the nose, blocks/tick&sup2;
     * @param assist       true only in native mode with assists enabled
     * @param windX        wind velocity X in blocks/tick
     * @param windY        wind velocity Y in blocks/tick
     * @param windZ        wind velocity Z in blocks/tick
     */
    public static void step(FixedWingAeroConfig config, FixedWingAeroState state,
                            double vx, double vy, double vz,
                            float yaw, float pitch, float roll,
                            float pitchInput, float yawInput, float rollInput,
                            float thrustAccel, boolean assist,
                            double windX, double windY, double windZ) {
        step(config, state, vx, vy, vz, yaw, pitch, roll, pitchInput, yawInput, rollInput,
                thrustAccel, assist, windX, windY, windZ,
                config.yawResponse() * 2.5, config.pitchResponse() * 5.0,
                config.rollResponse() * 8.0);
    }

    /**
     * Advances one fixed-wing tick with explicit pack-declared maximum angular rates.
     *
     * <p>The solver passes {@code YAW_SPEED}, {@code PITCH_SPEED} and
     * {@code AdvancedControls.rollRate(ROLL_FACTOR)} so the physical authority matches the
     * {@code FlightControlCapabilities} contract reported to external flight-control mods. The
     * template responses only shape how quickly the rate is approached, never the ceiling.</p>
     *
     * @param config       validated pack configuration
     * @param state        reusable state/telemetry object to update
     * @param vx           world velocity X in blocks/tick
     * @param vy           world velocity Y in blocks/tick
     * @param vz           world velocity Z in blocks/tick
     * @param yaw          current yaw in degrees
     * @param pitch        current pitch in degrees (positive = nose down)
     * @param roll         current roll in degrees (positive = right wing down)
     * @param pitchInput   pilot pitch input, negative = nose up
     * @param yawInput     pilot yaw input, positive = right yaw
     * @param rollInput    pilot roll input, positive = right roll
     * @param thrustAccel  engine thrust acceleration along the nose, blocks/tick&sup2;
     * @param assist       true only in native mode with assists enabled
     * @param windX        wind velocity X in blocks/tick
     * @param windY        wind velocity Y in blocks/tick
     * @param windZ        wind velocity Z in blocks/tick
     * @param maxYawRate   maximum yaw rate in degrees per tick, positive
     * @param maxPitchRate maximum pitch rate in degrees per tick, positive
     * @param maxRollRate  maximum roll rate in degrees per tick, positive
     */
    public static void step(FixedWingAeroConfig config, FixedWingAeroState state,
                            double vx, double vy, double vz,
                            float yaw, float pitch, float roll,
                            float pitchInput, float yawInput, float rollInput,
                            float thrustAccel, boolean assist,
                            double windX, double windY, double windZ,
                            double maxYawRate, double maxPitchRate, double maxRollRate) {
        double cy = Math.cos(yaw * RADIANS_PER_DEGREE);
        double sy = Math.sin(yaw * RADIANS_PER_DEGREE);
        double cp = Math.cos(pitch * RADIANS_PER_DEGREE);
        double sp = Math.sin(pitch * RADIANS_PER_DEGREE);
        double cr = Math.cos(roll * RADIANS_PER_DEGREE);
        double sr = Math.sin(roll * RADIANS_PER_DEGREE);

        // Body axes in world space (AircraftAttitude / R_y(-yaw) R_x(pitch) R_z(roll)).
        double fx = -sy * cp;
        double fy = -sp;
        double fz = cy * cp;
        double ux = -cy * sr - sy * sp * cr;
        double uy = cp * cr;
        double uz = -sy * sr + cy * sp * cr;
        double rx = -cr * cy + sr * sp * sy;
        double ry = -sr * cp;
        double rz = -cr * sy - sr * sp * cy;

        double relX = vx - windX;
        double relY = vy - windY;
        double relZ = vz - windZ;
        double speed = Math.sqrt(relX * relX + relY * relY + relZ * relZ);

        double vf = relX * fx + relY * fy + relZ * fz;
        double vu = relX * ux + relY * uy + relZ * uz;
        double vr = relX * rx + relY * ry + relZ * rz;

        double alpha = Math.toDegrees(Math.atan2(-vu, Math.max(Math.abs(vf), EPSILON)));
        double beta = Math.toDegrees(Math.atan2(vr,
                Math.max(Math.sqrt(vf * vf + vu * vu), EPSILON)));
        double speedMps = speed * TICKS_PER_SECOND;

        double positiveStall = config.stallAoaDeg();
        double negativeStall = -positiveStall * NEGATIVE_STALL_RATIO;
        double stallFactor;
        if (alpha > positiveStall) {
            stallFactor = smoothStep(clamp((alpha - positiveStall) / (positiveStall * 1.10), 0, 1));
        } else if (alpha < negativeStall) {
            stallFactor = smoothStep(clamp((negativeStall - alpha) / (positiveStall * 0.80), 0, 1));
        } else {
            stallFactor = 0.0;
        }
        boolean stalling = stallFactor > 0.0;

        double linearCl = alpha >= 0.0
                ? config.cl0() + config.liftSlope() * alpha
                : config.cl0() + config.liftSlope() * config.invertedLiftRatio() * alpha;
        double cl = linearCl;
        if (stallFactor > 0.0) {
            double peak = alpha >= 0.0
                    ? config.cl0() + config.liftSlope() * positiveStall
                    : config.cl0() + config.liftSlope() * config.invertedLiftRatio() * negativeStall;
            double floor = peak * config.postStallLiftFloor();
            double ease = 0.5 - 0.5 * Math.cos(Math.PI * stallFactor);
            cl = linearCl + (floor - linearCl) * ease;
        }

        double qDyn = dynamicPressure(speedMps, config.referenceSpeed());
        double clRef = referenceCl(config);
        double clRatio = cl / clRef;
        double liftAccel = GRAVITY * qDyn * clRatio;
        double maxLiftAccel = config.maxLiftG() * GRAVITY;
        liftAccel = Math.max(-maxLiftAccel, Math.min(maxLiftAccel, liftAccel));

        // Lift direction: body up projected perpendicular to the relative airflow.
        double lx = ux;
        double ly = uy;
        double lz = uz;
        double vhx = 0.0;
        double vhy = 0.0;
        double vhz = 0.0;
        double betaSin = 0.0;
        if (speed > EPSILON) {
            vhx = relX / speed;
            vhy = relY / speed;
            vhz = relZ / speed;
            double upDot = ux * vhx + uy * vhy + uz * vhz;
            lx = ux - upDot * vhx;
            ly = uy - upDot * vhy;
            lz = uz - upDot * vhz;
            double liftLength = Math.sqrt(lx * lx + ly * ly + lz * lz);
            if (liftLength > EPSILON) {
                lx /= liftLength;
                ly /= liftLength;
                lz /= liftLength;
            } else {
                lx = ux;
                ly = uy;
                lz = uz;
            }
            betaSin = vr / speed;
        }

        double dragAccel = GRAVITY * qDyn * BASE_DRAG_COEFFICIENT;
        dragAccel += GRAVITY * qDyn * config.inducedDrag() * clRatio * clRatio;
        dragAccel += GRAVITY * qDyn * SIDESLIP_DRAG_COEFFICIENT * betaSin * betaSin;
        dragAccel += GRAVITY * STALL_DRAG_COEFFICIENT * stallFactor;
        dragAccel = Math.min(dragAccel, GRAVITY * 4.0);

        // Side force: damps lateral skid; the knife-edge coefficient adds fuselage lift at 90 deg.
        double sideX = 0.0;
        double sideY = 0.0;
        double sideZ = 0.0;
        if (speed > EPSILON) {
            double rightDot = rx * vhx + ry * vhy + rz * vhz;
            sideX = rx - rightDot * vhx;
            sideY = ry - rightDot * vhy;
            sideZ = rz - rightDot * vhz;
            double sideLength = Math.sqrt(sideX * sideX + sideY * sideY + sideZ * sideZ);
            if (sideLength > EPSILON) {
                sideX /= sideLength;
                sideY /= sideLength;
                sideZ /= sideLength;
            }
            double knifeBoost = 1.0 + Math.abs(sr) * config.knifeEdgeLift() * 2.0;
            double sideAccel = -vr * TICKS_PER_SECOND * config.sideForceGain()
                    * SIDE_FORCE_ACCEL_SCALE * knifeBoost;
            sideX *= sideAccel;
            sideY *= sideAccel;
            sideZ *= sideAccel;
        }

        double ax = lx * liftAccel - vhx * dragAccel + sideX + fx * thrustAccel;
        double ay = ly * liftAccel - vhy * dragAccel + sideY + fy * thrustAccel - GRAVITY;
        double az = lz * liftAccel - vhz * dragAccel + sideZ + fz * thrustAccel;
        state.setAcceleration(ax, ay, az);

        updateRates(config, state, speedMps, alpha, roll, pitchInput, yawInput, rollInput,
                assist, stallFactor, clRef, maxYawRate, maxPitchRate, maxRollRate);
        state.setTelemetry((float) speedMps, (float) alpha, (float) beta,
                (float) (liftAccel / GRAVITY), (float) stallFactor, stalling);
    }

    // ------------------------------------------------------------------ rates

    private static void updateRates(FixedWingAeroConfig config, FixedWingAeroState state,
                                    double speedMps, double alpha, float roll,
                                    float pitchInput, float yawInput, float rollInput,
                                    boolean assist, double stallFactor, double clRef,
                                    double maxYawRate, double maxPitchRate,
                                    double maxRollRate) {
        double authority = speedAuthority(config, speedMps);

        double targetRoll;
        double targetPitch;
        double targetYaw;
        if (!assist) {
            // Advanced independent axes and the no-assist control case: pure rate command.
            targetRoll = rollInput * maxRollRate * authority;
            targetPitch = pitchInput * maxPitchRate * authority;
            targetYaw = yawInput * maxYawRate * authority;
        } else {
            // Native keyboard/mouse mode: steer becomes a desired bank angle; four guard rails
            // keep the aircraft naturally trimmed without fighting the pilot.
            double maxBank = Math.min(60.0, 25.0 + config.rollResponse() * 70.0);
            double bankTarget = rollInput * maxBank;
            double bankError = bankTarget - roll;
            double level = config.assistAutoLevel();
            double bankGain = Math.abs(rollInput) > 1.0E-4 ? 0.12
                    : 0.09 * (level <= 0.0 ? 0.0 : (1.25 * level / (level + 0.25)));
            targetRoll = clamp(bankError * bankGain, -maxRollRate * authority,
                    maxRollRate * authority);
            targetPitch = pitchInput * maxPitchRate * authority;
            targetYaw = yawInput * maxYawRate * authority * 0.35;

            // (1) level-flight auto trim: raise AoA just enough to carry the banked weight.
            if (Math.abs(roll) < 60.0 && Math.abs(pitchInput) < 0.5
                    && Math.abs(alpha) < config.stallAoaDeg()) {
                double cosRoll = Math.max(0.25, Math.abs(Math.cos(roll * RADIANS_PER_DEGREE)));
                double q = Math.max(0.25, dynamicPressure(speedMps, config.referenceSpeed()));
                double requiredLift = 1.0 / (cosRoll * q);
                double targetCl = clRef * clamp(requiredLift, 0.4, 2.5);
                double targetAoa = clamp((targetCl - config.cl0()) / config.liftSlope(),
                        -2.0, config.stallAoaDeg() * 0.80);
                targetPitch -= (targetAoa - alpha) * config.assistAutoTrim() * 0.20;
            }
            // (2) angle-of-attack cushion: bleed off excessive nose-up before the stall. At
            // cushion == 0 (disabled by tuning) the pilot keeps raw unrestricted pull. Values
            // above the stock band (0.85) unlock a progressively earlier, smooth soft guard so
            // maxing the assist slider noticeably caps slow-flight AoA without violent porpoising.
            double cushion = config.assistAoaCushion();
            if (cushion > 1.0E-4) {
                double strongCushion = clamp((cushion - 0.85) / 0.15, 0.0, 1.0);
                double cushionStart = config.stallAoaDeg() * (0.65 - 0.25 * strongCushion);
                if (alpha > cushionStart) {
                    double urgency = clamp((alpha - cushionStart)
                            / Math.max(1.0, config.stallAoaDeg() - cushionStart), 0.0, 1.0);
                    targetPitch += urgency * cushion * (0.30 + 1.50 * strongCushion);
                    if (pitchInput < 0f) {
                        targetPitch *= Math.max(0.0,
                                1.0 - urgency * cushion * (0.45 + 0.55 * strongCushion));
                    }
                }
            }
            // (3) hidden coordinated turn: yaw with the bank instead of skidding sideways.
            if (Math.abs(roll) > 1.0 && speedMps > 1.0) {
                double speedTick = Math.max(0.02, speedMps / TICKS_PER_SECOND);
                double coordinated = Math.toDegrees(
                        Math.tan(roll * RADIANS_PER_DEGREE) * GRAVITY / speedTick);
                targetYaw += coordinated * config.assistCoordTurn();
            }
        }

        if (stallFactor > 0.0) {
            double cancelled = clamp(-pitchInput, 0.0, 1.0);
            targetPitch += config.stallNoseDrop() * stallFactor * 0.35 * (1.0 - 0.70 * cancelled);
        }

        double rollApproach = clamp(0.12 + config.rollResponse() * 0.55, 0.08, 0.95);
        double pitchApproach = clamp(0.12 + config.pitchResponse() * 0.55, 0.08, 0.95);
        double yawApproach = clamp(0.12 + config.yawResponse() * 0.55, 0.08, 0.95);

        double omegaRoll = state.omegaRollDegPerTick();
        double omegaPitch = state.omegaPitchDegPerTick();
        double omegaYaw = state.omegaYawDegPerTick();

        if (!assist && Math.abs(rollInput) < 1.0E-4) {
            omegaRoll *= 1.0 - config.angularDamping() * 0.30;
        } else {
            omegaRoll += (targetRoll - omegaRoll) * rollApproach;
        }
        if (!assist && Math.abs(pitchInput) < 1.0E-4 && stallFactor <= 0.0) {
            omegaPitch *= 1.0 - config.angularDamping() * 0.30;
        } else {
            omegaPitch += (targetPitch - omegaPitch) * pitchApproach;
        }
        if (!assist && Math.abs(yawInput) < 1.0E-4) {
            omegaYaw *= 1.0 - config.angularDamping() * 0.30;
        } else {
            omegaYaw += (targetYaw - omegaYaw) * yawApproach;
        }
        state.setRates(omegaYaw, omegaPitch, omegaRoll);
    }

    /** @return the shared level-flight CL baseline, never below {@link #REFERENCE_CL} */
    static double referenceCl(FixedWingAeroConfig config) {
        return Math.max(REFERENCE_CL, config.cl0());
    }

    /**
     * Speed authority curve: smooth low-speed falloff, peak 1.0 at corner speed, then convergence
     * to the template's high-speed authority.
     */
    static double speedAuthority(FixedWingAeroConfig config, double speedMps) {
        double ratio = speedMps / Math.max(1.0, config.cornerSpeed());
        if (ratio <= 0.0) {
            return 0.18;
        }
        if (ratio < 1.0) {
            return 0.18 + 0.82 * smoothStep(ratio);
        }
        double high = clamp((ratio - 1.0) / 1.5, 0.0, 1.0);
        return 1.0 + (config.highSpeedAuthority() - 1.0) * smoothStep(high);
    }

    /** Dynamic-pressure factor that stays linear below the reference speed and soft-caps above. */
    static double dynamicPressure(double speedMps, float referenceSpeed) {
        double reference = Math.max(1.0, referenceSpeed);
        double ratio = speedMps / reference;
        double raw = ratio * ratio;
        if (raw <= 1.0) {
            return Math.max(0.0, raw);
        }
        double over = (raw - 1.0) / (DYNAMIC_PRESSURE_CAP - 1.0);
        return 1.0 + (DYNAMIC_PRESSURE_CAP - 1.0) * (1.0 - Math.exp(-over));
    }

    private static double smoothStep(double value) {
        double t = clamp(value, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}
