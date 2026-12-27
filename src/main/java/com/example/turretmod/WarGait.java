package com.example.turretmod;

/**
 * War Machine X's walk: each foot stays planted until the body has moved far enough, then swings in an
 * arc onto whatever is there. One foot moves at a time. World coordinates, in blocks. No Minecraft types.
 */
public final class WarGait {
    public interface Ground {
        double height(double x, double z, double near);
    }

    private static final double SPREAD = WarRig.STANCE_X / 16.0;

    public static final class Foot {
        public double x, y, z, oldX, oldY, oldZ;
        public float yaw, oldYaw;
        private double fromX, fromY, fromZ, toX, toY, toZ;
        private float fromYaw, toYaw;
        private int age, length;
        public boolean stepping() { return length > 0; }
        /** How far through its step, 0 to 1. */
        public float phase(float partial) { return length > 0 ? Math.min(1F, (age + partial) / length) : 0F; }
    }

    public final Foot[] feet = {new Foot(), new Foot()}; // 0 right, 1 left
    private boolean placed, landed;
    private int last = 1;

    /** True once after a foot has touched down. */
    public boolean takeLanded() { boolean b = landed; landed = false; return b; }

    private static double[] rest(int foot, double x, double z, float yaw) {
        double side = foot == 0 ? -SPREAD : SPREAD, a = Math.toRadians(yaw);
        return new double[]{x + side * Math.cos(a), z + side * Math.sin(a)};
    }

    private static float wrap(float degrees) {
        degrees %= 360F;
        if (degrees >= 180F) degrees -= 360F;
        if (degrees < -180F) degrees += 360F;
        return degrees;
    }

    public void update(double x, double y, double z, float yaw, double vx, double vz, Ground ground) {
        for (Foot f : feet) {
            f.oldX = f.x;
            f.oldY = f.y;
            f.oldZ = f.z;
            f.oldYaw = f.yaw;
        }
        boolean snap = !placed;
        for (Foot f : feet) snap |= Math.hypot(f.x - x, f.z - z) > 5 || Math.abs(f.y - y) > 4;
        if (snap) {
            for (int i = 0; i < 2; i++) {
                Foot f = feet[i];
                double[] r = rest(i, x, z, yaw);
                f.x = f.oldX = r[0];
                f.z = f.oldZ = r[1];
                f.y = f.oldY = ground.height(r[0], r[1], y);
                f.yaw = f.oldYaw = yaw;
                f.length = 0;
            }
            placed = true;
            return;
        }

        double speed = Math.hypot(vx, vz);
        if (!feet[0].stepping() && !feet[1].stepping()) {
            int pick = -1;
            double worst = 0;
            for (int i = 0; i < 2; i++) {
                Foot f = feet[i];
                double[] r = rest(i, x, z, yaw);
                double off = Math.hypot(f.x - r[0], f.z - r[1]) + Math.abs(wrap(yaw - f.yaw)) / 60.0
                        + (speed > 0.02 && i != last ? 0.3 : 0);
                double limit = speed > 0.02 ? 0.55 : 0.35;
                if (off > limit && off > worst) {
                    worst = off;
                    pick = i;
                }
            }
            if (pick >= 0) {
                Foot f = feet[pick];
                int length = speed > 0.14 ? 11 : 14; // slow, heavy strides
                double[] r = rest(pick, x + vx * length * 1.4, z + vz * length * 1.4, yaw);
                f.fromX = f.x;
                f.fromY = f.y;
                f.fromZ = f.z;
                f.fromYaw = f.yaw;
                f.toX = r[0];
                f.toZ = r[1];
                f.toY = ground.height(r[0], r[1], y);
                f.toYaw = yaw;
                f.age = 0;
                f.length = length;
                last = pick;
            }
        }

        for (Foot f : feet) {
            if (!f.stepping()) continue;
            double t = ++f.age / (double) f.length, e = t * t * (3 - 2 * t);
            double arc = 0.45 + Math.abs(f.toY - f.fromY) * 0.5;
            f.x = f.fromX + (f.toX - f.fromX) * e;
            f.z = f.fromZ + (f.toZ - f.fromZ) * e;
            f.y = f.fromY + (f.toY - f.fromY) * e + Math.sin(Math.PI * t) * arc;
            f.yaw = f.fromYaw + wrap(f.toYaw - f.fromYaw) * (float) e;
            if (f.age >= f.length) {
                f.y = f.toY;
                f.length = 0;
                landed = true;
            }
        }
    }
}
