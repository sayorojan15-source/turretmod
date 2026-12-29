package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/**
 * Alpha Predator's skeleton and animations, keyframed from the reference video. The hands and the launcher
 * are placed directly and the arms reach for them, so the launcher is always really held, or really planted.
 * Model pixels, +z forward, its right is -x. No Minecraft types.
 */
public final class AlphaRig {
    public static final float HIP_X = 13F, HIP_Y = 40F, ANKLE = 12F, THIGH = 16F, SHIN = 16F, STANCE_X = 19F;
    public static final float WAIST_Y = 48F, SHOULDER_X = 33F, SHOULDER_Y = 74F, UPPER = 20F, FORE = 24F;
    public static final float NECK_Y = 82F, NECK_Z = 8F;

    public static final float LAUNCHER_SIZE = 1.14F;
    /** Where the core sits, inside the chest behind the two doors (torso space). */
    public static final float CORE_Y = 67F, CORE_Z = 10.8F;

    // channels
    static final int HIP = 0, LEAN = 1, TWIST = 2, ROLL = 3, HEADX = 4, HEADY = 5, LHX = 6, LHY = 7, LHZ = 8,
            GX = 9, GY = 10, GZ = 11, GPITCH = 12, GYAW = 13, GROLL = 14, RFX = 15, RFY = 16, RFZ = 17,
            LFX = 18, LFY = 19, LFZ = 20, FREE = 21, RHX = 22, RHY = 23, RHZ = 24, PLANT = 25, CORE = 26,
            DOOR = 27, CHANNELS = 28;

    /** Standing: everything an animation changes is measured from this. */
    private static final float[] REST = new float[CHANNELS];

    static {
        REST[HIP] = HIP_Y - 1;
        REST[LEAN] = 5;
        REST[LHX] = 44; REST[LHY] = 40; REST[LHZ] = 8;
        REST[GX] = -37; REST[GY] = 112; REST[GZ] = 4; REST[GPITCH] = 7;
        REST[RFX] = -STANCE_X; REST[RFY] = ANKLE; REST[RFZ] = -1;
        REST[LFX] = STANCE_X; REST[LFY] = ANKLE; REST[LFZ] = 1;
        REST[RHX] = -44; REST[RHY] = 40; REST[RHZ] = 8;
    }

    public static final class Pose {
        public final float[] c = REST.clone();
        /** Spin of the left hand, for the flamethrower, in degrees. */
        public float spin;
    }

    public record Placed(String part, float[] m) {}

    private AlphaRig() {}

    // ---------------- the skeleton ----------------

    private static float[] chain(float[]... all) {
        float[] m = all[0];
        for (int i = 1; i < all.length; i++) m = WarRig.mul(m, all[i]);
        return m;
    }

    private static float[] scale(float s) {
        return new float[]{s, 0, 0, 0, 0, s, 0, 0, 0, 0, s, 0};
    }

    public static float[] torso(Pose p) {
        float[] c = p.c;
        return chain(WarRig.move(0, c[HIP] - HIP_Y + WAIST_Y, 0), WarRig.turnY(-c[TWIST]), WarRig.turnZ(c[ROLL]),
                WarRig.turnX(c[LEAN]), WarRig.move(0, -WAIST_Y, 0));
    }

    public static float[] head(Pose p) {
        return chain(torso(p), WarRig.move(0, NECK_Y, NECK_Z), WarRig.turnY(-p.c[HEADY]), WarRig.turnX(p.c[HEADX]),
                WarRig.move(0, -NECK_Y, -NECK_Z));
    }

    /** The launcher follows the body while carried, and stays where it was put while planted. */
    public static float[] launcher(Pose p) {
        float[] c = p.c;
        float carried = 1F - Math.max(0F, Math.min(1F, c[PLANT]));
        return chain(WarRig.move(0, (c[HIP] - REST[HIP]) * carried, 0), WarRig.turnY(-c[TWIST] * carried),
                WarRig.move(c[GX], c[GY], c[GZ]), WarRig.turnY(-c[GYAW]), WarRig.turnX(-c[GPITCH]), WarRig.turnZ(c[GROLL]), scale(LAUNCHER_SIZE));
    }

    private static float[] sub(float[] a, float[] b) { return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }

