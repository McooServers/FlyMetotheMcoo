package dev.flymetothemcoo.core.physics;

/**
 * Test-only bridge living in the core physics package so the adapter end-to-end simulation can
 * observe package-private solver diagnostics (handling mode, cached anchors, suspension travel)
 * without widening the production API surface.
 */
public final class GroundSolverProbe {
    private GroundSolverProbe() {
    }

    public static String handlingMode(GroundPhysicsSolver solver) {
        return solver.handlingMode().name();
    }

    public static boolean driftSpinning(GroundPhysicsSolver solver) {
        return solver.driftSpinning();
    }

    public static boolean driftCarryoverActive(GroundPhysicsSolver solver) {
        return solver.driftCarryoverActive();
    }

    public static double frontAnchorX(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().frontX();
    }

    public static double frontAnchorZ(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().frontZ();
    }

    public static double rearAnchorX(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().rearX();
    }

    public static double rearAnchorZ(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().rearZ();
    }

    public static float suspensionTravel(GroundPhysicsSolver solver) {
        return solver.suspension().travel();
    }

    public static float suspensionPitchDeg(GroundPhysicsSolver solver) {
        return solver.suspension().pitchDeg();
    }

    public static float suspensionRollDeg(GroundPhysicsSolver solver) {
        return solver.suspension().rollDeg();
    }

    public static boolean effectiveDrivetrainAuthored(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().hasAuthoredDrivetrain();
    }

    public static String effectiveDrivetrainType(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().effectiveDrivetrain().type().name();
    }

    public static float driveForceScale(GroundPhysicsSolver solver) {
        return solver.resolvedConfig().driveForceScale();
    }
}
