package dev.flymetothemcoo.adapter262.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.flymetothemcoo.adapter262.definition.LoadedPack;
import dev.flymetothemcoo.adapter262.definition.PackZipLoader;
import dev.flymetothemcoo.core.VehicleDefinition;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.physics.AxleGrip;
import dev.flymetothemcoo.core.physics.DriveLayout;
import dev.flymetothemcoo.core.physics.GroundImpactRules;
import dev.flymetothemcoo.core.physics.GroundMoveResolver;
import dev.flymetothemcoo.core.physics.GroundPhysicsConfig;
import dev.flymetothemcoo.core.physics.GroundPhysicsSolver;
import dev.flymetothemcoo.core.physics.GroundProfile;
import dev.flymetothemcoo.core.physics.GroundStateSnapshot;
import dev.flymetothemcoo.core.physics.GroundStepResolver;
import dev.flymetothemcoo.core.physics.GroundTerrainSample;
import dev.flymetothemcoo.core.physics.GroundTuningAxes;
import dev.flymetothemcoo.core.physics.OfficialTuningPresets;
import dev.flymetothemcoo.core.physics.SweptBlockCollision;
import dev.flymetothemcoo.core.physics.TireType;
import dev.flymetothemcoo.core.physics.TuningResolver;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.flymetothemcoo.core.physics.VehiclePhysicsState;
import dev.flymetothemcoo.core.physics.VehicleTuning;
import dev.flymetothemcoo.core.physics.WheelFeedback;
import dev.flymetothemcoo.core.physics.GroundSolverProbe;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * End-to-end stress simulation of all five local ground vehicle packs.
 *
 * <p>The five archives are loaded through the real {@code PackZipLoader} / {@code DefinitionLoader}
 * pipeline and driven through the production {@link GroundPhysicsSolver},
 * {@link GroundMoveResolver}, {@link GroundStepResolver} and
 * {@link VehicleGroundRuntime#assembleFourWheelSample} sampling paths. Every scenario prints a
 * structured {@code REALPACK_METRIC} line so failures can be audited from the test log. Missing
 * local {@code 载具包/} directories (CI checkouts) skip the real-pack tests gracefully.</p>
 */
class GroundRealPacksFullSimulationTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("GroundRealPacksFullSimulationTest");
    private static final double GROUND_Y = 64.0;
    private static final float TICK_SECONDS = 0.05f;
    private static final float KMPH_PER_MPS = 3.6f;
    private static final float KMH_60_MPS = 60f / KMPH_PER_MPS;
    private static final float KMH_100_MPS = 100f / KMPH_PER_MPS;

    private static final List<PackSpec> SPECS = List.of(
            new PackSpec("福特野马65_v1.1.1.zip", "MustangStreet",
                    "ford_mustang_65:mustang_65", GroundProfile.STREET, 0.5f, DriveLayout.Type.RWD,
                    TireType.ROAD),
            new PackSpec("福特野马65赛道版_v1.1.1.zip", "MustangTrack",
                    "ford_mustang_65_race:mustang_65_race", GroundProfile.RACE, 0.0f,
                    DriveLayout.Type.RWD, TireType.RACE),
            new PackSpec("侏罗纪公园吉普_v1.1.1.zip", "Jeep",
                    "jurassic_park_jeep:jurassic_park_jeep", GroundProfile.OFFROAD, 1.0f,
                    DriveLayout.Type.AWD, TireType.OFFROAD),
            new PackSpec("silvia_s15_v1.0.8.zip", "SilviaS15",
                    "silvia_s15:mona", GroundProfile.RACE, 0.0f, DriveLayout.Type.RWD,
                    TireType.RACE),
            new PackSpec("验证样包/地面小车.zip", "GroundCart",
                    "example_ground:ground_cart", GroundProfile.STREET, 0.5f, null,
                    TireType.DEFAULT));

    private static List<Pack> CACHE;

    @BeforeAll
    static void bootstrapGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private record PackSpec(String relativePath, String label, String definitionId,
                            GroundProfile profile, float stepHeight, DriveLayout.Type drivetrain,
                            TireType tireType) {
    }

    private static final class Pack {
        final PackSpec spec;
        final Path archive;
        final VehicleDefinition definition;
        final GroundPhysicsConfig config;

        Pack(PackSpec spec, Path archive, VehicleDefinition definition) {
            this.spec = spec;
            this.archive = archive;
            this.definition = definition;
            this.config = definition.groundPhysics();
        }

        String label() {
            return spec.label();
        }

        float width() {
            return definition.hitbox().width();
        }

        float height() {
            return definition.hitbox().height();
        }

        @Override
        public String toString() {
            return spec.label();
        }
    }

    private record DriveOutcome(double x, double y, double z, float yaw, double maxY,
                                double maxNoseZ, double maxSpeedMps, int blockedTicks,
                                int damageTicks, int steppedTicks, int frozenTicks,
                                double maxStepDistance, double lastStepDistance,
                                double maxSingleClimb) {
    }

    private record SurfaceCase(String label, BlockState block, TireType.Surface surfaceType,
                               boolean raining, float rain) {
        float expectedGrip(TireType tireType) {
            float dry = tireType.grip(surfaceType);
            return raining && rain > 0f ? AxleGrip.wetGrip(dry, rain) : dry;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // A. Real pack loading through the real loader pipeline
    // ---------------------------------------------------------------------------------------------

    @Test
    void allFiveRealPacksLoadThroughTheRealLoaderPipeline() {
        List<Pack> packs = packs();
        assertEquals(5, packs.size());
        for (int index = 0; index < packs.size(); index++) {
            Pack pack = packs.get(index);
            PackSpec spec = SPECS.get(index);
            assertEquals(spec.definitionId(), pack.definition.id());
            assertSame(VehicleType.GROUND, pack.definition.type());
            assertNotNull(pack.config, pack.label() + " must resolve ground physics");
            assertSame(spec.profile(), pack.config.profile(), pack.label() + " profile");
            assertSame(spec.tireType(), pack.config.tireType(), pack.label() + " tire type");
            assertEquals(spec.stepHeight(), pack.config.stepHeight(), 1.0E-6f,
                    pack.label() + " step height");
            if (spec.drivetrain() == null) {
                assertEquals(null, pack.config.drivetrain(),
                        pack.label() + " must keep an undeclared drivetrain null");
            } else {
                assertNotNull(pack.config.drivetrain(),
                        pack.label() + " must declare a drivetrain");
                assertSame(spec.drivetrain(), pack.config.drivetrain().type(),
                        pack.label() + " drivetrain layout");
            }
        }
        Pack cart = packs.get(4);
        assertEquals(28.0f, cart.config.maxForwardSpeed(), 1.0E-6f,
                "ground cart without a ground section falls back to STREET defaults");
        Pack silvia = packs.get(3);
        assertEquals(39.0f, silvia.config.maxForwardSpeed(), 1.0E-6f);
        assertEquals(7.1f, silvia.config.acceleration(), 1.0E-6f);
        System.out.println("REALPACK_METRIC scenario=load packs=" + packs.size()
                + " ids=" + packs.stream().map(p -> p.definition.id()).toList());
    }

    // ---------------------------------------------------------------------------------------------
    // 1. Start-up acceleration, smooth monotonic climb and top-speed convergence
    // ---------------------------------------------------------------------------------------------

    @Test
    void startupAccelerationAndTopSpeedConvergeSmoothly() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundPhysicsSolver car = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            GroundTerrainSample flat = flatSample(GROUND_Y);
            double previous = 0.0;
            double maxSpeed = 0.0;
            double maxDrop = 0.0;
            double maxPitch = 0.0;
            double maxSingleStep = 0.0;
            int tick60 = -1;
            int tick100 = -1;
            boolean monotonic = true;
            for (int tick = 0; tick < 200; tick++) {
                car.step(input(tick, 1f, 0f, false, false, false, false, flat));
                assertFinite(car, pack, "accel tick " + tick);
                double speed = car.groundState().speedMps();
                double delta = speed - previous;
                if (delta < -maxDrop) {
                    maxDrop = -delta;
                }
                if (speed < previous - 1.0E-4) {
                    monotonic = false;
                }
                if (delta > maxSingleStep) {
                    maxSingleStep = delta;
                }
                maxSpeed = Math.max(maxSpeed, speed);
                maxPitch = Math.max(maxPitch, Math.abs(car.pitch()));
                if (tick60 < 0 && speed >= KMH_60_MPS) {
                    tick60 = tick + 1;
                }
                if (tick100 < 0 && speed >= KMH_100_MPS) {
                    tick100 = tick + 1;
                }
                assertTrue(speed <= config.maxForwardSpeed() * 1.005 + 1.0E-4,
                        pack.label() + " exceeded maxForwardSpeed at tick " + tick + ": " + speed);
                previous = speed;
            }
            double top = car.groundState().speedMps();
            assertTrue(monotonic, pack.label() + " acceleration speed dropped by " + maxDrop);
            assertTrue(tick60 > 0, pack.label() + " never reached 60 km/h");
            boolean canReach100 = config.maxForwardSpeed() >= KMH_100_MPS;
            if (canReach100) {
                assertTrue(tick100 > 0, pack.label() + " never reached 100 km/h");
            } else {
                assertEquals(-1, tick100, pack.label() + " cannot reach 100 km/h");
            }
            assertTrue(top >= config.maxForwardSpeed() - 0.05,
                    pack.label() + " did not converge to its top speed: " + top + " < "
                            + config.maxForwardSpeed());
            assertTrue(maxSpeed <= config.maxForwardSpeed() * 1.005 + 1.0E-4,
                    pack.label() + " top speed overshoot: " + maxSpeed);
            assertTrue(maxPitch <= config.maxPitchDeg() + 1.0E-3,
                    pack.label() + " pitch exceeded its clamp: " + maxPitch);
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=accel pack=%s t60_ticks=%d t100_ticks=%d "
                            + "top_mps=%.3f max_mps=%.3f max_drop=%.4f max_pitch=%.3f "
                            + "max_dv=%.3f",
                    pack.label(), tick60, tick100, top, maxSpeed, maxDrop, maxPitch, maxSingleStep));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Full braking, reverse, and standstill handbrake + full lock
    // ---------------------------------------------------------------------------------------------

    @Test
    void fullBrakingReverseAndStandstillHandbrakeDoNotSpin() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundPhysicsSolver car = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            GroundTerrainSample flat = flatSample(GROUND_Y);
            int seq = 0;
            for (int tick = 0; tick < 600; tick++) {
                car.step(input(seq++, 1f, 0f, false, false, false, false, flat));
                if (car.groundState().forwardSpeedMps() >= config.maxForwardSpeed() - 0.05) {
                    break;
                }
            }
            double topBeforeBrake = car.groundState().forwardSpeedMps();
            assertTrue(topBeforeBrake >= config.maxForwardSpeed() - 0.1,
                    pack.label() + " failed to reach top speed before braking: " + topBeforeBrake);
            double previous = topBeforeBrake;
            int stopTicks = -1;
            double minForward = Double.POSITIVE_INFINITY;
            double maxStopJitter = 0.0;
            for (int tick = 0; tick < 400; tick++) {
                car.step(input(seq++, 0f, 0f, true, false, false, false, flat));
                assertFinite(car, pack, "brake tick " + tick);
                double forward = car.groundState().forwardSpeedMps();
                minForward = Math.min(minForward, forward);
                assertTrue(forward <= previous + 1.0E-3,
                        pack.label() + " braking speed increased at tick " + tick + ": "
                                + previous + " -> " + forward);
                assertTrue(forward >= -0.05,
                        pack.label() + " braking overshot into reverse: " + forward);
                previous = forward;
                if (forward <= 0.05) {
                    stopTicks = tick + 1;
                    break;
                }
            }
            assertTrue(stopTicks > 0, pack.label() + " never stopped under foot brake");
            assertTrue(minForward >= -0.05,
                    pack.label() + " reversed during braking: " + minForward);
            for (int tick = 0; tick < 20; tick++) {
                car.step(input(seq++, 0f, 0f, true, false, false, false, flat));
                double v = Math.abs(car.groundState().forwardSpeedMps());
                maxStopJitter = Math.max(maxStopJitter, v);
            }
            assertTrue(maxStopJitter <= 0.02,
                    pack.label() + " jittered while held at rest on the brake: " + maxStopJitter);

            // Reverse from standstill to maxReverseSpeed.
            double reverseTop = 0.0;
            for (int tick = 0; tick < 500; tick++) {
                car.step(input(seq++, -1f, 0f, false, false, false, false, flat));
                assertFinite(car, pack, "reverse tick " + tick);
                double forward = car.groundState().forwardSpeedMps();
                assertTrue(forward >= -config.maxReverseSpeed() * 1.005 - 1.0E-4,
                        pack.label() + " exceeded maxReverseSpeed: " + forward);
                reverseTop = Math.min(reverseTop, forward);
                if (forward <= -config.maxReverseSpeed() + 0.05) {
                    break;
                }
            }
            assertTrue(reverseTop <= -config.maxReverseSpeed() + 0.1,
                    pack.label() + " did not reach maxReverseSpeed: " + reverseTop + " vs "
                            + config.maxReverseSpeed());

            // Stop and hold handbrake + full steering lock at standstill.
            for (int tick = 0; tick < 500; tick++) {
                car.step(input(seq++, 0f, 0f, true, false, false, false, flat));
                if (Math.abs(car.groundState().forwardSpeedMps()) <= 0.02) {
                    break;
                }
            }
            double standstillSpeed = Math.abs(car.groundState().forwardSpeedMps());
            assertTrue(standstillSpeed <= 0.05,
                    pack.label() + " did not stop before handbrake test: " + standstillSpeed);
            float yawBeforeA = car.yaw();
            double xBeforeA = car.x();
            double zBeforeA = car.z();
            double maxHandbrakeSpeedA = 0.0;
            for (int tick = 0; tick < 40; tick++) {
                car.step(input(seq++, 0f, 1f, false, true, false, false, flat));
                maxHandbrakeSpeedA = Math.max(maxHandbrakeSpeedA, car.groundState().speedMps());
            }
            double yawDeltaA = Math.abs(wrapDegrees(car.yaw() - yawBeforeA));
            double slideA = Math.hypot(car.x() - xBeforeA, car.z() - zBeforeA);
            assertTrue(yawDeltaA < 0.05,
                    pack.label() + " handbrake + A rotated at standstill: " + yawDeltaA);
            assertTrue(slideA < 0.01 && maxHandbrakeSpeedA < 0.01,
                    pack.label() + " handbrake + A slid at standstill: slide=" + slideA
                            + " speed=" + maxHandbrakeSpeedA);
            float yawBeforeD = car.yaw();
            double xBeforeD = car.x();
            double zBeforeD = car.z();
            double maxHandbrakeSpeedD = 0.0;
            for (int tick = 0; tick < 40; tick++) {
                car.step(input(seq++, 0f, -1f, false, true, false, false, flat));
                maxHandbrakeSpeedD = Math.max(maxHandbrakeSpeedD, car.groundState().speedMps());
            }
            double yawDeltaD = Math.abs(wrapDegrees(car.yaw() - yawBeforeD));
            double slideD = Math.hypot(car.x() - xBeforeD, car.z() - zBeforeD);
            assertTrue(yawDeltaD < 0.05,
                    pack.label() + " handbrake + D rotated at standstill: " + yawDeltaD);
            assertTrue(slideD < 0.01 && maxHandbrakeSpeedD < 0.01,
                    pack.label() + " handbrake + D slid at standstill: slide=" + slideD
                            + " speed=" + maxHandbrakeSpeedD);
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=brake_reverse_handbrake pack=%s top_before=%.3f "
                            + "stop_ticks=%d min_forward=%.4f stop_jitter=%.4f reverse_top=%.3f "
                            + "hb_yaw_a=%.5f hb_yaw_d=%.5f hb_slide=%.5f",
                    pack.label(), topBeforeBrake, stopTicks, minForward, maxStopJitter,
                    reverseTop, yawDeltaA, yawDeltaD, Math.max(slideA, slideD)));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Launch control lifecycle for W + Shift and W + Space
    // ---------------------------------------------------------------------------------------------

    @Test
    void launchControlFullLifecycleAndCancellation() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundTerrainSample flat = flatSample(GROUND_Y);
            for (boolean useHandbrake : new boolean[] {true, false}) {
                String channel = useHandbrake ? "W+Shift" : "W+Space";
                GroundPhysicsSolver car = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
                int seq = 0;
                double startX = car.x();
                double startZ = car.z();
                double wheelSpin0 = car.groundState().wheelSpinDeg();
                for (int tick = 0; tick < 60; tick++) {
                    car.step(input(seq++, 1f, 0f, !useHandbrake, useHandbrake, false, false,
                            flat));
                    assertFinite(car, pack, "launch charge " + channel + " tick " + tick);
                }
                float charge = car.launchCharge();
                assertTrue(charge >= 0.999f, pack.label() + " " + channel
                        + " failed to reach full launch charge: " + charge);
                assertEquals(charge, car.groundState().launchCharge(), 1.0E-6f,
                        pack.label() + " launchCharge telemetry mismatch");
                double heldDistance = Math.hypot(car.x() - startX, car.z() - startZ);
                assertTrue(heldDistance < 0.02,
                        pack.label() + " " + channel + " moved while charging: " + heldDistance);
                assertTrue(car.groundState().speedMps() < 0.01,
                        pack.label() + " " + channel + " gained speed while charging");
                double spinDelta = car.groundState().wheelSpinDeg() - wheelSpin0;
                assertTrue(Math.abs(spinDelta) > 20.0,
                        pack.label() + " " + channel + " did not spin the wheels: " + spinDelta);
                float chargeFull = charge;
                double launchSpeed = config.maxForwardSpeed() * config.launchSpeedRatio()
                        * chargeFull;
                car.step(input(seq++, 1f, 0f, false, false, false, false, flat));
                double releaseSpeed = car.groundState().forwardSpeedMps();
                assertEquals(0f, car.launchCharge(), 1.0E-6f,
                        pack.label() + " " + channel
                                + " release must clear launchCharge immediately");
                assertEquals(0f, car.groundState().launchCharge(), 1.0E-6f);
                assertTrue(releaseSpeed >= launchSpeed * 0.98,
                        pack.label() + " " + channel + " release did not launch: " + releaseSpeed
                                + " expected >= " + launchSpeed);
                assertTrue(releaseSpeed <= config.maxForwardSpeed() * 1.005 + 1.0E-4,
                        pack.label() + " " + channel + " launch overshot top speed: "
                                + releaseSpeed);
                double maxAfter = releaseSpeed;
                for (int tick = 0; tick < 80; tick++) {
                    car.step(input(seq++, 1f, 0f, false, false, false, false, flat));
                    assertFinite(car, pack, "launch after " + channel + " tick " + tick);
                    assertEquals(0f, car.launchCharge(), 1.0E-6f,
                            pack.label() + " " + channel + " recharged while driving");
                    maxAfter = Math.max(maxAfter, car.groundState().speedMps());
                    assertTrue(car.groundState().speedMps()
                                    <= config.maxForwardSpeed() * 1.005 + 1.0E-4,
                            pack.label() + " " + channel + " exceeded top speed after launch");
                }
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=launch pack=%s channel=%s charge=%.3f "
                                + "held_dist=%.5f spin_delta=%.2f launch_speed=%.3f "
                                + "release_speed=%.3f max_after=%.3f",
                        pack.label(), channel, charge, heldDistance, spinDelta, launchSpeed,
                        releaseSpeed, maxAfter));

                // Halfway throttle-lift cancellation on a fresh car.
                GroundPhysicsSolver cancel = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
                int cancelSeq = 0;
                for (int tick = 0; tick < 15; tick++) {
                    cancel.step(input(cancelSeq++, 1f, 0f, !useHandbrake, useHandbrake, false,
                            false, flat));
                }
                float halfway = cancel.launchCharge();
                assertTrue(halfway > 0.3f && halfway < 0.95f,
                        pack.label() + " " + channel + " fixture charge not halfway: " + halfway);
                for (int tick = 0; tick < 10; tick++) {
                    cancel.step(input(cancelSeq++, 0f, 0f, false, false, false, false, flat));
                }
                assertEquals(0f, cancel.launchCharge(), 1.0E-6f,
                        pack.label() + " " + channel + " lift-off did not cancel launch charge");
                double cancelSpeed0 = cancel.groundState().forwardSpeedMps();
                cancel.step(input(cancelSeq++, 1f, 0f, false, false, false, false, flat));
                double firstNormal = cancel.groundState().forwardSpeedMps();
                assertTrue(firstNormal < 2.0 && firstNormal - cancelSpeed0 < 2.0,
                        pack.label() + " " + channel + " ghost launch after lift-off: "
                                + firstNormal);
                assertTrue(firstNormal < launchSpeed * 0.5,
                        pack.label() + " " + channel + " ghost launched close to full speed: "
                                + firstNormal);
                for (int tick = 0; tick < 9; tick++) {
                    cancel.step(input(cancelSeq++, 1f, 0f, false, false, false, false, flat));
                    assertFinite(cancel, pack, "normal restart " + channel + " tick " + tick);
                    assertEquals(0f, cancel.launchCharge(), 1.0E-6f);
                }
                double normalAfterTen = cancel.groundState().forwardSpeedMps();
                assertTrue(normalAfterTen < launchSpeed * 0.6,
                        pack.label() + " " + channel + " normal restart caught up to launch speed: "
                                + normalAfterTen + " launch=" + launchSpeed);

                // Airborne cancellation and clean restart.
                GroundPhysicsSolver air = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
                int airSeq = 0;
                for (int tick = 0; tick < 15; tick++) {
                    air.step(input(airSeq++, 1f, 0f, !useHandbrake, useHandbrake, false, false,
                            flat));
                }
                float airHalfway = air.launchCharge();
                assertTrue(airHalfway > 0.3f, pack.label() + " airborne fixture charge="
                        + airHalfway);
                boolean airborneSeen = false;
                for (int tick = 0; tick < 10; tick++) {
                    double support = GROUND_Y - 30.0;
                    GroundTerrainSample airSample = GroundTerrainSample.fourWheel(0.6f,
                            (float) support, (float) support, (float) support,
                            (float) support, false);
                    air.step(input(airSeq++, 1f, 0f, !useHandbrake, useHandbrake, false, false,
                            airSample));
                    assertFinite(air, pack, "air cancel tick " + tick);
                    if (!air.onGround()) {
                        airborneSeen = true;
                    }
                }
                assertTrue(airborneSeen, pack.label() + " " + channel
                        + " never left the ground during airborne cancel");
                assertEquals(0f, air.launchCharge(), 1.0E-6f,
                        pack.label() + " " + channel + " airborne cancel kept charge");
                GroundTerrainSample landingSample = flatSample(air.y());
                air.step(input(airSeq++, 0f, 0f, false, false, false, false, landingSample));
                air.step(input(airSeq++, 1f, 0f, false, false, false, false, landingSample));
                double airRestart = air.groundState().forwardSpeedMps();
                assertTrue(airRestart < 2.0 && airRestart < launchSpeed * 0.5,
                        pack.label() + " " + channel + " airborne cancel ghost launched: "
                                + airRestart);
                assertEquals(0f, air.launchCharge(), 1.0E-6f);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Normal GRIP steering, Ackermann mirror symmetry, zero-speed lock and switch continuity
    // ---------------------------------------------------------------------------------------------

    @Test
    void steeringSymmetryWheelSteeringAndContinuity() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundTerrainSample flat = flatSample(GROUND_Y);
            double maxAsymmetry = 0.0;
            double maxZeroYaw = 0.0;
            double maxReleaseSpike = 0.0;
            double maxSwitchYawSeam = 0.0;
            double maxSwitchSpeedSeam = 0.0;
            double entrySpeed = Math.min(config.maxForwardSpeed() * 0.55, 22.0);
            for (boolean wheelSteering : new boolean[] {false, true}) {
                GroundPhysicsSolver left = carAtSpeed(pack, 0.0, GROUND_Y, 0.0, 0f, entrySpeed);
                GroundPhysicsSolver right = carAtSpeed(pack, 0.0, GROUND_Y, 0.0, 0f, entrySpeed);
                for (int tick = 0; tick < 24; tick++) {
                    left.step(input(tick, 0.55f, 0.7f, false, false, false, wheelSteering, flat));
                    right.step(input(tick, 0.55f, -0.7f, false, false, false, wheelSteering,
                            flat));
                    assertFinite(left, pack, "sym left tick " + tick);
                    assertFinite(right, pack, "sym right tick " + tick);
                    assertTrue("GRIP".equals(GroundSolverProbe.handlingMode(left)),
                            pack.label() + " normal steering left must stay in GRIP");
                    assertTrue("GRIP".equals(GroundSolverProbe.handlingMode(right)),
                            pack.label() + " normal steering right must stay in GRIP");
                }
                float yawLeft = left.yaw();
                float yawRight = right.yaw();
                double asymmetry = Math.abs(wrapDegrees(yawLeft + yawRight));
                maxAsymmetry = Math.max(maxAsymmetry, asymmetry);
                assertTrue(Math.abs(yawLeft) > 2.0 && Math.abs(yawRight) > 2.0,
                        pack.label() + " wheelSteering=" + wheelSteering
                                + " did not turn: left=" + yawLeft + " right=" + yawRight);
                assertTrue(asymmetry < 1.0E-3, pack.label() + " wheelSteering=" + wheelSteering
                        + " left/right yaw asymmetry=" + asymmetry + " L=" + yawLeft + " R="
                        + yawRight);
                assertEquals(left.x(), -right.x(), 1.0E-3,
                        pack.label() + " wheelSteering=" + wheelSteering + " x mirror");
                assertEquals(left.z(), right.z(), 1.0E-3,
                        pack.label() + " wheelSteering=" + wheelSteering + " z mirror");

                // Full steering lock at zero speed must not rotate or creep.
                GroundPhysicsSolver parked = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
                float yaw0 = parked.yaw();
                double x0 = parked.x();
                double z0 = parked.z();
                for (int tick = 0; tick < 30; tick++) {
                    parked.step(input(tick, 0f, 1f, false, false, false, wheelSteering, flat));
                    assertFinite(parked, pack, "zero speed steer tick " + tick);
                }
                double zeroYaw = Math.abs(wrapDegrees(parked.yaw() - yaw0));
                double creep = Math.hypot(parked.x() - x0, parked.z() - z0);
                maxZeroYaw = Math.max(maxZeroYaw, zeroYaw);
                assertTrue(zeroYaw < 0.05, pack.label() + " wheelSteering=" + wheelSteering
                        + " rotated at zero speed: " + zeroYaw);
                assertTrue(creep < 0.01 && parked.groundState().speedMps() < 0.01,
                        pack.label() + " wheelSteering=" + wheelSteering
                                + " crept at zero speed: " + creep);

                // High-speed release must settle without oscillation or sign reversals.
                double releaseSpeed = Math.min(config.maxForwardSpeed() * 0.8, 26.0);
                GroundPhysicsSolver release = carAtSpeed(pack, 0, GROUND_Y, 0, 0f, releaseSpeed);
                float previousYaw = release.yaw();
                double previousYawDelta = 0.0;
                for (int tick = 0; tick < 8; tick++) {
                    release.step(input(tick, 0.5f, 0.8f, false, false, false, wheelSteering, flat));
                    previousYawDelta = wrapDegrees(release.yaw() - previousYaw);
                    previousYaw = release.yaw();
                }
                double turnSign = Math.signum(previousYawDelta);
                assertTrue(turnSign != 0.0, pack.label() + " release fixture did not yaw");
                double previousSteerMagnitude = Math.abs(
                        release.groundState().steeringWheelNorm());
                double lastDelta = 0.0;
                double firstReleaseDelta = 0.0;
                for (int tick = 8; tick < 68; tick++) {
                    release.step(input(tick, 0.5f, 0f, false, false, false, wheelSteering, flat));
                    assertFinite(release, pack, "release tick " + tick);
                    double delta = wrapDegrees(release.yaw() - previousYaw);
                    if (tick == 8) {
                        firstReleaseDelta = Math.abs(delta);
                    }
                    assertTrue(delta * turnSign >= -0.01, pack.label()
                            + " wheelSteering=" + wheelSteering
                            + " release reversed yaw at tick " + tick + ": " + delta);
                    double steerMagnitude = Math.abs(release.groundState().steeringWheelNorm());
                    assertTrue(steerMagnitude <= previousSteerMagnitude + 1.0E-4,
                            pack.label() + " wheelSteering=" + wheelSteering
                                    + " release rack oscillated at tick " + tick + ": "
                                    + previousSteerMagnitude + " -> " + steerMagnitude);
                    previousSteerMagnitude = steerMagnitude;
                    lastDelta = Math.abs(delta);
                    previousYaw = release.yaw();
                }
                maxReleaseSpike = Math.max(maxReleaseSpike, firstReleaseDelta);
                assertTrue(lastDelta < 0.05, pack.label() + " wheelSteering=" + wheelSteering
                        + " release did not settle: residual yaw delta " + lastDelta);
                assertTrue(Math.abs(release.groundState().steeringWheelNorm()) < 0.01,
                        pack.label() + " wheelSteering=" + wheelSteering
                                + " steering rack did not recentre: "
                                + release.groundState().steeringWheelNorm());
                assertTrue(Math.abs(release.groundState().driftAngleDeg()) < 2.5,
                        pack.label() + " wheelSteering=" + wheelSteering
                                + " release left a slip angle: "
                                + release.groundState().driftAngleDeg());
            }

            // Dynamic wheelSteering toggle mid-corner: no mode change, speed/yaw seam bounded.
            GroundPhysicsSolver switched = carAtSpeed(pack, 0, GROUND_Y, 0, 0f,
                    Math.min(config.maxForwardSpeed() * 0.6, 20.0));
            double previousTickYawDelta = 0.0;
            double previousTickSpeed = switched.groundState().speedMps();
            for (int tick = 0; tick < 8; tick++) {
                float yawBefore = switched.yaw();
                switched.step(input(tick, 0.6f, 0.6f, false, false, false, false, flat));
                previousTickYawDelta = wrapDegrees(switched.yaw() - yawBefore);
                previousTickSpeed = switched.groundState().speedMps();
            }
            for (int tick = 8; tick < 24; tick++) {
                boolean wheelSteering = (tick & 1) == 0;
                float previousYaw = switched.yaw();
                double previousSpeed = switched.groundState().speedMps();
                switched.step(input(tick, 0.6f, 0.6f, false, false, false, wheelSteering, flat));
                assertFinite(switched, pack, "switch tick " + tick);
                assertTrue("GRIP".equals(GroundSolverProbe.handlingMode(switched)),
                        pack.label() + " wheelSteering switch changed handling mode to "
                                + GroundSolverProbe.handlingMode(switched));
                double yawDelta = wrapDegrees(switched.yaw() - previousYaw);
                double speedSeam = Math.abs(switched.groundState().speedMps() - previousSpeed);
                maxSwitchYawSeam = Math.max(maxSwitchYawSeam,
                        Math.abs(Math.abs(yawDelta) - Math.abs(previousTickYawDelta)));
                maxSwitchSpeedSeam = Math.max(maxSwitchSpeedSeam, speedSeam);
                assertTrue(speedSeam < 1.0, pack.label() + " wheelSteering switch speed seam: "
                        + speedSeam + " at tick " + tick);
                assertTrue(Math.abs(yawDelta) <= Math.max(8.0,
                                config.turnRateMax() * TICK_SECONDS * 1.6),
                        pack.label() + " wheelSteering switch yaw jump: " + yawDelta);
                previousTickYawDelta = yawDelta;
                previousTickSpeed = switched.groundState().speedMps();
            }
            assertTrue(previousTickSpeed > 0.0);
            assertTrue(maxSwitchYawSeam < 4.0, pack.label()
                    + " wheelSteering switch yaw seam too large: " + maxSwitchYawSeam);
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=steering pack=%s asym=%.6f zero_yaw=%.5f "
                            + "release_first=%.3f switch_yaw_seam=%.3f switch_speed_seam=%.4f",
                    pack.label(), maxAsymmetry, maxZeroYaw, maxReleaseSpike, maxSwitchYawSeam,
                    maxSwitchSpeedSeam));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Handbrake drift, release continuity, and drift true -> false across real surface samples
    // ---------------------------------------------------------------------------------------------

    @Test
    void driftReleaseContinuityAcrossRealSurfaceSamples() {
        List<SurfaceCase> surfaces = List.of(
                new SurfaceCase("grass", Blocks.GRASS_BLOCK.defaultBlockState(),
                        TireType.Surface.DIRT, false, 0f),
                new SurfaceCase("asphalt", Blocks.STONE.defaultBlockState(),
                        TireType.Surface.HARD, false, 0f),
                new SurfaceCase("rain_wet", Blocks.STONE.defaultBlockState(),
                        TireType.Surface.HARD, true, 0.8f));
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            double entrySpeed = Math.min(config.maxForwardSpeed() * 0.7, 24.0);
            for (SurfaceCase surface : surfaces) {
                GroundTerrainSample sample = surfaceSample(pack, surface, true, entrySpeed, false);
                assertTrue(sample.hasFourWheelHeights());
                float expectedGrip = surface.expectedGrip(config.tireType());
                assertEquals(expectedGrip, sample.frontGrip(), 1.0E-4f,
                        pack.label() + " " + surface.label() + " front grip sample");
                assertEquals(expectedGrip, sample.rearGrip(), 1.0E-4f,
                        pack.label() + " " + surface.label() + " rear grip sample");

                GroundPhysicsSolver driftPayload = carAtSpeed(pack, 0, GROUND_Y, 0, 0f,
                        entrySpeed);
                GroundPhysicsSolver plainFrame = carAtSpeed(pack, 0, GROUND_Y, 0, 0f,
                        entrySpeed);
                double maxLateralStep = 0.0;
                double maxYawStep = 0.0;
                double maxSpeedStep = 0.0;
                double plainMaxLateralStep = 0.0;
                double plainMaxYawStep = 0.0;
                double maxSpeedSeen = 0.0;
                double previousLateral = 0.0;
                double plainPreviousLateral = 0.0;
                double previousDriftSpeed = entrySpeed;
                float previousYaw = 0f;
                float plainPreviousYaw = 0f;
                for (int tick = 0; tick < 14; tick++) {
                    driftPayload.step(input(tick, 1f, 0.5f, false, true, true, false, sample));
                    plainFrame.step(input(tick, 1f, 0.5f, false, true, false, false, sample));
                    assertFinite(driftPayload, pack, "drift payload " + surface.label()
                            + " tick " + tick);
                    assertFinite(plainFrame, pack, "drift plain " + surface.label()
                            + " tick " + tick);
                    assertEquals("DRIFT", GroundSolverProbe.handlingMode(driftPayload),
                            pack.label() + " " + surface.label()
                                    + " drift=true handbrake must enter DRIFT at tick " + tick);
                    assertEquals("DRIFT", GroundSolverProbe.handlingMode(plainFrame),
                            pack.label() + " " + surface.label()
                                    + " drift=false handbrake must enter DRIFT at tick " + tick);
                    assertFalse(GroundSolverProbe.driftSpinning(driftPayload));
                    assertFalse(GroundSolverProbe.driftSpinning(plainFrame));
                    assertTrue(driftPayload.groundState().speedMps()
                                    <= config.maxForwardSpeed() * 1.005 + 0.05,
                            pack.label() + " " + surface.label()
                                    + " drift speed overshot: "
                                    + driftPayload.groundState().speedMps());
                    assertTrue(plainFrame.groundState().speedMps()
                                    <= config.maxForwardSpeed() * 1.005 + 0.05,
                            pack.label() + " " + surface.label()
                                    + " plain drift speed overshot: "
                                    + plainFrame.groundState().speedMps());
                    double lateral = lateralSpeed(driftPayload);
                    double lateralStep = Math.abs(lateral - previousLateral);
                    double yawStep = Math.abs(wrapDegrees(driftPayload.yaw() - previousYaw));
                    double speedStep = Math.abs(driftPayload.groundState().speedMps()
                            - previousDriftSpeed);
                    maxLateralStep = Math.max(maxLateralStep, lateralStep);
                    maxYawStep = Math.max(maxYawStep, yawStep);
                    maxSpeedStep = Math.max(maxSpeedStep, speedStep);
                    double plainLateral = lateralSpeed(plainFrame);
                    double plainLateralStep = Math.abs(plainLateral - plainPreviousLateral);
                    double plainYawStep = Math.abs(wrapDegrees(plainFrame.yaw()
                            - plainPreviousYaw));
                    plainMaxLateralStep = Math.max(plainMaxLateralStep, plainLateralStep);
                    plainMaxYawStep = Math.max(plainMaxYawStep, plainYawStep);
                    maxSpeedSeen = Math.max(maxSpeedSeen,
                            Math.max(driftPayload.groundState().speedMps(),
                                    plainFrame.groundState().speedMps()));
                    assertTrue(lateralStep < 3.0, pack.label() + " " + surface.label()
                            + " lateral spike " + lateralStep + " at tick " + tick);
                    assertTrue(plainLateralStep < 3.0, pack.label() + " " + surface.label()
                            + " plain lateral spike " + plainLateralStep + " at tick " + tick);
                    assertTrue(speedStep <= config.acceleration() * TICK_SECONDS * 1.5 + 0.5,
                            pack.label() + " " + surface.label() + " speed spike " + speedStep
                                    + " at tick " + tick);
                    assertTrue(yawStep <= config.turnRateMax() * TICK_SECONDS * 2.2 + 0.5,
                            pack.label() + " " + surface.label() + " yaw spike " + yawStep
                                    + " at tick " + tick);
                    assertTrue(plainYawStep <= config.turnRateMax() * TICK_SECONDS * 2.2 + 0.5,
                            pack.label() + " " + surface.label() + " plain yaw spike "
                                    + plainYawStep + " at tick " + tick);
                    previousLateral = lateral;
                    previousYaw = driftPayload.yaw();
                    plainPreviousLateral = plainLateral;
                    plainPreviousYaw = plainFrame.yaw();
                    previousDriftSpeed = driftPayload.groundState().speedMps();
                }
                double entryLateral = lateralSpeed(driftPayload);
                float entryAngle = driftPayload.groundState().driftAngleDeg();
                double plainEntryLateral = lateralSpeed(plainFrame);
                float plainEntryAngle = plainFrame.groundState().driftAngleDeg();
                assertTrue(Math.abs(entryLateral) > 0.8 || Math.abs(entryAngle) > 2.0,
                        pack.label() + " " + surface.label()
                                + " fixture did not build a slide: lateral=" + entryLateral
                                + " angle=" + entryAngle);
                assertTrue(Math.abs(plainEntryLateral) > 0.8 || Math.abs(plainEntryAngle) > 2.0,
                        pack.label() + " " + surface.label()
                                + " plain handbrake did not build a slide: lateral="
                                + plainEntryLateral + " angle=" + plainEntryAngle);
                assertFalse(entryAngle == 0f && entryLateral == 0.0);

                GroundTerrainSample beforeRelease = surfaceSample(pack, surface, true,
                        driftPayload.groundState().speedMps(), false);
                GroundTerrainSample afterRelease = surfaceSample(pack, surface, true,
                        driftPayload.groundState().speedMps(), false);
                assertEquals(beforeRelease.frontGrip(), afterRelease.frontGrip(), 0.0f,
                        pack.label() + " " + surface.label()
                                + " front grip jumped across drift flag change");
                assertEquals(beforeRelease.rearGrip(), afterRelease.rearGrip(), 0.0f,
                        pack.label() + " " + surface.label()
                                + " rear grip jumped across drift flag change");
                assertEquals(beforeRelease, afterRelease,
                        pack.label() + " sample changed across drift flag change");

                double forwardBefore = driftPayload.groundState().forwardSpeedMps();
                double speedBefore = driftPayload.groundState().speedMps();
                float releaseYawBefore = driftPayload.yaw();
                driftPayload.step(input(14, 0f, 0f, false, false, false, false,
                        afterRelease));
                assertFinite(driftPayload, pack, "release " + surface.label());
                assertEquals("DRIFT", GroundSolverProbe.handlingMode(driftPayload),
                        pack.label() + " " + surface.label()
                                + " release must keep DRIFT recovery");
                double forwardRelease = driftPayload.groundState().forwardSpeedMps();
                double speedRelease = driftPayload.groundState().speedMps();
                assertTrue(forwardRelease <= forwardBefore + 1.0E-3,
                        pack.label() + " " + surface.label()
                                + " releasing handbrake launched forward: " + forwardBefore
                                + " -> " + forwardRelease);
                assertTrue(speedRelease <= speedBefore + 1.0E-2,
                        pack.label() + " " + surface.label()
                                + " release increased total speed: " + speedBefore + " -> "
                                + speedRelease);
                double releaseYawStep = Math.abs(wrapDegrees(driftPayload.yaw()
                        - releaseYawBefore));
                assertTrue(releaseYawStep <= config.turnRateMax() * TICK_SECONDS * 2.2 + 0.5,
                        pack.label() + " " + surface.label() + " release yaw spike: "
                                + releaseYawStep);

                double previousForward = forwardRelease;
                double previousSpeed = speedRelease;
                float previousReleaseYaw = driftPayload.yaw();
                int recoveryTicks = -1;
                double maxRecoveryYawStep = 0.0;
                double maxRecoverySpeedStep = 0.0;
                for (int tick = 15; tick < 90; tick++) {
                    driftPayload.step(input(tick, 0f, 0f, false, false, false, false,
                            afterRelease));
                    assertFinite(driftPayload, pack, "recovery " + surface.label()
                            + " tick " + tick);
                    String mode = GroundSolverProbe.handlingMode(driftPayload);
                    assertTrue("GRIP".equals(mode) || "DRIFT".equals(mode),
                            pack.label() + " " + surface.label()
                                    + " recovery entered unexpected mode " + mode);
                    double forward = driftPayload.groundState().forwardSpeedMps();
                    double speed = driftPayload.groundState().speedMps();
                    double yawStep = Math.abs(wrapDegrees(driftPayload.yaw()
                            - previousReleaseYaw));
                    maxRecoveryYawStep = Math.max(maxRecoveryYawStep, yawStep);
                    maxRecoverySpeedStep = Math.max(maxRecoverySpeedStep,
                            Math.abs(speed - previousSpeed));
                    assertTrue(forward <= previousForward + 0.05,
                            pack.label() + " " + surface.label()
                                    + " recovery forward speed rose at tick " + tick + ": "
                                    + previousForward + " -> " + forward);
                    assertTrue(speed <= previousSpeed + 0.05,
                            pack.label() + " " + surface.label()
                                    + " recovery total speed rose at tick " + tick + ": "
                                    + previousSpeed + " -> " + speed);
                    assertTrue(yawStep <= config.turnRateMax() * TICK_SECONDS * 1.8 + 0.5,
                            pack.label() + " " + surface.label()
                                    + " recovery yaw spike at tick " + tick + ": " + yawStep);
                    previousForward = forward;
                    previousSpeed = speed;
                    previousReleaseYaw = driftPayload.yaw();
                    if ("GRIP".equals(mode)) {
                        recoveryTicks = tick - 14;
                        break;
                    }
                }
                assertTrue(recoveryTicks >= 10 && recoveryTicks <= 60,
                        pack.label() + " " + surface.label()
                                + " drift recovery outside 10-60 ticks: " + recoveryTicks
                                + " angle=" + driftPayload.groundState().driftAngleDeg());
                assertTrue(Math.abs(driftPayload.groundState().driftAngleDeg()) < 2.5f,
                        pack.label() + " " + surface.label()
                                + " exited with slip angle "
                                + driftPayload.groundState().driftAngleDeg());
                assertFalse(GroundSolverProbe.driftCarryoverActive(driftPayload));
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=drift_release pack=%s surface=%s "
                                + "front_grip=%.4f rear_grip=%.4f entry_angle=%.2f "
                                + "entry_lateral=%.3f plain_angle=%.2f max_lat_step=%.3f "
                                + "max_yaw_step=%.3f max_speed_step=%.3f max_speed=%.3f "
                                + "release_jump=%.4f recovery_ticks=%d max_rec_speed_step=%.3f "
                                + "max_rec_yaw_step=%.3f",
                        pack.label(), surface.label(), beforeRelease.frontGrip(),
                        beforeRelease.rearGrip(), entryAngle, entryLateral, plainEntryAngle,
                        maxLateralStep, maxYawStep, maxSpeedStep, maxSpeedSeen,
                        forwardRelease - forwardBefore, recoveryTicks,
                        maxRecoverySpeedStep, maxRecoveryYawStep));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 6. SPIN server policy gate, natural recovery, and four-wheel vs single-point LOD
    // ---------------------------------------------------------------------------------------------

    @Test
    void spinPolicyGateAndLodRecovery() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundTerrainSample fourWheel = flatSample(GROUND_Y);
            GroundTerrainSample singlePoint = GroundTerrainSample.singlePoint(0.6f, GROUND_Y,
                    false);

            GroundPhysicsSolver disabled = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            disabled.setDriftSpinEnabled(false);
            double disabledMaxAngle = 0.0;
            double disabledMaxLateral = 0.0;
            for (int tick = 0; tick < 200; tick++) {
                float steer = tick < 50 ? 0f : -1f;
                boolean handbrake = tick >= 50;
                disabled.step(input(tick, 1f, steer, false, handbrake, true, false, fourWheel));
                assertFinite(disabled, pack, "spin disabled tick " + tick);
                assertFalse("SPIN".equals(GroundSolverProbe.handlingMode(disabled)),
                        pack.label() + " entered SPIN while driftSpinEnabled=false at tick "
                                + tick);
                assertFalse(GroundSolverProbe.driftSpinning(disabled),
                        pack.label() + " internal spin flag set while disabled at tick " + tick);
                assertFalse(disabled.wheelFeedback().spinning(),
                        pack.label() + " wheel feedback spun while disabled at tick " + tick);
                disabledMaxAngle = Math.max(disabledMaxAngle,
                        Math.abs(disabled.groundState().driftAngleDeg()));
                disabledMaxLateral = Math.max(disabledMaxLateral,
                        Math.abs(lateralSpeed(disabled)));
            }
            assertTrue(disabledMaxAngle > 15.0 || disabledMaxLateral > 3.0,
                    pack.label() + " disabled-spin fixture never reached a real slide: angle="
                            + disabledMaxAngle + " lateral=" + disabledMaxLateral);

            SpinOutcome fourOutcome = spinAndRecover(pack, config, fourWheel, true);
            SpinOutcome singleOutcome = spinAndRecover(pack, config, singlePoint, false);
            assertTrue(fourOutcome.sawSpin, pack.label()
                    + " enabled four-wheel scenario never entered SPIN");
            assertTrue(singleOutcome.sawSpin, pack.label()
                    + " enabled single-point scenario never entered SPIN");
            for (SpinOutcome outcome : List.of(fourOutcome, singleOutcome)) {
                assertTrue(outcome.sawDriftAfterSpin,
                        pack.label() + " " + outcome.sampleKind
                                + " never passed through DRIFT recovery after SPIN");
                assertTrue(outcome.recoveredGrip,
                        pack.label() + " " + outcome.sampleKind
                                + " never returned to GRIP after SPIN");
                assertFalse(outcome.spinFlagLeft, pack.label() + " " + outcome.sampleKind
                        + " left the spin flag stuck");
                assertEquals(0f, outcome.maxLaunchCharge, 1.0E-6f,
                        pack.label() + " " + outcome.sampleKind
                                + " retained a launch charge during/after spin");
                assertTrue(outcome.maxSpeed <= config.maxForwardSpeed() * 1.02 + 0.1,
                        pack.label() + " " + outcome.sampleKind
                                + " diverged in speed: " + outcome.maxSpeed);
                assertTrue(outcome.maxStep <= config.maxForwardSpeed() * TICK_SECONDS * 1.2 + 0.1,
                        pack.label() + " " + outcome.sampleKind
                                + " diverged in pose step: " + outcome.maxStep);
            }
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=spin_gate pack=%s disabled_max_angle=%.2f "
                            + "four_spin_tick=%d four_recover_ticks=%d four_max_speed=%.3f "
                            + "single_spin_tick=%d single_recover_ticks=%d single_max_speed=%.3f",
                    pack.label(), disabledMaxAngle, fourOutcome.spinTick,
                    fourOutcome.recoverTicks, fourOutcome.maxSpeed, singleOutcome.spinTick,
                    singleOutcome.recoverTicks, singleOutcome.maxSpeed));
        }
    }

    private record SpinOutcome(String sampleKind, int spinTick, int recoverTicks,
                               boolean sawSpin, boolean sawDriftAfterSpin,
                               boolean recoveredGrip, boolean spinFlagLeft,
                               float maxLaunchCharge, double maxSpeed, double maxStep) {
    }

    private static SpinOutcome spinAndRecover(Pack pack, GroundPhysicsConfig config,
                                              GroundTerrainSample sample, boolean fourWheel) {
        GroundPhysicsSolver car = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
        car.setDriftSpinEnabled(true);
        int spinTick = -1;
        double maxSpeed = 0.0;
        double maxStep = 0.0;
        float maxChargeWhileSpinning = 0f;
        double prevX = car.x();
        double prevZ = car.z();
        for (int tick = 0; tick < 300; tick++) {
            float steer = tick < 50 ? 0f : -1f;
            boolean handbrake = tick >= 50;
            car.step(input(tick, 1f, steer, false, handbrake, true, false, sample));
            assertFinite(car, pack, "spin entry " + tick);
            double step = Math.hypot(car.x() - prevX, car.z() - prevZ);
            maxStep = Math.max(maxStep, step);
            prevX = car.x();
            prevZ = car.z();
            maxSpeed = Math.max(maxSpeed, car.groundState().speedMps());
            if ("SPIN".equals(GroundSolverProbe.handlingMode(car))) {
                if (spinTick < 0) {
                    spinTick = tick;
                }
                maxChargeWhileSpinning = Math.max(maxChargeWhileSpinning,
                        car.groundState().launchCharge());
                assertEquals(0f, car.launchCharge(), 1.0E-6f,
                        pack.label() + " launch charge while spinning");
            }
            if (spinTick >= 0 && tick > spinTick + 5) {
                break;
            }
        }
        if (spinTick < 0) {
            return new SpinOutcome(fourWheel ? "four" : "single", -1, -1, false, false, false,
                    GroundSolverProbe.driftSpinning(car), maxChargeWhileSpinning, maxSpeed,
                    maxStep);
        }
        boolean sawDrift = false;
        boolean recoveredGrip = false;
        int recoverTicks = -1;
        boolean spinFlagLeft = false;
        int seq = spinTick + 200;
        for (int offset = 0; offset < 900; offset++) {
            car.step(input(seq + offset, 0f, 0f, false, false, false, false, sample));
            assertFinite(car, pack, "spin recover " + offset);
            String mode = GroundSolverProbe.handlingMode(car);
            if ("DRIFT".equals(mode)) {
                sawDrift = true;
                if (GroundSolverProbe.driftSpinning(car) || car.wheelFeedback().spinning()) {
                    spinFlagLeft = true;
                }
            }
            if ("GRIP".equals(mode)) {
                if (GroundSolverProbe.driftSpinning(car) || car.wheelFeedback().spinning()) {
                    spinFlagLeft = true;
                }
                recoveredGrip = true;
                recoverTicks = offset + 1;
                break;
            }
            maxChargeWhileSpinning = Math.max(maxChargeWhileSpinning,
                    car.groundState().launchCharge());
            maxSpeed = Math.max(maxSpeed, car.groundState().speedMps());
            double step = Math.hypot(car.x() - prevX, car.z() - prevZ);
            maxStep = Math.max(maxStep, step);
            prevX = car.x();
            prevZ = car.z();
        }
        spinFlagLeft |= GroundSolverProbe.driftSpinning(car) || car.wheelFeedback().spinning();
        maxChargeWhileSpinning = Math.max(maxChargeWhileSpinning,
                car.groundState().launchCharge());
        return new SpinOutcome(fourWheel ? "four" : "single", spinTick, recoverTicks, true,
                sawDrift, recoveredGrip, spinFlagLeft, maxChargeWhileSpinning, maxSpeed,
                maxStep);
    }

    // ---------------------------------------------------------------------------------------------
    // 7. 29-axis tuning: official presets, extreme axes, mid-drive reconfigure, geometry hot reload
    // ---------------------------------------------------------------------------------------------

    @Test
    void tuningPresetsExtremeAxesReconfigureAndHotReload() {
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.GROUND, null);
        assertEquals(4, presets.size(), "ground profile must expose four official presets");
        for (Pack pack : packs()) {
            GroundPhysicsConfig base = pack.config;
            GroundPhysicsSolver contractCar = newSolver(pack, base, 0, GROUND_Y, 0, 0f);
            boolean authored = pack.config.drivetrain() != null;
            GroundTerrainSample flat = flatSample(GROUND_Y);
            if (authored) {
                assertTrue(GroundSolverProbe.effectiveDrivetrainAuthored(contractCar));
                assertEquals(pack.config.drivetrain().type().name(),
                        GroundSolverProbe.effectiveDrivetrainType(contractCar));
                assertNotNull(contractCar.config().drivetrain());
                assertEquals(pack.config.drivetrain().type(),
                        contractCar.config().drivetrain().type());
            } else {
                assertFalse(GroundSolverProbe.effectiveDrivetrainAuthored(contractCar));
                assertEquals("AWD", GroundSolverProbe.effectiveDrivetrainType(contractCar));
                assertNull(contractCar.config().drivetrain());
            }
            for (int tick = 0; tick < 60; tick++) {
                contractCar.step(input(tick, 1f, 0f, false, false, false, false, flat));
            }
            for (int tick = 60; tick < 80; tick++) {
                contractCar.step(input(tick, 1f, 0.5f, false, true, true, false, flat));
                assertFinite(contractCar, pack, "contract drift tick " + tick);
                boolean valid = contractCar.wheelFeedback().valid();
                if (authored) {
                    assertTrue(valid, pack.label()
                            + " authored drivetrain must publish valid wheel feedback in drift");
                    assertTrue(contractCar.wheelFeedback().grounded(0)
                                    && contractCar.wheelFeedback().grounded(1)
                                    && contractCar.wheelFeedback().grounded(2)
                                    && contractCar.wheelFeedback().grounded(3),
                            pack.label() + " wheel feedback must report four grounded wheels");
                } else {
                    assertFalse(valid, pack.label()
                            + " undeclared drivetrain must keep wheel feedback invalid");
                }
            }
            assertTrue(authored || contractCar.config().drivetrain() == null);

            List<VehicleTuning> tunings = new ArrayList<>();
            List<String> tuningLabels = new ArrayList<>();
            tunings.add(VehicleTuning.STOCK);
            tuningLabels.add("stock");
            for (OfficialTuningPresets.TuningPreset preset : presets) {
                tunings.add(preset.tuning());
                tuningLabels.add("preset:" + preset.id());
            }
            tunings.add(new VehicleTuning(-1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, "axis_min",
                    GroundTuningAxes.MIN));
            tuningLabels.add("extreme:min");
            tunings.add(new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "axis_max",
                    GroundTuningAxes.MAX));
            tuningLabels.add("extreme:max");

            double tuningMaxSpeed = 0.0;
            double tuningMaxStep = 0.0;
            int tuningRuns = 0;
            for (int index = 0; index < tunings.size(); index++) {
                VehicleTuning tuning = tunings.get(index);
                GroundPhysicsConfig resolved = TuningResolver.resolveGround(pack.definition,
                        tuning);
                assertNotNull(resolved, pack.label() + " " + tuningLabels.get(index));
                if (index > 0) {
                    assertFalse(resolved.equals(base), pack.label() + " "
                            + tuningLabels.get(index) + " did not change the resolved config");
                }
                assertEquals(authored, resolved.drivetrain() != null,
                        pack.label() + " " + tuningLabels.get(index)
                                + " changed the drivetrain contract");
                GroundPhysicsSolver car = newSolver(pack, resolved, 0, GROUND_Y, 0, 0f);
                GroundTerrainSample waterSample = GroundTerrainSample.fourWheel(0.6f,
                        (float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y,
                        (float) GROUND_Y, false);
                double prevX = car.x();
                double prevZ = car.z();
                for (int tick = 0; tick < 100; tick++) {
                    boolean inWater = tick >= 60 && tick < 70;
                    float throttle;
                    float steer;
                    boolean brake = false;
                    boolean handbrake = false;
                    boolean drift = false;
                    boolean wheelSteering = false;
                    if (tick < 25) {
                        throttle = 1f;
                        steer = 0f;
                    } else if (tick < 35) {
                        throttle = 0f;
                        steer = 0f;
                        brake = true;
                    } else if (tick < 60) {
                        throttle = 1f;
                        steer = 0.5f;
                        handbrake = true;
                        drift = true;
                    } else if (tick < 70) {
                        throttle = 0.6f;
                        steer = -0.3f;
                    } else {
                        throttle = 0.8f;
                        steer = -0.5f;
                        wheelSteering = tick % 2 == 0;
                    }
                    car.step(new VehiclePhysicsInput(
                            new VehicleInput(tick, throttle, steer, 0f, brake, handbrake), true,
                            inWater, false, waterSample.averageHeight(), false, 0f, waterSample,
                            wheelSteering, drift, 0f));
                    assertFinite(car, pack, "tuning " + tuningLabels.get(index) + " tick " + tick);
                    GroundStateSnapshot state = car.groundState();
                    assertTrue(state.launchCharge() >= 0f && state.launchCharge() <= 1.0001f,
                            pack.label() + " launch charge out of range: "
                                    + state.launchCharge());
                    double step = Math.hypot(car.x() - prevX, car.z() - prevZ);
                    double maxSpeed = Math.max(resolved.maxForwardSpeed(),
                            resolved.maxReverseSpeed());
                    tuningMaxSpeed = Math.max(tuningMaxSpeed, state.speedMps());
                    tuningMaxStep = Math.max(tuningMaxStep, step);
                    assertTrue(state.speedMps() <= maxSpeed * 1.02 + 0.1,
                            pack.label() + " " + tuningLabels.get(index)
                                    + " speed out of bounds: " + state.speedMps() + " > "
                                    + maxSpeed);
                    assertTrue(step <= maxSpeed * TICK_SECONDS * 1.1 + 0.05,
                            pack.label() + " " + tuningLabels.get(index)
                                    + " diverged in pose step: " + step);
                    prevX = car.x();
                    prevZ = car.z();
                }
                assertTrue(car.groundState().speedMps() <= Math.max(resolved.maxForwardSpeed(),
                                resolved.maxReverseSpeed()) * 1.02 + 0.1,
                        pack.label() + " " + tuningLabels.get(index) + " final speed");
                tuningRuns++;
            }

            // Mid-drive reconfigure must swap tuning without teleporting the body.
            GroundPhysicsSolver switched = newSolver(pack, base, 0, GROUND_Y, 0, 0f);
            for (int tick = 0; tick < 45; tick++) {
                switched.step(input(tick, 1f, 0f, false, false, false, false, flat));
            }
            assertTrue(switched.groundState().speedMps() > 5.0,
                    pack.label() + " reconfigure fixture too slow");
            double preX = switched.x();
            double preY = switched.y();
            double preZ = switched.z();
            float preYaw = switched.yaw();
            float prePitch = switched.pitch();
            float preRoll = switched.roll();
            GroundPhysicsConfig presetConfig = TuningResolver.resolveGround(pack.definition,
                    presets.get(0).tuning());
            switched.reconfigure(presetConfig);
            assertSame(presetConfig, switched.config(), pack.label()
                    + " reconfigure must replace the live config");
            assertEquals(preX, switched.x(), 0.0, pack.label() + " reconfigure x teleport");
            assertEquals(preY, switched.y(), 0.0, pack.label() + " reconfigure y teleport");
            assertEquals(preZ, switched.z(), 0.0, pack.label() + " reconfigure z teleport");
            assertEquals(preYaw, switched.yaw(), 0f, pack.label() + " reconfigure yaw teleport");
            assertEquals(prePitch, switched.pitch(), 0f,
                    pack.label() + " reconfigure pitch teleport");
            assertEquals(preRoll, switched.roll(), 0f, pack.label() + " reconfigure roll teleport");
            for (int tick = 45; tick < 65; tick++) {
                double beforeX = switched.x();
                double beforeY = switched.y();
                double beforeZ = switched.z();
                double beforeSpeed = switched.groundState().speedMps();
                switched.step(input(tick, 1f, 0.4f, false, false, false, false, flat));
                assertFinite(switched, pack, "reconfigure drive tick " + tick);
                double maxSpeed = Math.max(presetConfig.maxForwardSpeed(),
                        presetConfig.maxReverseSpeed());
                double move = Math.hypot(switched.x() - beforeX, switched.z() - beforeZ);
                assertTrue(move <= maxSpeed * TICK_SECONDS * 1.1 + 0.02,
                        pack.label() + " reconfigure caused a pose jump: " + move);
                assertTrue(Math.abs(switched.y() - beforeY) <= 0.02,
                        pack.label() + " reconfigure caused a vertical jump: "
                                + (switched.y() - beforeY));
                assertTrue(Math.abs(switched.groundState().speedMps() - beforeSpeed) <= 3.0,
                        pack.label() + " reconfigure caused a speed jump: " + beforeSpeed
                                + " -> " + switched.groundState().speedMps());
            }
            GroundPhysicsConfig extremeMax = TuningResolver.resolveGround(pack.definition,
                    new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "axis_max",
                            GroundTuningAxes.MAX));
            double extX = switched.x();
            double extY = switched.y();
            double extZ = switched.z();
            switched.reconfigure(extremeMax);
            assertEquals(extX, switched.x(), 0.0, pack.label() + " extreme max reconfigure x");
            assertEquals(extY, switched.y(), 0.0, pack.label() + " extreme max reconfigure y");
            assertEquals(extZ, switched.z(), 0.0, pack.label() + " extreme max reconfigure z");
            for (int tick = 65; tick < 80; tick++) {
                double beforeX = switched.x();
                double beforeZ = switched.z();
                switched.step(input(tick, 1f, 0.4f, false, false, false, false, flat));
                assertFinite(switched, pack, "extreme reconfigure drive tick " + tick);
                double maxSpeed = Math.max(extremeMax.maxForwardSpeed(),
                        extremeMax.maxReverseSpeed());
                assertTrue(Math.hypot(switched.x() - beforeX, switched.z() - beforeZ)
                                <= maxSpeed * TICK_SECONDS * 1.1 + 0.02,
                        pack.label() + " extreme reconfigure caused a pose jump");
            }
            switched.reconfigure(base);
            assertSame(base, switched.config());

            // Geometry / travel hot reload: cached anchors and spring travel update immediately.
            GroundPhysicsSolver hot = newSolver(pack, base, 0, GROUND_Y, 0, 0f);
            for (int tick = 0; tick < 10; tick++) {
                hot.step(input(tick, 0.6f, 0.2f, false, false, false, false, flat));
            }
            List<GroundPhysicsConfig.WheelPosition> newWheels = List.of(
                    new GroundPhysicsConfig.WheelPosition(-1.2f, 0.6f, 2.3f),
                    new GroundPhysicsConfig.WheelPosition(1.2f, 0.6f, 2.3f),
                    new GroundPhysicsConfig.WheelPosition(-1.2f, 0.6f, -2.0f),
                    new GroundPhysicsConfig.WheelPosition(1.2f, 0.6f, -2.0f));
            float newTravel = 0.55f;
            GroundPhysicsConfig geometry = withGeometry(base, newWheels, newTravel);
            double hotX = hot.x();
            double hotY = hot.y();
            double hotZ = hot.z();
            float hotYaw = hot.yaw();
            hot.reconfigure(geometry);
            assertSame(geometry, hot.config());
            assertEquals(0.0, GroundSolverProbe.frontAnchorX(hot), 1.0E-5);
            assertEquals(2.3, GroundSolverProbe.frontAnchorZ(hot), 1.0E-5);
            assertEquals(0.0, GroundSolverProbe.rearAnchorX(hot), 1.0E-5);
            assertEquals(-2.0, GroundSolverProbe.rearAnchorZ(hot), 1.0E-5);
            assertEquals(newTravel, GroundSolverProbe.suspensionTravel(hot), 1.0E-5f);
            assertEquals(hotX, hot.x(), 0.0);
            assertEquals(hotY, hot.y(), 0.0);
            assertEquals(hotZ, hot.z(), 0.0);
            assertEquals(hotYaw, hot.yaw(), 0f);
            for (int tick = 10; tick < 30; tick++) {
                hot.step(input(tick, 0.7f, 0.3f, false, false, false, false, flat));
                assertFinite(hot, pack, "geometry reload tick " + tick);
                GroundStateSnapshot state = hot.groundState();
                double maxTravel = newTravel + 0.08 + 1.0E-3;
                assertTrue(Math.abs(state.suspensionFl()) <= maxTravel
                                && Math.abs(state.suspensionFr()) <= maxTravel
                                && Math.abs(state.suspensionRl()) <= maxTravel
                                && Math.abs(state.suspensionRr()) <= maxTravel,
                        pack.label() + " suspension exceeded reloaded travel: "
                                + state.suspensionFl() + "/" + state.suspensionFl());
            }
            double hotTravel = Math.abs(hot.groundState().suspensionFl());
            assertTrue(hotTravel > Math.max(0.15, base.suspensionTravel() + 0.01),
                    pack.label() + " suspension did not adopt the reloaded travel: "
                            + hotTravel + " base=" + base.suspensionTravel());

            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=tuning pack=%s presets=%d tuning_runs=%d "
                            + "contract_authored=%s feedback_gate_ok=true tuning_max_speed=%.3f "
                            + "tuning_max_step=%.4f reconfigure_teleport=0 "
                            + "anchor_front_z=%.3f anchor_rear_z=%.3f travel=%.3f",
                    pack.label(), presets.size(), tuningRuns, authored, tuningMaxSpeed,
                    tuningMaxStep, GroundSolverProbe.frontAnchorZ(hot),
                    GroundSolverProbe.rearAnchorZ(hot),
                    GroundSolverProbe.suspensionTravel(hot)));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 8. Step / wall / collision integration at real pack geometry and step_height
    // ---------------------------------------------------------------------------------------------

    @Test
    void stepClimbingAndCollisionIntegration() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            String label = pack.label();
            double step = config.stepHeight();
            if (step >= 1.0f) {
                DriveOutcome half = driveWorld(pack, config, new StepWorld(0.5), 0f,
                        1f, 0f, 160);
                assertStepped(label + " 0.5", half, 0.5);
                DriveOutcome full = driveWorld(pack, config, new StepWorld(1.0), 0f,
                        1f, 0f, 160);
                assertStepped(label + " 1.0", full, 1.0);
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=step pack=%s half_final_y=%.3f half_z=%.3f "
                                + "full_final_y=%.3f full_z=%.3f full_blocked=%d full_damage=%d",
                        label, half.y(), half.z(), full.y(), full.z(), full.blockedTicks(),
                        full.damageTicks()));
            } else if (step >= 0.5f) {
                DriveOutcome half = driveWorld(pack, config, new StepWorld(0.5), 0f,
                        1f, 0f, 160);
                assertStepped(label + " 0.5", half, 0.5);
                DriveOutcome wall = driveWorld(pack, config, new StepWorld(1.0), 0f,
                        1f, 0f, 120);
                assertBlocked(label + " 1.0", wall, 1.0);
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=step pack=%s half_final_y=%.3f half_z=%.3f "
                                + "wall_blocked=%d wall_max_y=%.3f wall_max_nose=%.3f",
                        label, half.y(), half.z(), wall.blockedTicks(), wall.maxY(),
                        wall.maxNoseZ()));
            } else {
                DriveOutcome half = driveWorld(pack, config, new StepWorld(0.5), 0f,
                        1f, 0f, 120);
                assertBlocked(label + " 0.5", half, 0.5);
                DriveOutcome wall = driveWorld(pack, config, new StepWorld(1.0), 0f,
                        1f, 0f, 120);
                assertBlocked(label + " 1.0", wall, 1.0);
                // 45-degree wall slide must keep the tangential axis alive, not deadlock,
                // against both the half-block curb and the full-block wall.
                double slideSpeed = Math.min(config.maxForwardSpeed() * 0.7, 25.0);
                double[] slideX = new double[2];
                int slideIndex = 0;
                for (double wallTop : new double[] {0.5, 1.0}) {
                    DriveOutcome slide = driveWorldWithSpeed(pack, config,
                            new StepWorld(wallTop), 0f, 0f, 45f, slideSpeed, 1f, 0f, 45);
                    assertTrue(slide.blockedTicks() > 0,
                            label + " 45-degree approach must touch the " + wallTop + " wall");
                    assertTrue(slide.x() < -1.0,
                            label + " must slide along the " + wallTop
                                    + " wall instead of stopping dead: x=" + slide.x());
                    assertTrue(slide.y() <= 0.06 && slide.maxY() <= 0.06,
                            label + " must stay on the ground during the " + wallTop
                                    + " slide: y=" + slide.y() + " max=" + slide.maxY());
                    assertTrue(slide.lastStepDistance() > 0.01,
                            label + " got stuck on the " + wallTop + " wall: last step "
                                    + slide.lastStepDistance());
                    slideX[slideIndex++] = slide.x();
                }
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=step pack=%s half_blocked=%d "
                                + "wall_blocked=%d slide_half_x=%.3f slide_full_x=%.3f",
                        label, half.blockedTicks(), wall.blockedTicks(), slideX[0], slideX[1]));
            }
            assertTrue(Double.isFinite(pack.definition.collisionSafeSpeed()));
        }

        // Collision-clipped yaw write-back converges steering instead of ratcheting.
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundTerrainSample flat = flatSample(GROUND_Y);
            GroundPhysicsSolver car = carAtSpeed(pack, 0, GROUND_Y, 0, 0f,
                    Math.min(config.maxForwardSpeed() * 0.5, 15.0));
            float previousYaw = car.yaw();
            double previousYawStep = 0.0;
            for (int tick = 0; tick < 14; tick++) {
                car.step(input(tick, 0.7f, 1f, false, false, false, false, flat));
                previousYawStep = wrapDegrees(car.yaw() - previousYaw);
                previousYaw = car.yaw();
            }
            double turnSign = Math.signum(previousYawStep);
            assertTrue(turnSign != 0.0, pack.label() + " setYaw fixture did not turn");
            float yawBeforeClip = car.yaw();
            float clipped = wrapDegrees(yawBeforeClip + 6f);
            car.setYaw(clipped);
            assertEquals(clipped, car.yaw(), 1.0E-4f,
                    pack.label() + " setYaw must write the clipped yaw back");
            assertTrue("GRIP".equals(GroundSolverProbe.handlingMode(car)),
                    pack.label() + " setYaw must reset the handling model");
            double xBefore = car.x();
            double zBefore = car.z();
            float afterClip = car.yaw();
            car.step(input(14, 0.7f, 1f, false, false, false, false, flat));
            assertFinite(car, pack, "setYaw next tick");
            double yawStep = wrapDegrees(car.yaw() - afterClip);
            double move = Math.hypot(car.x() - xBefore, car.z() - zBefore);
            assertTrue(yawStep * turnSign > 0
                            && Math.abs(yawStep) < Math.abs(previousYawStep),
                    pack.label() + " steering did not converge after setYaw: yawStep=" + yawStep
                            + " previous=" + previousYawStep);
            assertTrue(Math.abs(yawStep) <= config.turnRateMax() * TICK_SECONDS * 0.75,
                    pack.label() + " steering yaw step too large after setYaw: " + yawStep);
            assertTrue(move <= config.maxForwardSpeed() * TICK_SECONDS * 1.1 + 0.02,
                    pack.label() + " setYaw next tick teleported: " + move);

            // Vehicle-to-vehicle collision pushes a parked car, which then friction-stops.
            GroundPhysicsSolver parked = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            parked.applyVehicleCollision(0.4, GROUND_Y, 0.8, 0.35, 0.0, 0.55);
            assertEquals(0.4, parked.x(), 1.0E-9);
            assertEquals(0.8, parked.z(), 1.0E-9);
            double startZ = parked.z();
            int stopTick = -1;
            double maxPushedSpeed = 0.0;
            for (int tick = 0; tick < 400; tick++) {
                parked.step(new VehiclePhysicsInput(VehicleInput.idle(tick), false, false,
                        false, GROUND_Y, false, 0f, flat, false, false, 0f));
                assertFinite(parked, pack, "vehicle collision coast tick " + tick);
                assertEquals("GRIP", GroundSolverProbe.handlingMode(parked));
                assertEquals(0f, parked.launchCharge(), 1.0E-6f);
                maxPushedSpeed = Math.max(maxPushedSpeed, parked.groundState().speedMps());
                if (parked.groundState().speedMps() <= 0.05) {
                    stopTick = tick + 1;
                    break;
                }
            }
            assertTrue(stopTick > 0, pack.label()
                    + " collision-pushed parked car never friction-stopped");
            assertTrue(stopTick > 5, pack.label()
                    + " collision-pushed parked car did not coast naturally before stopping: "
                    + stopTick);
            assertTrue(parked.z() - startZ > 0.1,
                    pack.label() + " collision push did not move the parked car");
            double injectedSpeed = Math.hypot(0.35, 0.55) * 20.0;
            assertTrue(maxPushedSpeed <= injectedSpeed * 1.02,
                    pack.label() + " collision push injected excessive speed: " + maxPushedSpeed
                            + " > " + injectedSpeed);
            assertTrue(maxPushedSpeed >= injectedSpeed * 0.6,
                    pack.label() + " collision push lost its momentum immediately: "
                            + maxPushedSpeed);
            assertTrue(parked.groundState().speedMps() <= 0.05,
                    pack.label() + " parked car still rolling after 400 ticks");
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=collision pack=%s pushed_dz=%.3f "
                            + "collision_stop_ticks=%d collision_max_speed=%.3f",
                    pack.label(), parked.z() - startZ, stopTick, maxPushedSpeed));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 9. state() -> restore() round-trip in every regime
    // ---------------------------------------------------------------------------------------------

    @Test
    void persistenceRoundTripInEveryDrivingRegime() {
        for (Pack pack : packs()) {
            GroundPhysicsConfig config = pack.config;
            GroundTerrainSample flat = flatSample(GROUND_Y);
            double baseSpeed = Math.min(config.maxForwardSpeed() * 0.7, 24.0);

            Map<String, GroundPhysicsSolver> regimes = new LinkedHashMap<>();
            GroundPhysicsSolver straight = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            for (int tick = 0; tick < 60; tick++) {
                straight.step(input(tick, 1f, 0f, false, false, false, false, flat));
            }
            regimes.put("straight", straight);

            GroundPhysicsSolver drift = carAtSpeed(pack, 0, GROUND_Y, 0, 0f, baseSpeed);
            for (int tick = 0; tick < 14; tick++) {
                drift.step(input(tick, 1f, 0.5f, false, true, true, false, flat));
            }
            assertTrue("DRIFT".equals(GroundSolverProbe.handlingMode(drift)),
                    pack.label() + " drift restore fixture not in DRIFT");
            drift.step(input(14, 0f, 0f, false, false, false, false, flat));
            assertTrue("DRIFT".equals(GroundSolverProbe.handlingMode(drift)),
                    pack.label() + " drift restore fixture not recovering");
            regimes.put("drift_recovery", drift);

            GroundPhysicsSolver spin = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            spin.setDriftSpinEnabled(true);
            boolean spinning = false;
            for (int tick = 0; tick < 300 && !spinning; tick++) {
                float steer = tick < 50 ? 0f : -1f;
                boolean handbrake = tick >= 50;
                spin.step(input(tick, 1f, steer, false, handbrake, true, false, flat));
                spinning = "SPIN".equals(GroundSolverProbe.handlingMode(spin));
            }
            assertTrue(spinning, pack.label() + " spin restore fixture never reached SPIN");
            regimes.put("spin", spin);

            GroundPhysicsSolver launch = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
            for (int tick = 0; tick < 18; tick++) {
                launch.step(input(tick, 1f, 0f, false, true, false, false, flat));
            }
            assertTrue(launch.launchCharge() > 0.4f,
                    pack.label() + " launch restore fixture charge too low: "
                            + launch.launchCharge());
            regimes.put("launch_charge", launch);

            for (Map.Entry<String, GroundPhysicsSolver> entry : regimes.entrySet()) {
                String regime = entry.getKey();
                GroundPhysicsSolver source = entry.getValue();
                VehiclePhysicsState saved = source.state();
                assertFiniteState(saved, pack, "saved " + regime);
                GroundPhysicsSolver restored = newSolver(pack, config, 0, GROUND_Y, 0, 0f);
                restored.setDriftSpinEnabled(true);
                restored.restore(saved);
                assertEquals(saved.x(), restored.x(), 1.0E-9, regime);
                assertEquals(saved.y(), restored.y(), 1.0E-9, regime);
                assertEquals(saved.z(), restored.z(), 1.0E-9, regime);
                assertEquals(saved.velocityX(), restored.vx(), 1.0E-9, regime);
                assertEquals(saved.velocityY(), restored.vy(), 1.0E-9, regime);
                assertEquals(saved.velocityZ(), restored.vz(), 1.0E-9, regime);
                assertEquals(saved.yaw(), restored.yaw(), 1.0E-4f, regime);
                assertEquals(saved.pitch(), restored.pitch(), 1.0E-4f, regime);
                assertEquals(saved.roll(), restored.roll(), 1.0E-4f, regime);
                assertEquals(saved.fuel(), restored.fuel(), 1.0E-4f, regime);
                assertEquals(saved.health(), restored.health(), 1.0E-4f, regime);
                assertEquals(saved.enginePower(), restored.enginePower(), 1.0E-4f, regime);
                assertEquals(saved.engineTarget(), restored.engineTarget(), 1.0E-5f, regime);
                assertEquals(saved.engineRotation(), restored.engineRotation(), 1.0E-4f, regime);
                assertEquals(0f, restored.launchCharge(), 1.0E-6f,
                        pack.label() + " " + regime + " restore kept launch charge");
                assertEquals("GRIP", GroundSolverProbe.handlingMode(restored),
                        pack.label() + " " + regime + " restore kept handling mode");
                assertFalse(GroundSolverProbe.driftSpinning(restored),
                        pack.label() + " " + regime + " restore kept spin flag");
                assertFalse(GroundSolverProbe.driftCarryoverActive(restored),
                        pack.label() + " " + regime + " restore kept carryover flag");
                for (int tick = 0; tick < 40; tick++) {
                    restored.step(input(tick, 0f, 0f, false, false, false, false, flat));
                    assertFinite(restored, pack, "restore " + regime + " tick " + tick);
                    String mode = GroundSolverProbe.handlingMode(restored);
                    assertTrue(!"SPIN".equals(mode),
                            pack.label() + " " + regime + " re-entered SPIN after restore");
                    assertFalse(GroundSolverProbe.driftSpinning(restored),
                            pack.label() + " " + regime + " re-entered spin flag after restore");
                    assertEquals(0f, restored.launchCharge(), 1.0E-6f,
                            pack.label() + " " + regime + " ghost launch after restore");
                }
                GroundStateSnapshot end = restored.groundState();
                assertFalse(end.handbraking(), pack.label() + " " + regime
                        + " restore kept handbrake flag");
                assertFalse(end.reversing(), pack.label() + " " + regime
                        + " restore kept reverse flag");
                assertFalse(end.braking(), pack.label() + " " + regime
                        + " restore kept braking flag");
                System.out.println(String.format(Locale.ROOT,
                        "REALPACK_METRIC scenario=restore pack=%s regime=%s speed=%.3f "
                                + "end_speed=%.3f end_mode=%s launch=%.3f",
                        pack.label(), regime, saved.speedMetersPerSecond(), end.speedMps(),
                        GroundSolverProbe.handlingMode(restored), end.launchCharge()));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 10. 5,000-tick adversarial fuzz per real pack
    // ---------------------------------------------------------------------------------------------

    @Test
    void adversarialFuzzFiveThousandTicksPerPack() {
        List<OfficialTuningPresets.TuningPreset> presets =
                OfficialTuningPresets.forVehicle(VehicleType.GROUND, null);
        for (Pack pack : packs()) {
            GroundPhysicsConfig base = pack.config;
            List<GroundPhysicsConfig> variants = new ArrayList<>();
            variants.add(base);
            for (OfficialTuningPresets.TuningPreset preset : presets) {
                variants.add(TuningResolver.resolveGround(pack.definition, preset.tuning()));
            }
            variants.add(TuningResolver.resolveGround(pack.definition,
                    new VehicleTuning(-1f, -1f, -1f, -1f, -1f, -1f, -1f, -1f, "min",
                            GroundTuningAxes.MIN)));
            variants.add(TuningResolver.resolveGround(pack.definition,
                    new VehicleTuning(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, "max",
                            GroundTuningAxes.MAX)));
            List<GroundPhysicsConfig.WheelPosition> fuzzWheels = List.of(
                    new GroundPhysicsConfig.WheelPosition(-1.1f, 0.55f, 2.1f),
                    new GroundPhysicsConfig.WheelPosition(1.1f, 0.55f, 2.1f),
                    new GroundPhysicsConfig.WheelPosition(-1.0f, 0.55f, -1.9f),
                    new GroundPhysicsConfig.WheelPosition(1.0f, 0.55f, -1.9f));
            variants.add(withGeometry(base, fuzzWheels, 0.27f));

            float variantMaxSpeed = 1f;
            for (GroundPhysicsConfig variant : variants) {
                variantMaxSpeed = Math.max(variantMaxSpeed,
                        Math.max(variant.maxForwardSpeed(), variant.maxReverseSpeed()));
            }
            double speedBound = variantMaxSpeed * 1.05 + 0.2;

            long seed = 0x5EED_0000L ^ pack.definition.id().hashCode();
            Random random = new Random(seed);
            GroundPhysicsSolver car = newSolver(pack, base, 0, GROUND_Y, 0, 0f);
            car.setDriftSpinEnabled(true);
            double maxSpeed = 0.0;
            double maxPoseStep = 0.0;
            double maxYawStep = 0.0;
            double maxSuspension = 0.0;
            int reconfigureCount = 0;
            int collisionDampCount = 0;
            int yawClipCount = 0;
            int nonFiniteInputs = 0;
            String lastVariant = "base";
            double prevX = car.x();
            double prevY = car.y();
            double prevZ = car.z();
            float prevYaw = car.yaw();
            GroundTerrainSample flat = flatSample(GROUND_Y);
            // Deterministic special-value probes first.
            float[] special = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
            float burstThrottle = 0f;
            float burstSteer = 0f;
            boolean burstBrake = false;
            boolean burstHandbrake = false;
            boolean burstDrift = false;
            boolean burstWheelSteering = false;
            for (int tick = 0; tick < 5000; tick++) {
                if (tick % 100 == 0) {
                    car.setFuel(car.maxFuel());
                }
                if (tick % 500 == 0 && tick > 0) {
                    int variantIndex = (tick / 500) % variants.size();
                    GroundPhysicsConfig variant = variants.get(variantIndex);
                    car.reconfigure(variant);
                    assertSame(variant, car.config());
                    lastVariant = variantIndex == 0 ? "base"
                            : variantIndex <= presets.size() ? "preset" + variantIndex
                            : variantIndex == variants.size() - 2 ? "extreme"
                            : "geometry";
                    reconfigureCount++;
                }
                if (tick % 400 == 0) {
                    car.setDriftSpinEnabled((tick / 400) % 2 == 0);
                }
                if (tick % 25 == 0) {
                    int profile = random.nextInt(7);
                    burstThrottle = profile <= 1 || profile == 3 ? 1f
                            : profile == 2 ? -1f
                            : profile == 4 ? 0f
                            : random.nextFloat() * 2.2f - 1.1f;
                    burstSteer = profile <= 1 ? (random.nextBoolean() ? 1f : -1f)
                            : profile == 2 || profile == 4 ? 0f
                            : profile == 3 ? (random.nextBoolean() ? 0.4f : -0.4f)
                            : random.nextFloat() * 2.2f - 1.1f;
                    burstBrake = random.nextFloat() < 0.10f;
                    burstHandbrake = profile == 5 || random.nextFloat() < 0.10f;
                    burstDrift = profile == 5 || random.nextFloat() < 0.18f;
                    burstWheelSteering = random.nextBoolean();
                }
                boolean injectSpecial = tick % 173 == 0;
                float throttle;
                float steer;
                float brakePressure;
                if (injectSpecial) {
                    throttle = special[(tick / 173) % special.length];
                    steer = special[((tick / 173) + 1) % special.length];
                    brakePressure = special[((tick / 173) + 2) % special.length];
                    nonFiniteInputs++;
                } else {
                    throttle = burstThrottle + (random.nextFloat() - 0.5f) * 0.3f;
                    steer = burstSteer + (random.nextFloat() - 0.5f) * 0.3f;
                    brakePressure = random.nextFloat() < 0.5f ? 0f : random.nextFloat();
                }
                boolean brake = burstBrake || random.nextFloat() < 0.05f;
                boolean handbrake = burstHandbrake || random.nextFloat() < 0.05f;
                boolean drift = burstDrift || random.nextFloat() < 0.10f;
                boolean wheelSteering = random.nextBoolean() || burstWheelSteering;
                boolean hasControl = random.nextFloat() > 0.05f;
                boolean inWater = random.nextFloat() < 0.08f;
                boolean inLava = random.nextFloat() < 0.04f;
                boolean sampleWater = random.nextFloat() < 0.05f;
                GroundTerrainSample sample;
                float roll = random.nextFloat();
                if (roll < 0.12f) {
                    sample = GroundTerrainSample.singlePoint(
                            random.nextFloat() * 0.6f + 0.4f, GROUND_Y, sampleWater);
                } else if (roll < 0.26f) {
                    float h = (float) GROUND_Y;
                    float[] heights = new float[4];
                    for (int i = 0; i < 4; i++) {
                        heights[i] = h + (random.nextFloat() - 0.5f) * 0.7f;
                    }
                    sample = GroundTerrainSample.fourWheel(0.6f, heights[0], heights[1],
                            heights[2], heights[3], sampleWater);
                } else if (roll < 0.31f) {
                    // Loose / low-grip surface with a loose drag coefficient.
                    float drag = random.nextBoolean() ? 1f : 1.5f;
                    sample = GroundTerrainSample.singlePoint(0.8f, GROUND_Y, sampleWater, drag);
                } else if (roll < 0.34f) {
                    // Airborne: support far below the chassis.
                    float low = (float) (GROUND_Y - 3.0 - random.nextDouble() * 20.0);
                    sample = GroundTerrainSample.fourWheel(0.6f, low, low, low, low, sampleWater);
                } else if (roll < 0.37f) {
                    // Poisoned sample with non-finite fields (the record sanitizes them).
                    float nan = Float.NaN;
                    float inf = Float.POSITIVE_INFINITY;
                    sample = new GroundTerrainSample(nan, random.nextBoolean(), nan, inf, -inf,
                            nan, sampleWater, inf, nan, nan, inf, nan, -inf, inf);
                } else {
                    sample = flat;
                }
                VehicleInput control = new VehicleInput(tick, throttle, steer, 0f, brake,
                        handbrake);
                VehiclePhysicsInput input = new VehiclePhysicsInput(control, hasControl,
                        inWater, inLava, sample.averageHeight(), false, car.yaw(), sample,
                        wheelSteering, drift, brakePressure);
                car.step(input);
                assertFinite(car, pack, "fuzz tick " + tick + " variant " + lastVariant);
                GroundStateSnapshot state = car.groundState();
                double speed = state.speedMps();
                maxSpeed = Math.max(maxSpeed, speed);
                double stepDist = Math.hypot(car.x() - prevX, car.y() - prevY);
                double step3 = Math.sqrt((car.x() - prevX) * (car.x() - prevX)
                        + (car.y() - prevY) * (car.y() - prevY)
                        + (car.z() - prevZ) * (car.z() - prevZ));
                double yawStep = Math.abs(wrapDegrees(car.yaw() - prevYaw));
                maxPoseStep = Math.max(maxPoseStep, step3);
                maxYawStep = Math.max(maxYawStep, yawStep);
                GroundPhysicsConfig active = car.config();
                double travel = Math.max(0.01f, active.suspensionTravel()) + 0.08 + 2.0E-3;
                maxSuspension = Math.max(maxSuspension, Math.max(
                        Math.max(Math.abs(state.suspensionFl()), Math.abs(state.suspensionFr())),
                        Math.max(Math.abs(state.suspensionRl()), Math.abs(state.suspensionRr()))));
                assertTrue(Double.isFinite(stepDist) && Double.isFinite(step3));
                assertTrue(speed <= speedBound,
                        pack.label() + " fuzz tick " + tick + " speed exceeded bound: " + speed
                                + " > " + speedBound);
                assertTrue(step3 <= speedBound * TICK_SECONDS * 1.5 + 0.15,
                        pack.label() + " fuzz tick " + tick + " pose jump: " + step3);
                assertTrue(Math.abs(car.yaw()) <= 180.0001f,
                        pack.label() + " fuzz tick " + tick + " yaw out of range: " + car.yaw());
                assertTrue(Math.abs(car.pitch()) <= active.maxPitchDeg() + 1.0E-3,
                        pack.label() + " fuzz tick " + tick + " pitch out of range: "
                                + car.pitch());
                assertTrue(Math.abs(car.roll()) <= active.maxRollDeg() + 1.0E-3,
                        pack.label() + " fuzz tick " + tick + " roll out of range: "
                                + car.roll());
                assertTrue(Math.abs(state.suspensionFl()) <= travel
                                && Math.abs(state.suspensionFr()) <= travel
                                && Math.abs(state.suspensionRl()) <= travel
                                && Math.abs(state.suspensionRr()) <= travel,
                        pack.label() + " fuzz tick " + tick + " suspension out of travel");
                assertTrue(Float.isFinite(state.wheelSpinDeg())
                                && Float.isFinite(state.wheelSteerDeg())
                                && Float.isFinite(state.steeringWheelNorm())
                                && Float.isFinite(state.driftAngleDeg())
                                && Float.isFinite(state.bodyPitchDynDeg())
                                && Float.isFinite(state.bodyRollDynDeg()),
                        pack.label() + " fuzz tick " + tick + " non-finite telemetry");
                assertTrue(state.launchCharge() >= 0f && state.launchCharge() <= 1.0001f,
                        pack.label() + " fuzz tick " + tick + " launch charge out of bounds");
                WheelFeedback feedback = car.wheelFeedback();
                if (feedback.valid()) {
                    assertTrue(Float.isFinite(feedback.yawRate()));
                    for (int wheel = 0; wheel < 4; wheel++) {
                        assertTrue(Float.isFinite(feedback.slip(wheel)),
                                pack.label() + " fuzz tick " + tick + " non-finite wheel slip");
                    }
                }
                if (tick % 113 == 0 && tick > 0) {
                    double dampX = random.nextFloat();
                    double dampY = random.nextBoolean() ? 1.0 : random.nextFloat();
                    double dampZ = random.nextFloat();
                    boolean grounded = random.nextBoolean();
                    boolean bad = tick % 339 == 0;
                    double px = car.x() + (random.nextDouble() - 0.5) * 0.6;
                    double py = grounded ? GROUND_Y : car.y() + 0.1;
                    double pz = car.z() + (random.nextDouble() - 0.5) * 0.6;
                    if (bad) {
                        px = Double.NaN;
                    }
                    car.resolveCollision(px, py, pz, dampX, dampY, dampZ, grounded);
                    assertFinite(car, pack, "fuzz collision damping tick " + tick);
                    collisionDampCount++;
                }
                if (tick % 131 == 0 && tick > 0) {
                    float offset = random.nextFloat() * 140f - 70f;
                    if (tick % 393 == 0) {
                        offset = Float.NaN;
                    }
                    car.setYaw(car.yaw() + offset);
                    assertFinite(car, pack, "fuzz yaw clip tick " + tick);
                    yawClipCount++;
                }
                if (tick % 251 == 0 && tick > 0) {
                    double nx = car.x() + (random.nextDouble() - 0.5) * 0.4;
                    double nz = car.z() + (random.nextDouble() - 0.5) * 0.4;
                    double nvx = (random.nextDouble() - 0.5) * 0.8;
                    double nvz = (random.nextDouble() - 0.5) * 0.8;
                    if (tick % 502 == 0) {
                        nvx = Double.NaN;
                    }
                    car.applyVehicleCollision(nx, GROUND_Y, nz, nvx, 0.0, nvz);
                    assertFinite(car, pack, "fuzz vehicle collision tick " + tick);
                }
                // Keep coordinates and velocity finite/observable; snapshot must stay finite too.
                VehiclePhysicsState snap = car.state();
                assertFiniteState(snap, pack, "fuzz saved tick " + tick);
                prevX = car.x();
                prevY = car.y();
                prevZ = car.z();
                prevYaw = car.yaw();
            }
            System.out.println(String.format(Locale.ROOT,
                    "REALPACK_METRIC scenario=fuzz pack=%s ticks=5000 max_speed=%.3f "
                            + "max_pose_step=%.3f max_yaw_step=%.3f max_susp=%.3f "
                            + "reconfigures=%d collision_damps=%d yaw_clips=%d special_inputs=%d "
                            + "final_mode=%s final_speed=%.3f",
                    pack.label(), maxSpeed, maxPoseStep, maxYawStep, maxSuspension,
                    reconfigureCount, collisionDampCount, yawClipCount, nonFiniteInputs,
                    GroundSolverProbe.handlingMode(car), car.groundState().speedMps()));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------------------------------

    private static List<Pack> packs() {
        if (CACHE != null) {
            return CACHE;
        }
        Path packsDir = findPacksDir();
        assumeTrue(Files.isDirectory(packsDir), "user-local 载具包/ directory is not present");
        List<Pack> loaded = new ArrayList<>();
        for (PackSpec spec : SPECS) {
            Path archive = packsDir.resolve(spec.relativePath()).normalize();
            assertTrue(Files.isRegularFile(archive), "missing real pack: " + archive);
            EntryResult<LoadedPack> result = PackZipLoader.loadZip(archive, LOGGER);
            assertTrue(result.succeeded(), () -> archive + " failed: " + result.error());
            LoadedPack pack = result.value();
            assertNotNull(pack);
            assertSame(VehicleType.GROUND, pack.definition().type());
            assertNotNull(pack.definition().groundPhysics(),
                    archive + " must resolve ground physics");
            loaded.add(new Pack(spec, archive, pack.definition()));
        }
        CACHE = List.copyOf(loaded);
        return CACHE;
    }

    private static Path findPacksDir() {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path direct = cwd.resolve("载具包");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return cwd.resolve("..").resolve("载具包").normalize();
    }

    private static GroundPhysicsSolver newSolver(Pack pack, GroundPhysicsConfig config,
                                                 double x, double y, double z, float yaw) {
        VehicleDefinition d = pack.definition;
        return new GroundPhysicsSolver(config, d.iaProperties(), d.fuelCapacity(),
                d.fuelConsumption(), d.fuelEnabled(), d.maxHealth(), d.minDurability(),
                d.maxAltitudeY(), x, y, z, yaw, 0f, d.fuelCapacity(), d.maxHealth());
    }

    private static GroundPhysicsSolver carAtSpeed(Pack pack, double x, double y, double z,
                                                  float yaw, double speedMps) {
        GroundPhysicsSolver solver = newSolver(pack, pack.config, x, y, z, yaw);
        if (speedMps > 0) {
            VehiclePhysicsState base = solver.state();
            double yawRadians = Math.toRadians(yaw);
            double vx = -Math.sin(yawRadians) * speedMps / 20.0;
            double vz = Math.cos(yawRadians) * speedMps / 20.0;
            solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(), vx, 0.0, vz,
                    base.yaw(), base.pitch(), base.roll(), base.enginePower(),
                    base.engineTarget(), base.engineRotation(), base.fuel(), base.maxFuel(),
                    base.health(), base.maxHealth(), true, true, false, base.pressingX(),
                    base.pressingY(), base.pressingZ()));
        }
        return solver;
    }

    private static VehiclePhysicsInput input(int seq, float throttle, float steer, boolean brake,
                                             boolean handbrake, boolean drift,
                                             boolean wheelSteering, GroundTerrainSample sample) {
        return new VehiclePhysicsInput(new VehicleInput(seq, throttle, steer, 0f, brake,
                handbrake), true, false, false, sample.averageHeight(), false, 0f, sample,
                wheelSteering, drift, 0f);
    }

    private static GroundTerrainSample flatSample(double y) {
        float h = (float) y;
        return GroundTerrainSample.fourWheel(0.6f, h, h, h, h, false);
    }

    private static GroundTerrainSample surfaceSample(Pack pack, SurfaceCase surface,
                                                     boolean sampleTires, double speedMps,
                                                     boolean wheelRainingDefault) {
        float[] heights = {(float) GROUND_Y, (float) GROUND_Y, (float) GROUND_Y,
                (float) GROUND_Y};
        BlockState[] supports = {surface.block(), surface.block(), surface.block(),
                surface.block()};
        boolean[] wheelRaining = {wheelRainingDefault, wheelRainingDefault,
                wheelRainingDefault, wheelRainingDefault};
        if (surface.raining()) {
            wheelRaining = new boolean[] {true, true, true, true};
        }
        float[] grips = new float[4];
        boolean activeTires = sampleTires
                && VehicleGroundRuntime.shouldSampleTireGrips(true, speedMps);
        return VehicleGroundRuntime.assembleFourWheelSample(0.6f, heights, supports, 0f, false,
                pack.config.tireType(), activeTires, surface.raining(), surface.rain(),
                wheelRaining, grips);
    }

    private static double lateralSpeed(GroundPhysicsSolver car) {
        double yaw = Math.toRadians(car.yaw());
        return (car.vx() * Math.cos(yaw) + car.vz() * Math.sin(yaw)) * 20.0;
    }

    private static float wrapDegrees(float value) {
        float wrapped = value % 360f;
        if (wrapped >= 180f) {
            wrapped -= 360f;
        }
        if (wrapped < -180f) {
            wrapped += 360f;
        }
        return wrapped;
    }

    private static void assertFinite(GroundPhysicsSolver car, Pack pack, String context) {
        assertTrue(Double.isFinite(car.x()) && Double.isFinite(car.y())
                        && Double.isFinite(car.z()) && Double.isFinite(car.vx())
                        && Double.isFinite(car.vy()) && Double.isFinite(car.vz()),
                pack.label() + " " + context + " non-finite pose/velocity");
        assertTrue(Float.isFinite(car.yaw()) && Float.isFinite(car.pitch())
                        && Float.isFinite(car.roll()) && Float.isFinite(car.enginePower())
                        && Float.isFinite((float) car.speedMetersPerSecond()),
                pack.label() + " " + context + " non-finite angle/speed");
        assertTrue(Float.isFinite(car.launchCharge())
                        && car.launchCharge() >= 0f && car.launchCharge() <= 1.0001f,
                pack.label() + " " + context + " invalid launch charge: "
                        + car.launchCharge());
        GroundStateSnapshot state = car.groundState();
        assertTrue(Float.isFinite(state.wheelSpinDeg()) && Float.isFinite(state.wheelSteerDeg())
                        && Float.isFinite(state.steeringWheelNorm())
                        && Float.isFinite(state.forwardSpeedMps())
                        && Float.isFinite(state.speedMps())
                        && Float.isFinite(state.driftAngleDeg())
                        && Float.isFinite(state.bodyPitchDynDeg())
                        && Float.isFinite(state.bodyRollDynDeg())
                        && Float.isFinite(state.suspensionFl())
                        && Float.isFinite(state.suspensionFr())
                        && Float.isFinite(state.suspensionRl())
                        && Float.isFinite(state.suspensionRr())
                        && Float.isFinite(state.launchCharge()),
                pack.label() + " " + context + " non-finite ground telemetry");
        assertTrue(Float.isFinite(car.health()) && car.health() >= 0f
                        && Float.isFinite(car.fuel()) && car.fuel() >= 0f,
                pack.label() + " " + context + " non-finite resources");
        assertFiniteState(car.state(), pack, context + " state()");
    }

    private static void assertFiniteState(VehiclePhysicsState state, Pack pack, String context) {
        assertTrue(Double.isFinite(state.x()) && Double.isFinite(state.y())
                        && Double.isFinite(state.z())
                        && Double.isFinite(state.velocityX())
                        && Double.isFinite(state.velocityY())
                        && Double.isFinite(state.velocityZ()),
                pack.label() + " " + context + " non-finite state pose/velocity");
        assertTrue(Float.isFinite(state.yaw()) && Float.isFinite(state.pitch())
                        && Float.isFinite(state.roll())
                        && Float.isFinite(state.enginePower())
                        && Float.isFinite(state.engineTarget())
                        && Float.isFinite(state.engineRotation())
                        && Float.isFinite(state.fuel()) && Float.isFinite(state.maxFuel())
                        && Float.isFinite(state.health()) && Float.isFinite(state.maxHealth())
                        && Float.isFinite(state.pressingX())
                        && Float.isFinite(state.pressingY())
                        && Float.isFinite(state.pressingZ()),
                pack.label() + " " + context + " non-finite state fields");
    }

    private static GroundPhysicsConfig withGeometry(GroundPhysicsConfig c,
                                                    List<GroundPhysicsConfig.WheelPosition> wheels,
                                                    float travel) {
        return new GroundPhysicsConfig(c.profile(), c.stepHeight(), c.maxForwardSpeed(),
                c.maxReverseSpeed(), c.acceleration(), c.braking(), c.engineBraking(),
                c.handbrakeDecel(), c.turnRateMax(), c.turnRateHighSpeedFactor(),
                c.steeringSmoothing(), c.grip(), c.driftGrip(), c.driftYawGain(),
                c.surfaceFrictionSensitivity(), travel, c.suspensionStiffness(),
                c.suspensionDamping(), c.bodyPitchFactor(), c.bodyRollFactor(), c.massKg(),
                c.rollingResistance(), c.dragCoefficient(), c.steeringDeadzone(),
                c.climbSpeed(), c.wheelRadius(), c.wheelbase(), c.trackWidth(),
                c.maxPitchDeg(), c.maxRollDeg(), wheels, c.bodyLength(),
                c.launchControlEnabled(), c.launchChargeSeconds(), c.launchSpeedRatio(),
                c.tireType(), c.tuningBounds(), c.drivetrain(), c.derived(),
                c.advancedTuning());
    }

    private static float groundY() {
        return (float) GROUND_Y;
    }

    // ---------------------------------------------------------------------------------------------
    // World + drive helpers for step and wall integration
    // ---------------------------------------------------------------------------------------------

    private static final class StepWorld implements SweptBlockCollision.SweepProbe,
            SweptBlockCollision.BlockProbe, GroundStepResolver.SupportSurfaceProbe {
        static final double EDGE_Z = 12.0;
        static final double END_Z = 2048.0;
        static final double HALF_X = 512.0;
        static final double NO_SUPPORT_Y = -64.0;
        private final double top;

        StepWorld(double top) {
            this.top = top;
        }

        private boolean footprintOverlaps(double minX, double maxX, double minZ, double maxZ) {
            return maxX > -HALF_X && minX < HALF_X && maxZ > EDGE_Z && minZ < END_Z;
        }

        private boolean intersects(double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ) {
            return footprintOverlaps(minX, maxX, minZ, maxZ) && maxY > 0.0 && minY < top;
        }

        @Override
        public boolean isSweptClear(double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ) {
            return !intersects(minX, minY, minZ, maxX, maxY, maxZ);
        }

        @Override
        public boolean isFree(double minX, double minY, double minZ,
                              double maxX, double maxY, double maxZ) {
            return !intersects(minX, minY, minZ, maxX, maxY, maxZ);
        }

        @Override
        public double highestSupportTop(double minX, double maxX, double minZ, double maxZ,
                                        double minY, double maxY) {
            double support = footprintOverlaps(minX, maxX, minZ, maxZ) ? top : 0.0;
            return support >= minY && support <= maxY ? support : Double.NaN;
        }

        GroundTerrainSample sample(GroundPhysicsSolver solver, GroundPhysicsConfig config) {
            double yaw = Math.toRadians(solver.yaw());
            double cos = Math.cos(yaw);
            double sin = Math.sin(yaw);
            double maxRise = config.stepHeight() + 0.05;
            List<GroundPhysicsConfig.WheelPosition> wheels = config.wheelPositions();
            float[] heights = new float[4];
            for (int index = 0; index < 4; index++) {
                GroundPhysicsConfig.WheelPosition wheel = wheels.get(index);
                double worldX = solver.x() + wheel.x() * cos - wheel.z() * sin;
                double worldZ = solver.z() + wheel.x() * sin + wheel.z() * cos;
                heights[index] = (float) columnTop(worldX, worldZ, solver.y(), maxRise);
            }
            return GroundTerrainSample.fourWheel(0.6f, heights[0], heights[1], heights[2],
                    heights[3], false);
        }

        private double columnTop(double x, double z, double feetY, double maxRise) {
            boolean onPlatform = x >= -HALF_X && x < HALF_X && z >= EDGE_Z && z < END_Z;
            double support = onPlatform ? top : 0.0;
            return onPlatform && support > feetY + maxRise ? NO_SUPPORT_Y : support;
        }
    }

    private static DriveOutcome driveWorld(Pack pack, GroundPhysicsConfig config, StepWorld world,
                                           float yaw, float throttle, float steer, int ticks) {
        return driveWorldWithSpeed(pack, config, world, 0.0, 0.0, yaw, 0.0, throttle, steer,
                ticks);
    }

    private static DriveOutcome driveWorldWithSpeed(Pack pack, GroundPhysicsConfig config,
                                                    StepWorld world, double startX, double startZ,
                                                    float yaw, double speedMps, float throttle,
                                                    float steer, int ticks) {
        GroundPhysicsSolver solver = newSolver(pack, config, startX, 0.0, startZ, yaw);
        if (speedMps > 0.0) {
            VehiclePhysicsState base = solver.state();
            double yawRadians = Math.toRadians(yaw);
            solver.restore(new VehiclePhysicsState(base.x(), base.y(), base.z(),
                    -Math.sin(yawRadians) * speedMps / 20.0, 0.0,
                    Math.cos(yawRadians) * speedMps / 20.0, base.yaw(), base.pitch(),
                    base.roll(), base.enginePower(), base.engineTarget(),
                    base.engineRotation(), base.fuel(), base.maxFuel(), base.health(),
                    base.maxHealth(), true, true, false, base.pressingX(), base.pressingY(),
                    base.pressingZ()));
        }
        GroundMoveResolver.Context context = new GroundMoveResolver.Context();
        GroundMoveResolver.Result move = new GroundMoveResolver.Result();
        double lastSafeX = 0.0;
        double lastSafeZ = 0.0;
        float lastSafeYaw = 0.0f;
        boolean hasSafe = false;
        double maxY = solver.y();
        double maxNoseZ = Double.NEGATIVE_INFINITY;
        double maxSpeed = 0.0;
        double maxStepDistance = 0.0;
        double lastStepDistance = 0.0;
        double maxSingleClimb = 0.0;
        int blockedTicks = 0;
        int damageTicks = 0;
        int steppedTicks = 0;
        int frozenTicks = 0;
        double width = pack.width();
        double height = pack.height();
        double bodyLength = config.bodyLength();
        for (int tick = 0; tick < ticks; tick++) {
            GroundTerrainSample sample = world.sample(solver, config);
            VehiclePhysicsInput input = new VehiclePhysicsInput(
                    new VehicleInput(tick, throttle, steer, 0f, false), true, false, false,
                    sample.averageHeight(), false, solver.yaw(), sample, false, false, 0f);
            double previousX = solver.x();
            double previousY = solver.y();
            double previousZ = solver.z();
            float previousYaw = solver.yaw();
            double previousVy = solver.vy();
            boolean wasOnGround = solver.onGround();
            solver.step(input);
            context.set(previousYaw, lastSafeX, lastSafeZ, lastSafeYaw, hasSafe);
            GroundMoveResolver.resolve(world, world, world, previousX, previousY, previousZ,
                    solver.x(), solver.y(), solver.z(), (float) width, (float) height,
                    config.stepHeight(), config.climbSpeed(), solver.yaw(),
                    (float) bodyLength, context, wasOnGround, solver.onGround(), move);
            if (Float.isFinite(move.yaw)
                    && Math.abs(move.yaw - solver.yaw()) > 1.0E-4f) {
                solver.setYaw(move.yaw);
            }
            if (move.safePose) {
                lastSafeX = move.x;
                lastSafeZ = move.z;
                lastSafeYaw = move.yaw;
                hasSafe = true;
            }
            boolean positionDiffers = Math.abs(move.x - solver.x()) > 1.0E-9
                    || Math.abs(move.y - solver.y()) > 1.0E-9
                    || Math.abs(move.z - solver.z()) > 1.0E-9;
            if (move.moved || move.blocked || move.stepped || move.frozen || positionDiffers) {
                solver.resolveCollision(move.x, move.y, move.z,
                        move.blockedX ? 0.0 : 1.0, 1.0, move.blockedZ ? 0.0 : 1.0,
                        move.grounded);
            }
            double verticalSlam = SweptBlockCollision.verticalSlamMps(wasOnGround,
                    solver.onGround() || move.grounded, previousVy);
            verticalSlam = GroundImpactRules.verticalSlamForDamage(true, config.stepHeight(),
                    0.0, verticalSlam);
            double impact = SweptBlockCollision.impactSpeedMps(move.blocked,
                    move.blockedSpeedMps, verticalSlam);
            if (move.blocked || impact > pack.definition.collisionSafeSpeed()) {
                damageTicks++;
            }
            if (move.blocked) {
                blockedTicks++;
            }
            if (move.stepped) {
                steppedTicks++;
            }
            if (move.frozen) {
                frozenTicks++;
            }
            double dx = solver.x() - previousX;
            double dy = solver.y() - previousY;
            double dz = solver.z() - previousZ;
            double stepDistance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            maxStepDistance = Math.max(maxStepDistance, stepDistance);
            lastStepDistance = Math.hypot(dx, dz);
            maxSingleClimb = Math.max(maxSingleClimb, dy);
            maxY = Math.max(maxY, solver.y());
            double noseZ = solver.z() + Math.cos(Math.toRadians(solver.yaw()))
                    * bodyLength * 0.5;
            maxNoseZ = Math.max(maxNoseZ, noseZ);
            maxSpeed = Math.max(maxSpeed, solver.groundState().speedMps());
        }
        return new DriveOutcome(solver.x(), solver.y(), solver.z(), solver.yaw(), maxY,
                maxNoseZ, maxSpeed, blockedTicks, damageTicks, steppedTicks, frozenTicks,
                maxStepDistance, lastStepDistance, maxSingleClimb);
    }

    private static void assertStepped(String label, DriveOutcome outcome, double expectedTop) {
        assertTrue(outcome.z() > StepWorld.EDGE_Z + 1.3,
                label + " must cross the step, z=" + outcome.z());
        assertEquals(expectedTop, outcome.y(), 0.08,
                label + " must finish on the step top, y=" + outcome.y());
        assertTrue(outcome.maxY() <= expectedTop + 0.06,
                label + " overshot the top, maxY=" + outcome.maxY());
        assertEquals(0, outcome.damageTicks(),
                label + " climbing a legal step must deal no impact damage");
        assertEquals(0, outcome.frozenTicks(), label + " must never freeze on a legal step");
        assertTrue(outcome.steppedTicks() > 0,
                label + " must actually register a step climb, stepped="
                        + outcome.steppedTicks());
        assertEquals(0, outcome.blockedTicks(),
                label + " must not be blocked while climbing a legal step, blocked="
                        + outcome.blockedTicks());
        assertTrue(outcome.maxSpeedMps() > 0.0 && Double.isFinite(outcome.maxSpeedMps()),
                label + " speed must stay finite");
    }

    private static void assertBlocked(String label, DriveOutcome outcome, double wallTop) {
        assertTrue(outcome.blockedTicks() > 0,
                label + " wall top=" + wallTop + " must block the vehicle");
        assertTrue(outcome.maxY() <= 0.06,
                label + " must not climb a wall above its step_height, maxY=" + outcome.maxY());
        assertTrue(outcome.y() <= 0.06,
                label + " must stay at ground level, y=" + outcome.y());
        assertTrue(outcome.maxNoseZ() <= StepWorld.EDGE_Z + 0.12,
                label + " nose entered the wall: " + outcome.maxNoseZ());
        assertEquals(0, outcome.frozenTicks(), label + " must not freeze against the wall");
    }
}