    private static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static float[] unit(float[] a) {
        float l = (float) Math.sqrt(dot(a, a));
        return l < 1e-5F ? new float[]{0, -1, 0} : new float[]{a[0] / l, a[1] / l, a[2] / l};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** Origin at a with -y towards b; side is the direction the part's +x should lean to. */
    private static float[] bone(float[] a, float[] b, float[] side, float[] spare) {
        float[] y = unit(sub(a, b));
        float[] ref = Math.abs(dot(side, y)) > 0.93F ? spare : side;
        float k = dot(ref, y);
        float[] x = unit(new float[]{ref[0] - y[0] * k, ref[1] - y[1] * k, ref[2] - y[2] * k});
        float[] z = cross(x, y);
        return new float[]{x[0], y[0], z[0], a[0], x[1], y[1], z[1], a[1], x[2], y[2], z[2], a[2]};
    }

    /** Where an arm's elbow and wrist end up reaching from shoulder s for target t. */
    private static float[][] reach(float[] s, float[] t, float[] pole) {
        float[] way = sub(t, s);
        float length = (float) Math.sqrt(dot(way, way));
        float[] n = unit(way);
        float d = Math.max(Math.abs(UPPER - FORE) + 1F, Math.min(UPPER + FORE - 0.05F, length));
        float along = (UPPER * UPPER + d * d - FORE * FORE) / (2 * d);
        float off = (float) Math.sqrt(Math.max(0, UPPER * UPPER - along * along));
        float k = dot(pole, n);
        float[] out = unit(new float[]{pole[0] - n[0] * k, pole[1] - n[1] * k, pole[2] - n[2] * k});
        float[] e = {s[0] + n[0] * along + out[0] * off, s[1] + n[1] * along + out[1] * off, s[2] + n[2] * along + out[2] * off};
        float[] w = {s[0] + n[0] * d, s[1] + n[1] * d, s[2] + n[2] * d};
        return new float[][]{s, e, w};
    }

    /** Shoulder, elbow and wrist of one arm (0 right, 1 left), in model pixels before scaling. */
    public static float[][] arm(Pose p, int side) {
        float[] c = p.c, t = torso(p);
        float sign = side == 0 ? -1 : 1;
        float[] s = WarRig.apply(t, sign * SHOULDER_X, SHOULDER_Y, 0);
        float[] target;
        if (side == 1) {
            target = WarRig.apply(t, c[LHX], c[LHY], c[LHZ]);
        } else {
            float[] grip = WarRig.apply(launcher(p), 0, -22F, -6F), free = WarRig.apply(t, c[RHX], c[RHY], c[RHZ]);
            float f = Math.max(0F, Math.min(1F, c[FREE]));
            target = new float[]{grip[0] + (free[0] - grip[0]) * f, grip[1] + (free[1] - grip[1]) * f, grip[2] + (free[2] - grip[2]) * f};
        }
        float[] pole = {t[0] * sign * 1F - t[2] * 0.6F, t[4] * sign - 0.5F - t[6] * 0.6F, t[8] * sign - t[10] * 0.6F};
        return reach(s, target, pole);
    }

    private static float[][] armBones(Pose p, int side) {
        float[][] j = arm(p, side);
        float[] t = torso(p), x = {t[0], t[4], t[8]}, y = {t[1], t[5], t[9]};
        float[] upper = bone(j[0], j[1], x, y), fore = bone(j[1], j[2], x, y);
        float[] hand = chain(fore, WarRig.move(0, -FORE, 0), WarRig.turnY(side == 1 ? p.spin : 0));
        return new float[][]{upper, fore, hand};
    }

    /** Knee for a hip and ankle given as (forward, up); it bends forwards. */
    private static double[] knee(double hipZ, double hipY, double footZ, double footY) {
        double dz = footZ - hipZ, dy = footY - hipY, length = Math.hypot(dz, dy);
        double d = Math.max(1, Math.min(THIGH + SHIN - 0.01, length));
        double nz = length < 1e-6 ? 0 : dz / length, ny = length < 1e-6 ? -1 : dy / length;
        double along = (THIGH * THIGH + d * d - SHIN * SHIN) / (2 * d);
        double off = Math.sqrt(Math.max(0, THIGH * THIGH - along * along));
        return new double[]{hipZ + nz * along - ny * off, hipY + ny * along + nz * off};
    }

    /** Every part with where it goes, already scaled up. coreGone leaves the crushed core out. */
    public static List<Placed> build(Pose p, boolean coreGone) {
        float[] c = p.c;
        List<Placed> out = new ArrayList<>();
        float[] hips = WarRig.mul(WarRig.move(0, c[HIP] - HIP_Y, 0), WarRig.turnY(-c[TWIST] * 0.3F));
        out.add(new Placed("pelvis", hips));
        float[] x = {1, 0, 0}, z = {0, 0, 1};
        for (int i = 0; i < 2; i++) {
            float[] joint = WarRig.apply(hips, i == 0 ? -HIP_X : HIP_X, HIP_Y, 0);
            float ax = c[i == 0 ? RFX : LFX], ay = c[i == 0 ? RFY : LFY], az = c[i == 0 ? RFZ : LFZ];
            double[] k = knee(joint[2], joint[1], az, ay);
            float[] knee = {(joint[0] + ax) / 2F, (float) k[1], (float) k[0]}, ankle = {ax, ay, az};
            out.add(new Placed(i == 0 ? "thigh_r" : "thigh_l", bone(joint, knee, x, z)));
            out.add(new Placed("shin", bone(knee, ankle, x, z)));
            out.add(new Placed("foot", WarRig.move(ax, ay, az)));
        }
        out.add(new Placed("torso", torso(p)));
        float swung = 112F * Math.max(0F, Math.min(1F, c[DOOR]));
        for (int i = 0; i < 2; i++) {
            float hinge = i == 0 ? -11F : 11F;
            out.add(new Placed(i == 0 ? "door_r" : "door_l", chain(torso(p), WarRig.move(hinge, 0, 14F),
                    WarRig.turnY(i == 0 ? -swung : swung), WarRig.move(-hinge, 0, -14F))));
        }
        out.add(new Placed("head", head(p)));
        for (int side = 0; side < 2; side++) {
            float[][] bones = armBones(p, side);
            String s = side == 0 ? "_r" : "_l";
            out.add(new Placed("upperarm" + s, bones[0]));
            out.add(new Placed("forearm" + s, bones[1]));
            out.add(new Placed("hand" + s, bones[2]));
        }
        out.add(new Placed("launcher", launcher(p)));
        if (!coreGone) {
            float[] chest = WarRig.apply(torso(p), 0, CORE_Y, CORE_Z);
            float[] held = WarRig.apply(armBones(p, 1)[2], 0, -14F, 9F);
            float k = Math.max(0F, Math.min(1F, c[CORE]));
            float[] m = torso(p).clone(); // sits square in the chest, and stays so in the fist
            m[3] = chest[0] + (held[0] - chest[0]) * k;
            m[7] = chest[1] + (held[1] - chest[1]) * k;
            m[11] = chest[2] + (held[2] - chest[2]) * k;
            out.add(new Placed("core", m));
        }
        float[] big = scale(AlphaSpec.SCALE);
        out.replaceAll(placed -> new Placed(placed.part(), WarRig.mul(big, placed.m())));
        return out;
    }

    /** A point of the left hand, scaled: the flamethrower's mouth, or where the warhead is held. */
    public static float[] leftHand(Pose p, float down) {
        float[] at = WarRig.apply(armBones(p, 1)[2], 0, -down, 2F);
        return WarRig.apply(scale(AlphaSpec.SCALE), at[0], at[1], at[2]);
    }

    /** The mouth of one of the eight tubes, scaled. */
    public static float[] tube(Pose p, int index) {
        float[] at = WarRig.apply(launcher(p), (index % 2 == 0 ? -5.8F : 5.8F), 13.5F - (index / 2) * 9F, 42F);
        return WarRig.apply(scale(AlphaSpec.SCALE), at[0], at[1], at[2]);
    }

    /** The hollow in the chest where the core seats, scaled. */
    public static float[] socket(Pose p) {
        float[] at = WarRig.apply(torso(p), 0, CORE_Y, 15F);
        return WarRig.apply(scale(AlphaSpec.SCALE), at[0], at[1], at[2]);
    }

    public static float[] eye(Pose p) {
        float[] at = WarRig.apply(head(p), 0, 90.6F, 18.6F);
        return WarRig.apply(scale(AlphaSpec.SCALE), at[0], at[1], at[2]);
    }

    /** The face of the drum on top of the launcher: the detonator that is driven into the ground. */
    public static float[] drum(Pose p) {
        float[] at = WarRig.apply(launcher(p), 0, 43.6F, -20F);
        return WarRig.apply(scale(AlphaSpec.SCALE), at[0], at[1], at[2]);
    }

    /** Dying: after it has swayed, every piece comes away and drops. k runs from 0 to 1. */
    public static List<Placed> scatter(List<Placed> parts, float k) {
        if (k <= 0) return parts;
        List<Placed> out = new ArrayList<>();
        int n = 0;
        for (Placed part : parts) {
            n++;
            float[] b = AlphaMesh.bounds(part.part());
            float mx = (b[0] + b[3]) / 2, my = (b[1] + b[4]) / 2, mz = (b[2] + b[5]) / 2;
            float[] at = WarRig.apply(part.m(), mx, my, mz);
            float thin = Math.min(b[3] - b[0], Math.min(b[4] - b[1], b[5] - b[2])) * 0.5F * AlphaSpec.SCALE;
            float a = (float) Math.sin(n * 12.9898), c = (float) Math.sin(n * 78.233);
            float fall = k * k;
            float nx = at[0] * (1F + 0.45F * k) + a * 8F * k;
            float ny = at[1] + (Math.max(4F, thin) - at[1]) * fall;
            float nz = at[2] + (c * 16F + at[1] * 0.22F) * k;
            float[] turn = WarRig.mul(WarRig.turnX((70F + a * 40F) * k * (c > -0.4F ? 1 : -1)), WarRig.turnZ(c * 65F * k));
            out.add(new Placed(part.part(), chain(WarRig.move(nx, ny, nz), turn, WarRig.move(-at[0], -at[1], -at[2]), part.m())));
        }
        return out;
    }

    // ---------------- animations ----------------

    /** A key: its time, then pairs of channel and change from standing. */
    private static float[] key(float t, float... pairs) {
        float[] k = new float[CHANNELS + 1];
        k[0] = t;
        for (int i = 0; i < pairs.length; i += 2) k[(int) pairs[i] + 1] = pairs[i + 1];
        return k;
    }

    private static final float[][][] KEYS = new float[AlphaSpec.COUNT][][];

    static {
        // braces side on to the weight, levels the launcher and takes the kick of eight rockets
        KEYS[AlphaSpec.ROCKETS] = new float[][]{key(0),
                key(12, HIP, -4, LEAN, 6, TWIST, 14, GY, -4, GZ, -10, GPITCH, -2, RFZ, -7, LFZ, 7),
                key(25, HIP, -6, LEAN, 10, TWIST, -6, GY, -12, GZ, 16, GPITCH, -7, LHX, 4, LHY, 10, LHZ, 10, RFZ, -9, LFZ, 9, RFX, -3, LFX, 3),
                key(42, HIP, -7, LEAN, 2, TWIST, -6, GY, -10, GZ, 8, GPITCH, 2, LHX, 4, LHY, 10, LHZ, 10, RFZ, -9, LFZ, 9, RFX, -3, LFX, 3),
                key(60, HIP, -5, LEAN, 8, TWIST, -4, GY, -12, GZ, 12, GPITCH, -5, LHY, 8, LHZ, 8, RFZ, -8, LFZ, 8),
                key(93)};
        // head drops, shoulders spread, eyes burn
        KEYS[AlphaSpec.BEAM] = new float[][]{key(0),
                key(8, HIP, -5, LEAN, 13, HEADX, 8, LHX, 10, LHY, 8, LHZ, 4, GY, -4, RFZ, -6, LFZ, 6, RFX, -3, LFX, 3),
                key(29, HIP, -6, LEAN, 15, HEADX, 9, LHX, 11, LHY, 8, GY, -5, RFZ, -6, LFZ, 6, RFX, -3, LFX, 3),
                key(44)};
        // crouched and wound to one side, then the head travels right across the field
        KEYS[AlphaSpec.SWEEP] = new float[][]{key(0),
                key(8, HIP, -9, LEAN, 14, TWIST, -34, HEADY, -24, HEADX, 8, LHX, 8, LHY, 12, LHZ, 14, GY, -8, GZ, -6, RFZ, -9, LFZ, 9, RFX, -4, LFX, 4),
                key(20, HIP, -10, LEAN, 16, TWIST, 0, HEADX, 9, LHX, 10, LHY, 14, LHZ, 14, GY, -8, GZ, -6, RFZ, -9, LFZ, 9, RFX, -4, LFX, 4),
                key(32, HIP, -9, LEAN, 14, TWIST, 34, HEADY, 24, HEADX, 8, LHX, 8, LHY, 12, LHZ, 14, GY, -8, GZ, -6, RFZ, -9, LFZ, 9, RFX, -4, LFX, 4),
                key(59)};
        // swung back over the shoulder, over the top, and turned right over so the drum on top (the detonator,
        // with its black hole) is what strikes the ground; the blast, then hauled back the way it came
        KEYS[AlphaSpec.SLAM] = new float[][]{key(0),
                key(15, HIP, -3, LEAN, -10, TWIST, 24, GX, -2, GY, 6, GZ, -12, GPITCH, 48, LHY, 22, LHZ, 24, RFZ, -8, LFZ, 8),
                key(22, HIP, -1, LEAN, -8, TWIST, 12, GY, 20, GZ, 0, GPITCH, 0, LHY, 24, LHZ, 24, RFZ, -8, LFZ, 8),
                key(26, HIP, -6, LEAN, 8, TWIST, -2, GY, 0, GZ, 24, GPITCH, -92, LHY, 20, LHZ, 6, RFZ, -9, LFZ, 9),
                key(30, HIP, -13, LEAN, 26, TWIST, -12, GX, 1, GY, -62, GZ, 31, GPITCH, -187, PLANT, 1, LHX, 6, LHY, 14, LHZ, -14, RFZ, -10, LFZ, 10, RFX, -5, LFX, 5),
                key(48, HIP, -15, LEAN, 29, TWIST, -12, GX, 1, GY, -62, GZ, 31, GPITCH, -187, PLANT, 1, LHX, 8, LHY, 12, LHZ, -16, RFZ, -10, LFZ, 10, RFX, -5, LFX, 5),
                key(60, HIP, -4, LEAN, -8, TWIST, 6, GX, 2, GY, -10, GZ, 24, GPITCH, -115, LHX, 16, LHY, 26, RFZ, -7, LFZ, 7),
                key(72, HIP, -4, LEAN, -4, GY, 4, GZ, 6, GPITCH, -28, LHX, 8, LHY, 14, RFZ, -6, LFZ, 6),
                key(90, HIP, -2, LEAN, 2, GY, -2, GPITCH, 5),
                key(116)};
        // left arm out, two blows on the chest, crouch, then everything thrown open
        KEYS[AlphaSpec.CHEST] = new float[][]{key(0),
                key(13, LEAN, -6, TWIST, 16, LHX, 16, LHY, 44, LHZ, 20, GY, 2),
                key(20, LEAN, 6, TWIST, -8, LHX, -34, LHY, 28, LHZ, 18, HEADX, 6),
                key(27, LEAN, -4, TWIST, 10, LHX, 4, LHY, 38, LHZ, 30),
                key(34, LEAN, 8, TWIST, -10, LHX, -34, LHY, 27, LHZ, 17, HEADX, 8),
                key(43, HIP, -12, LEAN, 20, HEADX, 12, LHX, -28, LHY, 14, LHZ, 24, GY, -10, RFZ, -5, LFZ, 5, RFX, -6, LFX, 6),
                key(48, HIP, -6, LEAN, -16, HEADX, -14, LHX, 20, LHY, 34, LHZ, 4, GY, 8, GX, -8, GPITCH, 20, RFZ, -5, LFZ, 5, RFX, -6, LFX, 6),
                key(70, HIP, -7, LEAN, -10, HEADX, -8, LHX, 20, LHY, 30, LHZ, 6, GY, 6, GX, -7, GPITCH, 14, RFZ, -5, LFZ, 5, RFX, -6, LFX, 6),
                key(95)};
        // turns in, thrusts the spinning hand out and hoses it across
        KEYS[AlphaSpec.FLAME] = new float[][]{key(0),
                key(12, HIP, -5, LEAN, 4, TWIST, -16, LHX, -4, LHY, 12, LHZ, -10, GZ, -8),
                key(22, HIP, -8, LEAN, 12, TWIST, -38, LHX, -18, LHY, 22, LHZ, 38, GY, -4, GZ, -8, RFZ, -9, LFZ, 9, RFX, -3, LFX, 3),
                key(35, HIP, -9, LEAN, 13, TWIST, 0, LHX, -18, LHY, 22, LHZ, 38, GY, -4, GZ, -8, RFZ, -9, LFZ, 9, RFX, -3, LFX, 3),
                key(48, HIP, -8, LEAN, 12, TWIST, 38, LHX, -18, LHY, 22, LHZ, 38, GY, -4, GZ, -8, RFZ, -9, LFZ, 9, RFX, -3, LFX, 3),
                key(64)};
        // deep crouch, off the ground with legs trailing, down hard into another crouch
        KEYS[AlphaSpec.THRUST] = new float[][]{key(0),
                key(17, HIP, -16, LEAN, 22, HEADX, -10, LHX, 6, LHY, 6, LHZ, -16, GY, -10, GZ, -6, RFZ, -4, LFZ, 4, RFX, -5, LFX, 5),
                key(25, HIP, 1, LEAN, 12, LHX, 8, LHY, -4, LHZ, -22, GY, 2, RFY, 5, LFY, 2, RFZ, -9, LFZ, -3),
                key(45, HIP, 0, LEAN, 20, LHX, 14, LHY, 12, LHZ, -18, GY, 0, GPITCH, 6, RFY, 8, LFY, 4, RFZ, -13, LFZ, -6),
                key(60, HIP, -2, LEAN, 2, LHX, 18, LHY, 28, GY, 2, RFY, 3, LFY, 5, RFZ, 2, LFZ, 8),
                key(66, HIP, -17, LEAN, 26, LHX, 6, LHY, 2, LHZ, 20, GY, -16, GZ, 4, RFZ, -7, LFZ, 11, RFX, -6, LFX, 6),
                key(72, HIP, -14, LEAN, 20, LHY, 6, LHZ, 14, GY, -12, RFZ, -7, LFZ, 11, RFX, -6, LFX, 6),
                key(80)};
        // staggers, sets the launcher down, tears out the core, crushes it, and rises
        KEYS[AlphaSpec.CRUSH] = new float[][]{key(0),
                key(5, HIP, -3, LEAN, -16, TWIST, 14, ROLL, -6, HEADX, -18, LHX, 14, LHY, 24, GY, 6, LFZ, -8),
                key(14, HIP, -10, LEAN, 20, TWIST, -10, ROLL, 6, HEADX, 14, LHX, -24, LHY, 18, LHZ, 14, GY, -16, RFZ, 4),
                key(30, HIP, -9, LEAN, 14, HEADX, 8, LHX, -20, LHY, 20, LHZ, 16, GX, -14, GY, -30, GPITCH, -40),
                // planted upright beside it, muzzle to the ground
                key(45, HIP, -14, LEAN, 24, HEADX, 16, LHX, -34, LHY, 22, LHZ, 18, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, FREE, 0),
                key(56, HIP, -15, LEAN, 30, HEADX, 20, LHX, -36, LHY, 22, LHZ, 17, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, FREE, 1, RHX, 34, RHY, 22, RHZ, 16),
                key(80, HIP, -16, LEAN, 32, ROLL, 4, HEADX, 22, LHX, -35, LHY, 23, LHZ, 17, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, FREE, 1, RHX, 35, RHY, 23, RHZ, 16),
                key(92, HIP, -12, LEAN, 16, TWIST, 12, HEADX, 8, LHX, -34, LHY, 24, LHZ, 18, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1),
                // the chest splits open as it draws the arm back, then the hand goes in after the core
                key(101, HIP, -5, LEAN, -8, HEADX, 8, LHX, -12, LHY, 26, LHZ, 30, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, DOOR, 0.7F),
                key(108, HIP, -5, LEAN, -8, HEADX, 12, LHX, -31, LHY, 17, LHZ, 16, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, DOOR, 1),
                key(113, HIP, -6, LEAN, -4, HEADX, 16, LHX, -32, LHY, 17, LHZ, -2, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, DOOR, 1),
                key(119, HIP, -7, LEAN, -2, HEADX, 17, LHX, -32, LHY, 17, LHZ, -2, GX, -20, GY, -64, GZ, 16, GPITCH, -90, PLANT, 1, CORE, 1, DOOR, 1),
                // rips it out
                key(127, HIP, -7, LEAN, -16, TWIST, 12, HEADX, -12, LHX, -32, LHY, 20, LHZ, 27, GY, -4, CORE, 1, DOOR, 1),
                key(140, HIP, -7, LEAN, -8, TWIST, -12, HEADX, -6, LHX, -18, LHY, 56, LHZ, 32, GY, -4, CORE, 1, RFZ, -5, LFZ, 5, DOOR, 1),
                key(155, HIP, -12, LEAN, 14, HEADX, 14, LHX, -30, LHY, 32, LHZ, 34, GY, -10, CORE, 1, RFZ, -5, LFZ, 5, RFX, -4, LFX, 4, DOOR, 1),
                key(163, HIP, -4, LEAN, -22, ROLL, 8, HEADX, -24, LHX, 22, LHY, 40, LHZ, 0, GY, 10, GX, -10, GPITCH, 26, CORE, 1, LFZ, -8, RFZ, 3, DOOR, 1),
                key(185, HIP, -12, LEAN, 16, HEADX, 14, LHX, -4, LHY, 10, LHZ, 12, GY, -12, CORE, 1, DOOR, 1),
                // powered up: straightens, roars, steps into it
                key(210, HIP, -2, LEAN, -16, HEADX, -22, LHX, 20, LHY, 36, LHZ, 4, GY, 10, GX, -10, GPITCH, 24, LFZ, 10, RFZ, -7),
                key(235, HIP, -5, LEAN, -10, HEADX, -14, LHX, 18, LHY, 30, LHZ, 8, GY, 6, GX, -8, GPITCH, 16, LFZ, 10, RFZ, -7),
                key(257)};
        // winds the warhead back and lobs it overarm
        KEYS[AlphaSpec.NUKE] = new float[][]{key(0),
                key(10, HIP, -5, LEAN, 4, TWIST, -22, LHX, 16, LHY, 34, LHZ, -10, GX, -4, GY, -14, GZ, -4, GPITCH, -14, LFZ, -6, RFZ, 6),
                key(23, HIP, -8, LEAN, -16, TWIST, -40, HEADY, 30, LHX, 14, LHY, 62, LHZ, -22, GY, -18, GPITCH, -18, LFZ, -10, RFZ, 9),
                key(30, HIP, -3, LEAN, 8, TWIST, 6, LHX, -4, LHY, 68, LHZ, 22, GY, -18, GPITCH, -10, LFZ, 8, RFZ, -6),
                key(38, HIP, -10, LEAN, 24, TWIST, 30, HEADY, -20, LHX, -40, LHY, 14, LHZ, 34, GY, -16, GPITCH, -14, LFZ, 12, RFZ, -8),
                key(70, HIP, -7, LEAN, 14, TWIST, 12, LHX, -16, LHY, 8, LHZ, 18, GY, -10, GPITCH, -8, LFZ, 10, RFZ, -6),
                key(118)};
    }

    /** Stagger, flail, lurch, and fall apart. Ticks since death. */
    private static final float[][] DYING = {key(0),
            key(8, HIP, -3, LEAN, -20, TWIST, 18, ROLL, -10, HEADX, -20, LHX, 20, LHY, 50, LHZ, -6, GY, 4, GZ, -10, LFZ, -10),
            key(20, HIP, -9, LEAN, 16, TWIST, -22, ROLL, 10, HEADX, 16, LHX, 16, LHY, 14, LHZ, 26, GY, -18, GZ, 10, RFZ, 8),
            key(34, HIP, -5, LEAN, -14, TWIST, 14, ROLL, -13, HEADX, -18, LHX, 10, LHY, 56, LHZ, 10, GY, -10, GPITCH, 24, LFZ, -6, RFZ, -8),
            key(47, HIP, -15, LEAN, 28, TWIST, -6, ROLL, 6, HEADX, 22, LHX, -6, LHY, 2, LHZ, 22, GX, -6, GY, -34, GZ, 10, GPITCH, -36),
            key(64, HIP, -21, LEAN, 46, ROLL, 12, HEADX, 30, LHY, -4, LHZ, 28, GX, -14, GY, -58, GZ, 16, GPITCH, -74, PLANT, 1),
            key(150, HIP, -21, LEAN, 46, ROLL, 12, HEADX, 30, LHY, -4, LHZ, 28, GX, -14, GY, -58, GZ, 16, GPITCH, -74, PLANT, 1)};

    public static final float COLLAPSE = 53F;

    /** Speed through a key: carried on when the motion continues, zero at a turn or a hold. */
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
        for (int c = 1; c <= CHANNELS; c++) {
            p.c[c - 1] += (2 * u3 - 3 * u2 + 1) * keys[i][c] + (u3 - 2 * u2 + u) * span * slope(keys, i, c)
                    + (-2 * u3 + 3 * u2) * keys[i + 1][c] + (u3 - u2) * span * slope(keys, i + 1, c);
        }
    }

