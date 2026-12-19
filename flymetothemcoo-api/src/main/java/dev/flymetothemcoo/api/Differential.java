package dev.flymetothemcoo.api;

/** Stock drive fractions when queried, normalized offsets when submitted. @since 1.10 */
public record Differential(float front, float accel, float coast) {
    public static final Differential STOCK = new Differential(0,0,0);
    public boolean valid() { return Math.abs(front)<=1 && Math.abs(accel)<=1 && Math.abs(coast)<=1; }
}
