package com.grimtest.mobile.core.math;

public final class CombatMath {
    private CombatMath() {
    }

    /** Vanilla mace smash bonus before enchantments; a smash needs more than 1.5 blocks of fall. */
    public static double smashBonus(double fall) {
        if (fall <= 1.5) return 0;
        if (fall <= 3) return 4 * fall;
        if (fall <= 8) return 12 + 2 * (fall - 3);
        return 22 + (fall - 8);
    }

    /** Raw explosion damage before armour and difficulty. Power: end crystal 6, respawn anchor 5. */
    public static double explosionDamage(double distance, double exposure, double power) {
        double radius = power * 2;
        double d = distance / radius;
        if (d > 1) return 0;
        double impact = (1 - d) * exposure;
        return (impact * impact + impact) / 2 * 7 * radius + 1;
    }

    /**
     * What is left of explosion damage after armour, toughness, protection enchantments and the
     * resistance effect. epf is protection levels plus twice the blast protection levels.
     */
    public static double afterDefences(double raw, double armour, double toughness, int epf, int resistance) {
        double reduction = Math.max(armour * 0.2, Math.min(20, armour - raw / (2 + toughness / 4))) / 25;
        double left = raw * (1 - reduction) * Math.max(0, 1 - 0.2 * resistance);
        return left * (1 - Math.min(20, epf) / 25.0);
    }

    public static float yawTo(double dx, double dz) {
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
    }

    public static float pitchTo(double dx, double dy, double dz) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    public static float wrap(float degrees) {
        float d = degrees % 360;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    /** Moves an angle toward a goal by at most maxStep degrees, taking the short way round. */
    public static float approach(float current, float goal, float maxStep) {
        float delta = wrap(goal - current);
        return current + Math.max(-maxStep, Math.min(maxStep, delta));
    }
}
