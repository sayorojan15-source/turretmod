package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/**
 * War Machine X's skeleton and animations: turns a pose into where every part of the mesh goes.
 * Model pixels, +z forward, the machine's right is -x. Index 0 is the right side, 1 the left.
 * No Minecraft types, so the server can use it for muzzle positions and it can be previewed outside the game.
 */
public final class WarRig {
    public static final float HIP_X = 14F, HIP_Y = 48F, ANKLE = 7F, THIGH = 23F, SHIN = 23F, STANCE_X = 24F;
    public static final float WAIST_Y = 50F;
    public static final float SHOULDER_X = 28F, SHOULDER_Y = 69F, UPPER_ARM = 17F, NOZZLE = 39F;
    public static final float RAIL_X = 11F, RAIL_Y = 89F, RAIL_Z = -17F, RAIL_MUZZLE = 59F;
    /** The guns ride raised at this angle and fold down level to fire. */
    public static final float RAIL_REST = 45F;
    public static final float POD_X = 28F, POD_Y = 85F, POD_Z = -2F;

    public static final class Pose {
        public float hip = HIP_Y, sway, roll, hipTwist;
        public final float[][] ankle = {{-STANCE_X, ANKLE, -1F}, {STANCE_X, ANKLE, 1F}};
        public final float[] footYaw = new float[2];
        public float twist, lean = 7F;                  // the whole upper body
        public final float[] swing = {4F, 6F}, elbow = {18F, 22F}, out = {9F, 9F};
        public float railPitch = RAIL_REST, railKick, podPitch;
        public final float[] in = new float[2];          // arms turned inwards, across the chest
        public float turn, hipPitch;                     // the whole machine turned round; its rear tipped up
    }

    public record Placed(String part, float[] m) {}

    private WarRig() {}

    // ---------------- 3x4 matrices ----------------

    public static float[] identity() {
        return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
    }

