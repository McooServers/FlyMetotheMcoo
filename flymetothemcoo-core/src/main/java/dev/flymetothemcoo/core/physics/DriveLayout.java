package dev.flymetothemcoo.core.physics;

/** Exact 0/1 front shares identify fixed rear/front drive. */
public record DriveLayout(float front, float accel, float coast) {
    public DriveLayout {
        if (!(front == 0 || front == 1 || front >= .05f && front <= .95f)
                || !(accel >= 0 && accel <= 1 && coast >= 0 && coast <= 1)) {
            throw new IllegalArgumentException("GROUND_INVALID: invalid torque split or LSD lock");
        }
    }

    public DriveLayout tune(float split, float power, float lift) {
        if (split==0 && power==0 && lift==0) return this;
        return new DriveLayout(front==0 || front==1 ? front : Math.clamp(front+.2f*split,.05f,.95f),
                Math.clamp(accel+.35f*power,0,1), Math.clamp(coast+.35f*lift,0,1));
    }
}
