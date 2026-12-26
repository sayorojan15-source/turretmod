package com.example.turretmod;

/**
 * How a Behemoth sits and moves, worked out on each client: the four track units follow the ground, the
 * hull rides on them with springs, the tracks roll with the distance covered, and every shot kicks the
 * whole vehicle. No Minecraft types, so it can be tested outside the game.
 */
public final class TankMotion {
    /** Track units: front left, front right, rear left, rear right. +x is the tank's left. */
    public static final float[] UNIT_X = {20F, -20F, 20F, -20F}, UNIT_Z = {22F, 22F, -22F, -22F};
    public static final float WHEEL_SPACING = 10F, END_Z = 11F, RADIUS = 6F, STRAIGHT = 2 * END_Z;
    public static final float LOOP = 2 * STRAIGHT + (float) (2 * Math.PI) * RADIUS;
    public static final int LINKS = 18;

    public interface Ground {
        /** The height of the ground at a world column, looked for near the given height. */
        double at(double x, double z, double near);
    }

    public static final class State {
        public final float[] lift = new float[4], tilt = new float[4];
        /** How far each wheel hangs below or rides above the unit's own line. */
        public final float[][] dent = new float[4][3];
        public float heave, pitch, roll, backX, backZ, kickPitch, kickRoll, trackLeft, trackRight;

        void copy(State from) {
            for (int i = 0; i < 4; i++) {
                lift[i] = from.lift[i];
                tilt[i] = from.tilt[i];
                System.arraycopy(from.dent[i], 0, dent[i], 0, 3);
            }
            heave = from.heave; pitch = from.pitch; roll = from.roll;
            backX = from.backX; backZ = from.backZ; kickPitch = from.kickPitch; kickRoll = from.kickRoll;
            trackLeft = from.trackLeft; trackRight = from.trackRight;
        }
    }

    public final State now = new State(), old = new State();
    private float heaveSpeed, pitchSpeed, rollSpeed, backXSpeed, backZSpeed, kickPitchSpeed, kickRollSpeed;
    private float lastYaw, lastY;
    private boolean started;

    private static float clamp(float v, float low, float high) {
        return Math.max(low, Math.min(high, v));
    }

    private static float wrap(float degrees) {
        degrees %= 360F;
        return degrees >= 180F ? degrees - 360F : degrees < -180F ? degrees + 360F : degrees;
    }

