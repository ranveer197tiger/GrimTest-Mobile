package com.grimtest.mobile.core.math;

/** Launch parameters and one-tick integration for trajectory previews (approximation of vanilla). */
public record Projectile(double speed, double gravity, double drag, float pitchOffset) {
    public static final Projectile PEARL = new Projectile(1.5, 0.03, 0.99, 0);
    public static final Projectile SNOWBALL = new Projectile(1.5, 0.03, 0.99, 0);
    public static final Projectile SPLASH = new Projectile(0.5, 0.05, 0.99, -20);
    public static final Projectile XP_BOTTLE = new Projectile(0.7, 0.07, 0.99, -20);
    public static final Projectile WIND_CHARGE = new Projectile(1.5, 0, 1.0, 0);
    public static final Projectile CROSSBOW = new Projectile(3.15, 0.05, 0.99, 0);

    public static Projectile bow(int useTicks) {
        double f = useTicks / 20.0;
        f = Math.min(1.0, (f * f + f * 2) / 3.0);
        return new Projectile(3.0 * f, 0.05, 0.99, 0);
    }

    /** state = {x, y, z, vx, vy, vz}; advances one tick in place. */
    public void step(double[] state) {
        state[0] += state[3];
        state[1] += state[4];
        state[2] += state[5];
        state[3] *= drag;
        state[4] = state[4] * drag - gravity;
        state[5] *= drag;
    }
}
