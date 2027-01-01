package dev.flymetothemcoo.adapter262.client.render.bbmodel;

/** Accumulated during the existing bounds pass, in the same rotation order as the PIP renderer. */
public final class PreviewExtents {
    // Fit the limiting axis to the reference garage framing and leave room around the silhouette.
    static final float COVERAGE = 0.71f;
    public static final float YAW = -35f;
    public static final float PITCH = 18f;
    private static final double CY = Math.cos(Math.toRadians(YAW));
    private static final double SY = Math.sin(Math.toRadians(YAW));
    private static final double CP = Math.cos(Math.toRadians(PITCH));
    private static final double SP = Math.sin(Math.toRadians(PITCH));

    private double halfWidth;
    private double halfHeight;
    private double orbitWidth;
    private double orbitHeight;

    void include(float x, float y, float z) {
        double depth = z * CY - x * SY;
        halfWidth = Math.max(halfWidth, Math.abs(x * CY + z * SY));
        halfHeight = Math.max(halfHeight, Math.abs(y * CP - depth * SP));
        // Envelope of a full turn at the starting pitch. Auto orbit must not pump the zoom.
        double radius = Math.sqrt((double) x * x + (double) z * z);
        orbitWidth = Math.max(orbitWidth, radius);
        orbitHeight = Math.max(orbitHeight, Math.abs(y * CP) + radius * SP);
    }

    public float scale(float width, float height, boolean orbit) {
        double x = orbit ? orbitWidth : halfWidth;
        double y = orbit ? orbitHeight : halfHeight;
        double fit = 0.5 * COVERAGE * Math.min(width / x, height / y);
        return fit > 0 && fit <= Float.MAX_VALUE ? (float) fit : 1f;
    }
}