    public static float[] mul(float[] a, float[] b) {
        float[] r = new float[12];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 4; j++) {
                r[i * 4 + j] = a[i * 4] * b[j] + a[i * 4 + 1] * b[4 + j] + a[i * 4 + 2] * b[8 + j] + (j == 3 ? a[i * 4 + 3] : 0);
            }
        }
        return r;
    }

    public static float[] move(float x, float y, float z) {
        return new float[]{1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z};
    }

    public static float[] turnX(float degrees) {
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        return new float[]{1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0};
    }

    public static float[] turnY(float degrees) {
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        return new float[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0};
    }

    public static float[] turnZ(float degrees) {
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        return new float[]{c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0};
    }

    public static float[] apply(float[] m, float x, float y, float z) {
        return new float[]{m[0] * x + m[1] * y + m[2] * z + m[3], m[4] * x + m[5] * y + m[6] * z + m[7],
                m[8] * x + m[9] * y + m[10] * z + m[11]};
    }

    private static float[] chain(float[]... all) {
        float[] m = all[0];
        for (int i = 1; i < all.length; i++) m = mul(m, all[i]);
        return m;
    }

    // ---------------- the skeleton ----------------

    /** Upper body: rides on the hips, leans and twists about the waist. */
    public static float[] torso(Pose p) {
        return chain(move(p.sway, p.hip - HIP_Y + WAIST_Y, 0), turnY(-p.twist), turnZ(p.roll), turnX(p.lean),
                move(0, -WAIST_Y, 0));
    }

    public static float[] upperArm(Pose p, int side) {
        float sign = side == 0 ? -1 : 1;
        return chain(torso(p), move(sign * SHOULDER_X, SHOULDER_Y, 0), turnY(-sign * p.in[side]), turnZ(sign * p.out[side]), turnX(-p.swing[side]));
    }

    public static float[] forearm(Pose p, int side) {
        return chain(upperArm(p, side), move(0, -UPPER_ARM, 0), turnX(-p.elbow[side]));
    }

    public static float[] rail(Pose p, int side) {
        return chain(torso(p), move((side == 0 ? -1 : 1) * RAIL_X, RAIL_Y, RAIL_Z), turnX(-p.railPitch),
                move(0, 0, -p.railKick));
    }

    public static float[] pod(Pose p, int side) {
        return chain(torso(p), move((side == 0 ? -1 : 1) * POD_X, POD_Y, POD_Z), turnX(-p.podPitch));
    }

    /** Tip of the flamethrower, on the left arm. */
    public static float[] nozzle(Pose p) {
        return apply(forearm(p, 1), 0, -NOZZLE, 0);
    }

    public static float[] railMuzzle(Pose p, int side) {
        return apply(rail(p, side), 0, 0, RAIL_MUZZLE);
    }

    public static float[] podMouth(Pose p, int side, int tube) {
        return apply(pod(p, side), tube == 0 ? -3.8F : 3.8F, 0, 9F);
    }

    /** Knee for a hip and ankle given as (forward, up); it bends forwards. */
    static double[] knee(double hipZ, double hipY, double footZ, double footY) {
        double dz = footZ - hipZ, dy = footY - hipY, length = Math.hypot(dz, dy);
        double reach = Math.max(1, Math.min(THIGH + SHIN - 0.01, length));
        double nz = length < 1e-6 ? 0 : dz / length, ny = length < 1e-6 ? -1 : dy / length;
        double along = (THIGH * THIGH + reach * reach - SHIN * SHIN) / (2 * reach);
        double off = Math.sqrt(Math.max(0, THIGH * THIGH - along * along));
        return new double[]{hipZ + nz * along - ny * off, hipY + ny * along + nz * off};
    }

    /** Puts the origin at a, with -y pointing to b and +z kept forward. */
    private static float[] bone(float ax, float ay, float az, float bx, float by, float bz) {
        float yx = ax - bx, yy = ay - by, yz = az - bz;
        float l = (float) Math.sqrt(yx * yx + yy * yy + yz * yz);
        yx /= l; yy /= l; yz /= l;
        float xx = 1 - yx * yx, xy = -yx * yy, xz = -yx * yz;
        float n = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= n; xy /= n; xz /= n;
        float zx = xy * yz - xz * yy, zy = xz * yx - xx * yz, zz = xx * yy - xy * yx;
        return new float[]{xx, yx, zx, ax, xy, yy, zy, ay, xz, yz, zz, az};
    }

    public static List<Placed> build(Pose p) {
        List<Placed> out = new ArrayList<>();
        float[] hips = chain(move(p.sway, p.hip - HIP_Y, 0), turnY(-p.hipTwist), move(0, HIP_Y, 0), turnX(p.hipPitch),
                move(0, -HIP_Y, 0));
        out.add(new Placed("pelvis", hips));
        for (int i = 0; i < 2; i++) {
            float[] joint = apply(hips, i == 0 ? -HIP_X : HIP_X, HIP_Y, 0);
            float hx = joint[0], hz = joint[2];
            float ax = p.ankle[i][0], ay = p.ankle[i][1], az = p.ankle[i][2];
            double[] k = knee(hz, p.hip, az, ay);
            float kx = (hx + ax) / 2F, ky = (float) k[1], kz = (float) k[0];
            String side = i == 0 ? "_r" : "_l";
            out.add(new Placed("thigh" + side, bone(hx, p.hip, hz, kx, ky, kz)));
            out.add(new Placed("shin", bone(kx, ky, kz, ax, ay, az)));
            out.add(new Placed("foot", mul(move(ax, ay, az), turnY(-p.footYaw[i]))));
        }
        out.add(new Placed("torso", torso(p)));
        out.add(new Placed("upperarm_r", upperArm(p, 0)));
        out.add(new Placed("upperarm_l", upperArm(p, 1)));
        out.add(new Placed("fist", forearm(p, 0)));
        out.add(new Placed("flamer", forearm(p, 1)));
        for (int i = 0; i < 2; i++) {
            out.add(new Placed("rail", rail(p, i)));
            out.add(new Placed("railmount", mul(torso(p), move((i == 0 ? -1 : 1) * RAIL_X, 0, 0))));
            out.add(new Placed("pod", pod(p, i)));
        }
        return out;
    }

    // ---------------- animations ----------------
    // Keyframed from the reference video. Every key is a change from the standing pose:
    // hip height, lean, twist, roll, hip twist; right arm swing/elbow/out; left arm swing/elbow/out;
    // right foot x/y/z; left foot x/y/z.

    private static final int HIP = 0, LEAN = 1, TWIST = 2, ROLL = 3, HIPTWIST = 4, ARM = 5, FOOT = 11, ARMIN = 17, TURN = 19, CHANNELS = 20;

    /** 0 before from, 1 after to, smooth between. */
    public static float ramp(float t, float from, float to) {
        float x = Math.max(0F, Math.min(1F, (t - from) / (to - from)));
        return x * x * (3 - 2 * x);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float[] key(float t, float... v) {
        float[] k = new float[CHANNELS + 1];
        k[0] = t;
        System.arraycopy(v, 0, k, 1, v.length); // channels left off stay at nothing
        return k;
    }

    private static final float[] REST = new float[CHANNELS];

    /** Deep wide crouch with the fist flung out, then up with the flamethrower ready. Ticks after touchdown. */
    private static final float[][] LANDING = {
            key(-1,   2,  2,   0,  0,  0,    -4, -8,  12,   10,  6, 18,   -1,  9,  6,    1,  7, -2),
            key(3,  -21, 30,   4,  0,  0,     6, -4,  42,   60, 30, 55,   -8,  0,  6,    8,  0, -5),
            key(8,  -18, 28,   2,  0,  0,     8,  0,  34,    22, 32, 17,  -8,  0,  6,    8,  0, -5),
            key(21, -19, 29,  -2,  0,  0,     8,  0,  34,    22, 32, 17,  -8,  0,  6,    8,  0, -5),
            key(29,  -8,  8,  14,  0,  4,    -2,  6,  16,   36, 62,  8,   -7,  0,  4,    7,  0, -4),
            key(34,  -6,  6,  10,  0,  2,    -2,  6,  12,   34, 58,  8,   -6,  0,  3,    6,  0, -3),
            key(40,   0,  0,   0,  0,  0,     0,  0,   0,    0,  0,  0,    0,  0,  0,    0,  0,  0)};

    /** Left leg high with the right fist raised, slammed into a wide squat, then up again. */
    private static final float[][] STOMPING = {
            key(0,    0,  0,   0,  0,  0,     0,  0,   0,    0,  0,  0,    0,  0,  0,    0,  0,  0),
            key(9,    3, -10, -12, 13,  6,   50,  45, 108,   18, 30, 55,    3,  0,  0,    9, 30,  6),
            key(14,   3, -12, -14, 14,  8,   58,  52, 118,   20, 30, 60,    3,  0,  0,   11, 34,  8),
            key(17, -19, 27,   2,  0,  0,     4,  0,  36,    2, -4, 34,   -8,  0,  5,    9,  0, -2),
            key(29, -17, 25,   0,  0,  0,     4,  0,  34,    2, -4, 32,   -8,  0,  5,    9,  0, -2),
            key(36,  -9, 10,   8,  0,  0,     0,  4,  20,   34, 60, 10,   -7,  0,  4,    8,  0, -2),
            key(44,   0,  0,   0,  0,  0,     0,  0,   0,    0,  0,  0,    0,  0,  0,    0,  0,  0)};

    /** A wide right hook: wind back with the whole body, swing right across, hold, come back. */
    private static final float[][] PUNCHING = {
            key(0,    0,  0,   0,  0,  0,     0,  0,   0,    0,  0,  0,    0,  0,  0,    0,  0,  0),
            key(9,  -10,  8,  24,  0, 10,   -20, 20,  48,   36, 60,  8,   -7,  0, -4,    9,  0,  5),
            key(17, -13,  0,  40,  5, 20,   -42, 26,  78,   44, 50, 20,   -8,  0, -7,   10,  0,  7),
            key(21, -14, 24, -34, -5, -16,   84, -6,   2,  -26, 20, 28,   -7,  0,  7,    9,  0, -7),
            key(25, -15, 30, -46, -6, -24,   66, 44, -30,  -30, 24, 30,   -7,  0,  8,    9,  0, -8),
            key(36, -13, 25, -42, -5, -22,   62, 46, -28,  -28, 24, 28,   -7,  0,  8,    9,  0, -8),
            key(44,  -8,  8, -12,  0, -4,    38, 70,  10,   30, 56,  8,   -6,  0,  3,    7,  0, -3),
            key(52,   0,  0,   0,  0,  0,     0,  0,   0,    0,  0,  0,    0,  0,  0,    0,  0,  0)};

    // Shield Twerk, timed off the reference video (20 ticks a second from its 3 second mark).
    // hip, lean, twist, roll, hip twist; right arm swing/elbow/out; left arm; right foot; left foot; arms in; turn
    private static final float[][] SHIELDING = {
            key(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            key(6, -4, -3, 32, 0, 8, -9, 22, 79, 65, 76, 16, -5, 0, 0, 5, 0, 0, -11, -45, 0),
            key(9, -4, -4, 26, 0, 6, -9, 22, 79, 65, 76, 16, -5, 0, 0, 5, 0, 0, -11, -45, 0),
            key(12, -10, 8, -18, 0, -4, 8, 75, 37, 16, 72, 38, -6, 0, 0, 6, 0, 0, 53, 47, 0),
            key(14, -8, 6, -36, -2, -9, 8, 75, 37, 16, 72, 38, -6, 0, 0, 6, 0, 0, 53, 47, 0),
            key(16, -5, 8, -44, -3, -11, 4, 86, 52, 2, 82, 52, -6, 0, 0, 6, 0, 0, -1, -1, 0),
            key(18, -7, 4, -14, 0, -4, 4, 86, 52, 2, 82, 52, -6, 0, 0, 6, 0, 0, -1, -1, 0),
            key(20, -11, 9, -10, 0, -2, 8, 75, 37, 16, 72, 38, -6, 0, 0, 6, 0, 0, 53, 47, 0),
            key(22, -7, 6, -38, -3, -10, -9, 22, 79, 16, 72, 38, -6, 0, 0, 6, 0, 0, -11, 47, 0),
            key(24, -4, -7, 0, 0, 0, 83, 82, 4, 81, 78, 4, -6, 0, 0, 6, 0, 0, -80, -80, 0),
            key(27, -11, 10, -22, 0, -6, 8, 75, 37, 16, 72, 38, -6, 0, 0, 6, 0, 0, 53, 47, 0),
            key(29, -6, 2, -36, -2, -9, 8, 75, 37, 2, 82, 52, -6, 0, 0, 6, 0, 0, 53, -1, 0),
            key(31, -5, -6, -8, 0, -2, 83, 82, 4, 81, 78, 4, -6, 0, 0, 6, 0, 0, -80, -80, 0),
            key(33, -8, 14, -46, -3, -12, 8, 75, 37, 4, 86, 52, -6, 0, 0, 6, 0, 0, 53, -1, 0),
            key(35, -11, 26, -78, -4, -20, 8, 75, 37, 4, 86, 52, -6, 0, 0, 6, 0, 0, 53, -1, 0),
            key(37, -11, 27, -74, -4, -18, 8, 75, 37, 4, 86, 52, -6, 0, 0, 6, 0, 0, 53, -1, 0),
            key(39, -4, 0, 0, 0, 0, 4, 86, 52, 2, 82, 52, -7, 5, 0, 7, 0, 0, -1, -1, 25),
            key(41, -3, 0, 8, 0, 2, 4, 86, 52, 2, 82, 52, -7, 5, 0, 7, 0, 0, -1, -1, 95),
            key(43, -2, -6, 0, 0, 0, 4, 86, 52, 2, 82, 52, -10, 0, 6, 10, 0, 6, -1, -1, 180),
            key(45, -19, 30, 0, 0, 0, -24, 7, 24, -26, 3, 24, -12, 0, 9, 12, 0, 9, 32, 31, 180),
            key(49, -19, 32, 0, 0, 0, -24, 7, 24, -26, 3, 24, -12, 0, 9, 12, 0, 9, 32, 31, 180),
            key(53, -17, 28, 0, 0, 0, -24, 7, 24, -26, 3, 24, -12, 0, 9, 12, 0, 9, 32, 31, 180),
            key(56, -15, 30, -48, -5, -12, -20, 33, 50, -22, 29, 50, -12, 0, 10, 12, 0, 10, 59, 58, 180),
            key(59, -14, 34, -70, -8, -18, -20, 33, 50, -22, 29, 50, -12, 0, 10, 12, 0, 10, 59, 58, 180),
            key(90, -14, 34, -70, -8, -18, -20, 33, 50, -22, 29, 50, -12, 0, 10, 12, 0, 10, 59, 58, 180),
            key(93, -13, 32, -58, -7, -14, -20, 33, 50, -22, 29, 50, -12, 0, 10, 12, 0, 10, 59, 58, 178),
            key(96, -10, 24, -36, -4, -9, 4, 86, 52, 2, 82, 52, -7, 5, 0, 7, 0, 0, -1, -1, 150),
            key(99, -7, 8, 0, 0, 0, 4, 86, 52, 2, 82, 52, -7, 5, 0, 7, 0, 0, -1, -1, 75),
            key(104, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)};

    /** Plasma Overcharge: a fist flung up, a curl, then a wide low stance while the guns do the work. */
    private static final float[][] OVERCHARGING = {
            key(0,     0,  0,   0,   0, 0,    0,  0,   0,    0,  0,   0,    0, 0,  0,    0, 0,  0),
            key(2,    -6, 20,  68,   4, 14,   40, 50,  20,  -20, 30,  30,   -5, 0,  0,    8, 0,  4,  -30,  10, 0),
            key(5,    -3, -6, -22,   6, -6,  115, 35,   7,  -47, 43,  42,   -5, 0,  0,    8, 6,  8,  -77,  32, 0),
            key(8,   -16, 32,   0,   0, 0,    2, 61,  19,    0, 58,  19,   -8, 0, -3,    8, 0,  5,   48,  48, 0),
            key(15,  -14, 12,   0,   0, 0,  -36, 30,  46,  -37, 26,  46,  -10, 0, -6,   10, 0, 10,   27,  26, 0),
            key(146, -14, 12,   0,   0, 0,  -36, 30,  46,  -37, 26,  46,  -10, 0, -6,   10, 0, 10,   27,  26, 0),
            key(160,   0,  0,   0,   0, 0,    0,  0,   0,    0,  0,   0,    0, 0,  0,    0, 0,  0)};

    // Death, timed off the reference video (from its 17.5 second mark). Same channels as above; right is screen left.
    private static final float[][] DYING = {
            key(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            key(3, -2, -24, -12, -3, -3, 75, 48, 72, 80, 42, 72, -3, 0, -2, 3, 0, 2, -70, -70),
            key(7, -1, -21, -18, -2, -4, 70, 62, 65, 88, 45, 66, -3, 0, -2, 3, 0, 2, -60, -70),
            key(10, -4, -8, 2, 3, 0, 50, 72, 10, 50, 50, 52, -4, 0, -4, 4, 0, 3, 40, -28),
            key(13, -6, -4, -20, 4, -5, 50, 72, 10, 50, 50, 52, -4, 0, -4, 4, 0, 3, 40, -28),
            key(17, -6, 4, -30, 8, -8, 22, 55, 6, 42, 40, 40, -4, 0, -4, 4, 0, 3, 34, -10),
            key(20, -6, 0, -12, 3, -3, 22, 55, 6, 42, 40, 40, -4, 0, -4, 4, 0, 3, 34, -10),
            key(23, -4, -7, 24, -8, 6, -6, 45, 30, 52, 30, 44, -4, 0, -4, 4, 0, 3, 8, -10),
            key(28, -10, 10, 4, 10, 1, 24, 60, 8, 36, 36, 30, -5, 0, -8, 5, 0, 5, 32, -4),
            key(33, -19, 30, -18, 18, -4, 42, 66, 8, 30, 22, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(40, -17, 27, -8, 15, -2, 38, 64, 8, 27, 20, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(48, -19, 30, 20, 20, 5, 42, 66, 8, 30, 22, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(55, -17, 27, 4, 15, 1, 38, 64, 8, 27, 20, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(63, -18, 31, 14, 18, 4, 42, 66, 8, 30, 22, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(75, -17, 28, -6, 15, -2, 38, 64, 8, 27, 20, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(87, -18, 30, -24, 18, -6, 42, 66, 8, 30, 22, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(93, -20, 36, -28, 23, -7, 48, 70, 6, 10, 12, 30, -6, 0, -11, 6, 0, 7, 42, 0),
            key(100, -18, 28, 0, 16, 0, 38, 64, 8, 27, 20, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(108, -17, 24, 8, 15, 2, 38, 64, 8, 27, 20, 18, -6, 0, -11, 6, 0, 7, 40, 2),
            key(116, -16, 20, 26, 13, 6, 32, 60, 12, 20, 20, 20, -6, 0, -11, 6, 0, 7, 34, 2),
            key(123, -19, 32, 4, 19, 1, 46, 68, 8, 32, 24, 16, -6, 0, -11, 6, 0, 7, 40, 2),
            key(127, -20, 34, -10, 20, -2, 46, 68, 8, 32, 24, 16, -6, 0, -11, 6, 0, 7, 40, 2)};

    /** Poses the death, so many ticks after it was destroyed. */
    public static void die(Pose p, float t) {
        play(p, DYING, t);
        p.sway -= 4F * ramp(t, 24, 34); // its weight goes over to the right leg as that gives
        p.railPitch += p.lean * 0.45F * ramp(t, 24, 34); // the guns stay partly cocked up as it doubles over
    }

    /** Cannon stance: feet wide, leaning into the guns, arms hung out low. */
    private static final float[] BRACE = {-11, 18, 0, 0, 0,  4, 2, 17,  -2, -6, 15,  -8, 0, 4,  8, 0, -4,  0, 0, 0};

    private static void add(Pose p, float[] d, float w) {
        p.hip += d[HIP] * w;
        p.lean += d[LEAN] * w;
        p.twist += d[TWIST] * w;
        p.roll += d[ROLL] * w;
        p.hipTwist += d[HIPTWIST] * w;
        for (int i = 0; i < 2; i++) {
            p.swing[i] += d[ARM + i * 3] * w;
            p.elbow[i] += d[ARM + i * 3 + 1] * w;
            p.out[i] += d[ARM + i * 3 + 2] * w;
            for (int k = 0; k < 3; k++) p.ankle[i][k] += d[FOOT + i * 3 + k] * w;
            p.in[i] += d[ARMIN + i] * w;
        }
        p.turn += d[TURN] * w;
    }

    /** Speed through a key: carried on when the motion continues, zero at a turn or a hold (no overshoot). */
    private static float slope(float[][] keys, int i, int c) {
        if (i <= 0 || i >= keys.length - 1) return 0F;
        float before = (keys[i][c] - keys[i - 1][c]) / (keys[i][0] - keys[i - 1][0]);
        float after = (keys[i + 1][c] - keys[i][c]) / (keys[i + 1][0] - keys[i][0]);
        if (before * after <= 0) return 0F;
        return 2 * before * after / (before + after);
    }

    private static void play(Pose p, float[][] keys, float t) {
        int i = 0;
        while (i < keys.length - 2 && t > keys[i + 1][0]) i++;
        float span = keys[i + 1][0] - keys[i][0];
        float u = Math.max(0F, Math.min(1F, (t - keys[i][0]) / span)), u2 = u * u, u3 = u2 * u;
        float[] d = new float[CHANNELS];
        for (int c = 1; c <= CHANNELS; c++) {
            float from = keys[i][c], to = keys[i + 1][c];
            d[c - 1] = (2 * u3 - 3 * u2 + 1) * from + (u3 - 2 * u2 + u) * span * slope(keys, i, c)
                    + (-2 * u3 + 3 * u2) * to + (u3 - u2) * span * slope(keys, i + 1, c);
        }
        add(p, d, 1F);
    }

    /** Falling and landing. since is ticks after touchdown, negative while still in the air. */
    public static void arrive(Pose p, float since) {
        if (since < WarSpec.SETTLE) play(p, LANDING, since);
    }

    /** Poses an ability, so many ticks after it began. elevation is the angle up to the target in degrees. */
    public static void act(Pose p, int action, float t, float elevation) {
        if (action == WarSpec.NONE || t < 0 || t > WarSpec.duration(action)) return;
        float end = WarSpec.duration(action);
        float w = ramp(t, 0, 10) * (1F - ramp(t, end - 12, end));
        if (action == WarSpec.PUNCH) {
            play(p, PUNCHING, t);
        } else if (action == WarSpec.STOMP) {
            play(p, STOMPING, t);
        } else if (action == WarSpec.FLAME) {
            p.swing[1] = mix(p.swing[1], 34F + elevation * 0.5F, w);
            p.elbow[1] = mix(p.elbow[1], 56F + elevation * 0.5F, w);
            p.out[1] = mix(p.out[1], 6F, w);
            p.out[0] += 16F * w;
            p.hip -= 6F * w;
            p.lean += 6F * w;
            p.twist += (float) Math.sin(t * 0.14F) * 9F * w; // hoses it from side to side
            for (int i = 0; i < 2; i++) p.ankle[i][0] += (i == 0 ? -5F : 5F) * w;
        } else if (action == WarSpec.ROCKETS) {
            add(p, BRACE, w * 0.6F);
            p.podPitch = mix(p.podPitch, 18F + Math.max(0F, elevation) + p.lean, w);
            for (int i = 0; i < WarSpec.ROCKET_COUNT; i++) {
                float since = t - (WarSpec.ROCKET_FIRST + i * WarSpec.ROCKET_GAP);
                if (since >= 0 && since < 5) p.lean -= 3.5F * (1F - since / 5F);
            }
        } else if (action == WarSpec.SHIELD) {
            play(p, SHIELDING, t);
            // doubled over in the dance, the rail guns hang muzzle down past its shoulder
            p.railPitch = mix(p.railPitch, -6F, ramp(t, 52, 60) * (1F - ramp(t, 91, 99)));
            float on = ramp(t, WarSpec.TWERK_FROM - 2, WarSpec.TWERK_FROM + 3)
                    * (1F - ramp(t, WarSpec.TWERK_TO - 3, WarSpec.TWERK_TO + 1));
            if (on > 0) { // the rear drops on each beat of the recording and throws the body from side to side
                double phase = (t - WarSpec.TWERK_FIRST) / WarSpec.TWERK_BEAT * Math.PI * 2;
                float beat = -(float) Math.cos(phase);
                p.hipPitch += (19F + 16F * beat) * on;
                p.hip += (-1F + 4F * beat) * on;
                p.lean += -5F * beat * on;
                p.twist += (float) Math.sin(phase) * 7F * on;
                p.hipTwist += (float) Math.sin(phase) * 9F * on;
                p.sway += (float) Math.sin(phase / 2) * 3F * on;
            }
        } else if (action == WarSpec.PLASMA) {
            play(p, OVERCHARGING, t);
            float ready = ramp(t, 14, 38) * (1F - ramp(t, end - 14, end - 2));
            p.railPitch = mix(p.railPitch, elevation + p.lean, ready);
            float charge = ramp(t, 14, WarSpec.PLASMA_FIRE) * (1F - ramp(t, WarSpec.PLASMA_FIRE, WarSpec.PLASMA_FIRE + 2));
            p.lean += (float) Math.sin(t * 2.4F) * 0.9F * charge;
            float firing = ramp(t, WarSpec.PLASMA_FIRE, WarSpec.PLASMA_FIRE + 3)
                    * (1F - ramp(t, WarSpec.PLASMA_FIRE + WarSpec.PLASMA_TICKS, WarSpec.PLASMA_FIRE + WarSpec.PLASMA_TICKS + 6));
            p.lean += (-5F + (float) Math.sin(t * 3.1F) * 0.8F) * firing; // shoved back by its own guns
            p.railKick += (3F + (float) Math.sin(t * 4.3F)) * firing;
        } else if (action == WarSpec.RAIL) {
            add(p, BRACE, w);
            float first = t - WarSpec.RAIL_FIRE, since = first >= WarSpec.RAIL_GAP ? first - WarSpec.RAIL_GAP : first;
            p.railPitch = mix(p.railPitch, elevation + p.lean, ramp(t, 0, 1) * (1F - ramp(t, end - 16, end)));
            if (since >= 0) {
                float kick = since < 1.5F ? since / 1.5F : Math.max(0F, 1F - (since - 1.5F) / 14F);
                p.railKick = 9F * kick;
                p.railPitch -= 9F * kick; // the body rocks back further than the guns are allowed to
                p.lean -= 13F * kick;
                p.hip += 3F * kick;
                p.out[0] += 8F * kick;
                p.out[1] += 8F * kick;
            }
        }
    }
}