    /** Poses an ability, so many ticks after it began. */
    public static void act(Pose p, int action, float t) {
        if (action == AlphaSpec.NONE || t < 0 || t > AlphaSpec.duration(action)) return;
        play(p, KEYS[action], t);
        if (action == AlphaSpec.ROCKETS) {
            for (int i = 0; i < AlphaSpec.ROCKET_COUNT; i++) {
                float since = t - (AlphaSpec.ROCKET_FIRST + i * AlphaSpec.ROCKET_GAP);
                if (since < 0 || since >= 4) continue;
                float kick = (float) Math.sin(Math.PI * since / 4F);
                p.c[LEAN] -= 3.5F * kick;
                p.c[GZ] -= 6F * kick;
                p.c[GPITCH] += 4F * kick;
            }
        } else if (action == AlphaSpec.FLAME) {
            float fast = WarRig.ramp(t, 8, 22) * (1F - WarRig.ramp(t, 48, 62));
            p.spin = WarRig.ramp(t, 8, 62) * 360F * 7F;
            p.c[LHY] += (float) Math.sin(t * 2.4F) * 0.8F * fast;
        } else if (action == AlphaSpec.CRUSH) {
            float shake = WarRig.ramp(t, 140, 156) * (1F - WarRig.ramp(t, 158, 161)) + 0.6F * (1F - WarRig.ramp(t, 6, 26))
                    + 0.7F * WarRig.ramp(t, 111, 115) * (1F - WarRig.ramp(t, 119, 122));
            p.c[ROLL] += (float) Math.sin(t * 2.9F) * 2.2F * shake;
            p.c[LHX] += (float) Math.sin(t * 3.7F) * 1.3F * shake;
        }
    }