    /** One tick. dx and dz are the blocks moved since the last one; crouch lowers the hull, in pixels. */
    public void update(double x, double y, double z, float yaw, double dx, double dz, float crouch, Ground ground) {
        old.copy(now);
        double r = Math.toRadians(yaw), sin = Math.sin(r), cos = Math.cos(r);
        // When the hitbox hops a step, leave the drawing where it was and let the springs carry it up.
        float hop = started ? clamp((float) (y - lastY) * 16F, -24F, 24F) : 0F;
        now.heave -= hop;
        for (int u = 0; u < 4; u++) now.lift[u] -= hop;

        for (int u = 0; u < 4; u++) {
            float[] h = new float[3];
            float mean = 0F;
            for (int w = 0; w < 3; w++) {
                float mx = UNIT_X[u], mz = UNIT_Z[u] + (w - 1) * WHEEL_SPACING;
                double wx = x + (mx * cos - mz * sin) / 16, wz = z + (mx * sin + mz * cos) / 16;
                h[w] = clamp((float) (ground.at(wx, wz, y) - y) * 16F, -16F, 20F);
                mean += h[w] / 3F;
            }
            float slope = (h[2] - h[0]) / (2 * WHEEL_SPACING);
            float tilt = clamp((float) Math.toDegrees(Math.atan(slope)), -28F, 28F);
            // Ride on whatever sticks up highest, so nothing sinks into a block.
            float raise = 0F;
            for (int w = 0; w < 3; w++) raise = Math.max(raise, h[w] - (mean + slope * (w - 1) * WHEEL_SPACING));
            float lift = mean + raise * 0.6F;
            float follow = started ? 0.45F : 1F;
            now.lift[u] += (lift - now.lift[u]) * follow;
            now.tilt[u] += (tilt - now.tilt[u]) * follow;
            for (int w = 0; w < 3; w++) {
                float dent = clamp(h[w] - (lift + slope * (w - 1) * WHEEL_SPACING), -4F, 3F);
                now.dent[u][w] += (dent - now.dent[u][w]) * follow;
            }
        }

        float[] l = now.lift;
        float wantHeave = (l[0] + l[1] + l[2] + l[3]) / 4F - crouch;
        float wantPitch = clamp((float) Math.toDegrees(Math.atan2((l[0] + l[1] - l[2] - l[3]) / 2F, 44F)), -24F, 24F);
        float wantRoll = clamp((float) Math.toDegrees(Math.atan2((l[0] + l[2] - l[1] - l[3]) / 2F, 40F)), -18F, 18F);
        if (!started) {
            now.heave = wantHeave;
            now.pitch = wantPitch;
            now.roll = wantRoll;
        }
        heaveSpeed = (heaveSpeed + (wantHeave - now.heave) * 0.2F) * 0.62F;
        pitchSpeed = (pitchSpeed + (wantPitch - now.pitch) * 0.16F) * 0.66F;
        rollSpeed = (rollSpeed + (wantRoll - now.roll) * 0.16F) * 0.66F;
        now.heave += heaveSpeed;
        now.pitch += pitchSpeed;
        now.roll += rollSpeed;

        // Recoil springs: shoved back, one small overshoot, settle.
        backXSpeed = (backXSpeed - now.backX * 0.22F) * 0.68F;
        backZSpeed = (backZSpeed - now.backZ * 0.22F) * 0.68F;
        kickPitchSpeed = (kickPitchSpeed - now.kickPitch * 0.2F) * 0.72F;
        kickRollSpeed = (kickRollSpeed - now.kickRoll * 0.2F) * 0.72F;
        now.backX += backXSpeed;
        now.backZ += backZSpeed;
        now.kickPitch += kickPitchSpeed;
        now.kickRoll += kickRollSpeed;

        if (started) { // tracks: forward travel, plus opposite ways when turning
            float forward = (float) (-dx * sin + dz * cos) * 16F;
            float turn = (float) Math.toRadians(wrap(yaw - lastYaw)) * 20F;
            now.trackLeft += forward + turn;
            now.trackRight += forward - turn;
            if (Math.abs(now.trackLeft) > 4000F || Math.abs(now.trackRight) > 4000F) {
                float a = (float) Math.floor(now.trackLeft / LOOP) * LOOP, b = (float) Math.floor(now.trackRight / LOOP) * LOOP;
                now.trackLeft -= a;
                old.trackLeft -= a;
                now.trackRight -= b;
                old.trackRight -= b;
            }
        }
        lastYaw = yaw;
        lastY = (float) y;
        started = true;
    }

    /**
     * A shot. turret is the turret's heading relative to the hull, in Minecraft degrees (positive turns
     * right). The hull is thrown the other way and its near end lifts.
     */
    public void fire(float turret, float strength) {
        double r = Math.toRadians(turret);
        float forward = (float) Math.cos(r), left = (float) -Math.sin(r);
        backXSpeed -= left * strength;
        backZSpeed -= forward * strength;
        kickPitchSpeed += forward * strength * 0.9F; // nose up
        kickRollSpeed += left * strength * 0.9F;     // near side up
    }

    /** A place on the track loop: {z, y, angle}. 0 is the front of the bottom run, travelling backwards. */
    public static float[] loop(float distance) {
        float s = distance % LOOP;
        if (s < 0) s += LOOP;
        float arc = (float) Math.PI * RADIUS;
        if (s < STRAIGHT) return new float[]{END_Z - s, 0F, 0F};
        s -= STRAIGHT;
        if (s < arc) { // round the rear wheel
            float a = s / RADIUS;
            return new float[]{-END_Z - RADIUS * (float) Math.sin(a), RADIUS - RADIUS * (float) Math.cos(a), (float) Math.toDegrees(a)};
        }
        s -= arc;
        if (s < STRAIGHT) return new float[]{-END_Z + s, 2 * RADIUS, 180F};
        s -= STRAIGHT;
        float a = s / RADIUS;
        return new float[]{END_Z + RADIUS * (float) Math.sin(a), RADIUS + RADIUS * (float) Math.cos(a), 180F + (float) Math.toDegrees(a)};
    }

    /** The bend in the bottom run at z, taken from the three wheels. */
    public static float dentAt(float[] dent, float z) {
        float at = clamp(z / WHEEL_SPACING + 1F, 0F, 2F);
        int i = Math.min(1, (int) at);
        return dent[i] + (dent[i + 1] - dent[i]) * (at - i);
    }
}