    public static void die(Pose p, float since) {
        play(p, DYING, Math.min(since, 150F));
    }

    /**
     * The spawn animation, the only one it plays on arriving. Each key is a frame of the reference clip
     * (51.06 s onwards, one tick is 1/20 s): the joints were solved against the points seen in that frame.
     * t runs from -LEAD, so that it is already in the first frame's pose when the sound begins.
     */
    public static void entrance(Pose p, float t) {
        if (t >= -AlphaSpec.ENTRANCE_LEAD && t < AlphaSpec.ENTRANCE) play(p, ENTRANCE_KEYS, t);
    }

    private static final float[][] ENTRANCE_KEYS = {key(-AlphaSpec.ENTRANCE_LEAD),
            key(0, HIP, -2, LEAN, -34, TWIST, 23, ROLL, 7, HEADX, 2, LHX, -3, LHY, 32, LHZ, -10, GX, -13, GY, -28, GZ, -17, GPITCH, 37, GYAW, 1, GROLL, -11, RFX, -2, RFZ, 1, LFX, -3, LFZ, -2),
            key(6, LEAN, -28, TWIST, 24, ROLL, 6, HEADX, 5, HEADY, 4, LHY, 31, LHZ, -9, GX, -4, GY, -26, GZ, -8, GPITCH, 18, GYAW, 13, GROLL, -19, RFZ, 2, LFX, -2, LFZ, -4),
            key(9, HIP, -5, LEAN, -15, TWIST, 22, ROLL, 5, HEADX, 9, HEADY, 7, LHX, 12, LHY, 11, LHZ, -6, GX, 4, GY, -26, GZ, 8, GPITCH, -10, GYAW, 28, GROLL, -22, LFX, -1, LFZ, -3),
            key(13, HIP, -14, LEAN, -5, TWIST, 12, HEADX, 14, HEADY, 9, LHX, -2, LHY, 21, LHZ, -7, GX, 16, GY, -11, GZ, 10, GPITCH, -14, GYAW, 43, GROLL, -30, LFZ, -3),
            key(22, HIP, -10, LEAN, -7, TWIST, 15, ROLL, 4, HEADX, 15, HEADY, 1, LHX, 5, LHY, 11, LHZ, -6, GX, 18, GY, -12, GZ, 6, GPITCH, -7, GYAW, 42, GROLL, -27, RFX, -2, LFZ, -3),
            key(28, HIP, -14, LEAN, 2, TWIST, 12, ROLL, 8, HEADX, 27, HEADY, -3, LHX, 6, LHY, 19, LHZ, -5, GX, 14, GY, -12, GZ, 15, GPITCH, -12, GYAW, 38, GROLL, -24, RFZ, 1, LFZ, -3),
            key(34, HIP, -9, LEAN, 3, TWIST, 15, ROLL, 11, HEADX, 32, HEADY, -3, LHX, 8, LHY, 24, LHZ, -2, GX, 7, GY, -20, GZ, 17, GPITCH, -25, GYAW, 27, GROLL, -16, RFZ, 2, LFX, 1),
            key(40, HIP, -3, LEAN, 2, ROLL, -2, HEADX, 33, LHX, 5, LHY, 12, GX, 6, GY, -18, GZ, 2, GPITCH, -24, GYAW, 16, GROLL, -16, RFX, 1, RFZ, 2, LFX, 1, LFZ, 2),
            key(44, LEAN, 2, TWIST, 5, ROLL, -11, HEADX, 24, HEADY, 2, LHX, 9, LHY, -4, LHZ, 2, GX, 7, GY, -10, GZ, -3, GPITCH, -10, GYAW, 9, GROLL, -15, RFZ, 3, LFX, 2, LFZ, 4),
            key(48, HIP, 6, LEAN, -3, TWIST, 10, ROLL, -11, HEADX, 12, HEADY, 3, LHX, 11, LHY, -2, LHZ, 6, GX, 2, GY, -4, GZ, -1, GPITCH, -1, GYAW, -5, GROLL, -9, RFX, -1, RFZ, 2, LFX, 3, LFZ, 6),
            key(53, HIP, 15, LEAN, -7, TWIST, 17, ROLL, -10, HEADY, 1, LHY, -5, LHZ, 9, GZ, 4, GPITCH, 14, GYAW, -12, GROLL, -5, RFX, -3, RFZ, 4, LFX, 2, LFZ, 4),
            key(59, HIP, 9, LEAN, -3, TWIST, 21, ROLL, -13, HEADX, -5, HEADY, 4, LHX, 3, LHY, -2, LHZ, 12, GX, -2, GY, -4, GZ, 13, GPITCH, 15, GYAW, -18, GROLL, -4, RFX, -3, RFY, -1, RFZ, 23, LFX, 1, LFZ, 2),
            key(64, HIP, 6, TWIST, 20, ROLL, -10, HEADX, -5, HEADY, 13, LHX, 7, LHZ, 11, GX, -5, GY, -14, GZ, 26, GYAW, -19, GROLL, -4, RFX, -3, RFY, -1, RFZ, 26, LFZ, 2),
            // the clip cuts away here: back to the ready stance, bringing the front foot home
            key(71, HIP, 2, TWIST, 8, ROLL, -4, HEADY, 8, LHX, 3, LHZ, 3, GY, -4, GZ, 14, GYAW, -7, RFY, 6, RFZ, 12),
            key(AlphaSpec.ENTRANCE)};
}
