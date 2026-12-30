package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every part of the Drop Trooper sits at one moment: the deep crouch it never leaves, the waddling walk,
 * firing from the hip, and collapsing when he dies. Units are model pixels, +z forward, its right is -x.
 * No Minecraft types, so the poses can be tested and drawn on their own.
 */
public final class TrooperAnim {
    public static final float DIE_FALL = 15F;
    public static final int DIE_TICKS = 50;

    /** One part: a row-major rotation and the position of its joint. */
    public record Bone(String part, float[] r, float[] p) {}

    public record Frame(List<Bone> bones, float[] gunR, float[] gunP) {}

    public static final class In {
        public float rise = 1F, aim, stride, phase, time, shot = 100F, headYaw, headPitch, death;
    }

    private TrooperAnim() {}

    // ---------------- small rigid transforms ----------------

    private static final class Rig {
        final float[] r, p;

        Rig() {
            r = new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            p = new float[3];
        }

        Rig(Rig other) {
            r = other.r.clone();
            p = other.p.clone();
        }

        Rig move(float x, float y, float z) {
            float[] v = apply(r, x, y, z);
            for (int i = 0; i < 3; i++) p[i] += v[i];
            return this;
        }

        Rig rx(float degrees) { return turn(rot(0, degrees)); }
        Rig ry(float degrees) { return turn(rot(1, degrees)); }
        Rig rz(float degrees) { return turn(rot(2, degrees)); }

        private Rig turn(float[] by) {
            float[] out = mul(r, by);
            System.arraycopy(out, 0, r, 0, 9);
            return this;
        }

        float[] at(float x, float y, float z) {
            float[] v = apply(r, x, y, z);
            for (int i = 0; i < 3; i++) v[i] += p[i];
            return v;
        }

        Bone bone(String part) {
            return new Bone(part, r.clone(), p.clone());
        }
    }

    private static float[] rot(int axis, float degrees) {
        double a = Math.toRadians(degrees);
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        if (axis == 0) return new float[]{1, 0, 0, 0, c, -s, 0, s, c};
        if (axis == 1) return new float[]{c, 0, s, 0, 1, 0, -s, 0, c};
        return new float[]{c, -s, 0, s, c, 0, 0, 0, 1};
    }

    private static float[] mul(float[] a, float[] b) {
        float[] out = new float[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) out[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        }
        return out;
    }

    private static float[] apply(float[] r, float x, float y, float z) {
        return new float[]{r[0] * x + r[1] * y + r[2] * z, r[3] * x + r[4] * y + r[5] * z, r[6] * x + r[7] * y + r[8] * z};
    }

    private static float cos(float degrees) { return (float) Math.cos(Math.toRadians(degrees)); }

    private static float sin(float radians) { return (float) Math.sin(radians); }

    private static float mix(float t, float a, float b) { return a + (b - a) * t; }

    // ---------------- the arms ----------------

    private static Bone limb(String part, float[] from, float[] to) {
        float yx = from[0] - to[0], yy = from[1] - to[1], yz = from[2] - to[2];
        float l = (float) Math.sqrt(yx * yx + yy * yy + yz * yz);
        yx /= l; yy /= l; yz /= l;
        float xx = 1 - yx * yx, xy = -yx * yy, xz = -yx * yz;
        float n = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= n; xy /= n; xz /= n;
        float zx = xy * yz - xz * yy, zy = xz * yx - xx * yz, zz = xx * yy - xy * yx;
        return new Bone(part, new float[]{xx, yx, zx, xy, yy, zy, xz, yz, zz}, from.clone());
    }

    /** Two bone reach from a shoulder to a hand position, elbows out and down. */
    private static void arm(List<Bone> bones, float[] shoulder, float[] hand, int side) {
        float upper = TrooperMesh.UPPER, lower = TrooperMesh.LOWER;
        float dx = hand[0] - shoulder[0], dy = hand[1] - shoulder[1], dz = hand[2] - shoulder[2];
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = dx / length, ny = dy / length, nz = dz / length;
        length = Math.max(Math.abs(upper - lower) + 0.3F, Math.min(upper + lower - 0.02F, length));
        float c = Math.max(-1F, Math.min(1F, (upper * upper + length * length - lower * lower) / (2F * upper * length)));
        float s = (float) Math.sqrt(1F - c * c);
        float px = side * 0.8F, py = -0.6F, pz = -0.5F, dot = px * nx + py * ny + pz * nz;
        px -= nx * dot;
        py -= ny * dot;
        pz -= nz * dot;
        float m = (float) Math.sqrt(px * px + py * py + pz * pz);
        float[] elbow = {shoulder[0] + nx * upper * c + px / m * upper * s, shoulder[1] + ny * upper * c + py / m * upper * s,
                shoulder[2] + nz * upper * c + pz / m * upper * s};
        String suffix = side > 0 ? "_l" : "_r";
        bones.add(limb("uparm" + suffix, shoulder, elbow));
        bones.add(limb("forearm" + suffix, elbow,
                new float[]{shoulder[0] + nx * length, shoulder[1] + ny * length, shoulder[2] + nz * length}));
    }

    // ---------------- the pose ----------------

    public static Frame pose(In in) {
        List<Bone> bones = new ArrayList<>();
        float stride = in.stride, tucked = 1F - in.rise;
        float kick = in.shot > 40F ? 0F : in.shot < 1F ? in.shot : (float) Math.exp(-(in.shot - 1F) / 3F);
        float breath = sin(in.time * 0.08F);

        // Legs first; the hips then ride just high enough for the lower foot to stay on the ground.
        float[] thigh = new float[2], knee = new float[2], lift = new float[2];
        float lowest = 0F;
        for (int i = 0; i < 2; i++) {
            float cycle = in.phase + i * (float) Math.PI;
            float swing = sin(cycle), raise = Math.max(0F, (float) Math.cos(cycle));
            float stagger = (i == 1 ? 11F : -11F) * (1F - stride);
            thigh[i] = 70F + stagger + tucked * 10F + swing * 31F * stride + raise * 8F * stride;
            knee[i] = 118F + stagger * 0.4F + tucked * 14F + swing * 6F * stride + raise * 30F * stride;
            lift[i] = raise * 16F * stride;
            if (in.death > 0F) {
                float buckle = ease(in.death / 5F), stretch = ease((in.death - 6F) / 9F);
                thigh[i] = mix(stretch, thigh[i] + buckle * 12F, i == 0 ? 8F : 36F);
                knee[i] = mix(stretch, knee[i] + buckle * 20F, i == 0 ? 12F : 62F);
            }
            lowest = Math.max(lowest, TrooperMesh.THIGH * cos(thigh[i]) + TrooperMesh.SHIN * cos(thigh[i] - knee[i]));
        }
        float hip = lowest + TrooperMesh.ANKLE + Math.abs(sin(in.phase)) * 0.9F * stride + breath * 0.12F;
        float lean = mix(stride, 15F, 19F) + breath * 0.8F + tucked * 22F - kick * 9F;
        float twist = mix(in.aim, -8F, -16F) + sin(in.phase) * 6F * stride;
        float roll = (float) Math.cos(in.phase) * 4.5F * stride;
        float slump = ease(in.death / 5F), limp = ease((in.death - 2F) / 9F);
        if (in.death > 0F) {
            lean = mix(ease((in.death - 5F) / 8F), lean + slump * 14F, 2F);
            twist *= 1F - limp;
        }

        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            Rig leg = new Rig().move(side * 3.3F, hip, -0.6F).rz(side * 6F).ry(side * 9F).rx(-thigh[i]);
            bones.add(leg.bone("thigh"));
            leg.move(0, -TrooperMesh.THIGH, 0).rx(knee[i]);
            bones.add(leg.bone("shin"));
            leg.move(0, -TrooperMesh.SHIN, 0).rx(thigh[i] - knee[i] + lift[i]);
            bones.add(leg.bone("boot"));
        }

        Rig body = new Rig().move(sin(in.phase) * -0.5F * stride, hip, 0).ry(twist).rz(roll).rx(lean);
        bones.add(body.bone("torso"));
        float scan = (1F - in.aim) * sin(in.time * 0.023F) * 14F;
        Rig head = new Rig(body).move(0, TrooperMesh.NECK + breath * 0.15F, 2.2F)
                .ry(in.headYaw - twist + scan).rx(in.headPitch - lean * 0.9F + slump * 24F * (1F - limp) - limp * 8F)
                .rz(-roll * 0.6F + limp * 17F);
        bones.add(head.bone("head"));

        // The blaster: held low at its right hip in both hands, kicking back when it fires.
        float bounce = sin(in.phase * 2F) * 0.45F * stride + breath * 0.2F;
        float drop = ease((in.death - 3F) / 9F); // dying, it rolls over onto its flat side
        Rig gun = new Rig().move(mix(in.aim, -7.4F, -6.4F), hip + mix(in.aim, -0.4F, 1.6F) + bounce,
                        mix(in.aim, 8.4F, 9.2F) - kick * 2.6F)
                .ry(mix(drop, mix(in.aim, mix(stride, 30F, 16F), 3F), 25F)) // across the body until it takes aim
                .rx(mix(drop, mix(in.aim, 7F, in.headPitch) - kick * 11F, 0F))
                .rz(mix(drop, mix(in.aim, -10F, -4F), -90F));
        float[] right = gun.at(-0.5F, -7F, 0F), left = gun.at(1F, 10F, 1F); // pistol grip and carry handle
        if (in.death > 0F) { // the hands come away from the blaster and fall open at its sides
            float[] openRight = body.at(-12F, 1F, -2.5F), openLeft = body.at(11.5F, 4F, -2.5F);
            for (int k = 0; k < 3; k++) {
                right[k] = mix(limp, right[k], openRight[k]);
                left[k] = mix(limp, left[k], openLeft[k]);
            }
        }
        arm(bones, body.at(-TrooperMesh.SHOULDER_X, TrooperMesh.SHOULDER_Y + breath * 0.2F, 0.4F), right, -1);
        arm(bones, body.at(TrooperMesh.SHOULDER_X, TrooperMesh.SHOULDER_Y + breath * 0.2F, 0.4F), left, 1);
        bones.add(gun.bone("gun"));

        if (in.death > 0F) collapse(bones, in.death);
        return new Frame(bones, gun.r, gun.p);
    }

    // ---------------- death ----------------

    private static float ease(float t) {
        t = Math.max(0F, Math.min(1F, t));
        return t * t * (3F - 2F * t);
    }

    /** Falling: it accelerates, hits, and rebounds once by a little. */
    private static float topple(float death) {
        float t = Math.max(0F, Math.min(1F, (death - 4F) / (DIE_FALL - 4F)));
        float bounce = Math.max(0F, Math.min(1F, (death - DIE_FALL) / 5F));
        return t * t - sin(bounce * (float) Math.PI) * 0.05F;
    }

    /**
     * Tips the whole body over backwards about its heels, keeping it on the ground, while the blaster slips out
     * of its hands and lands on its side beside it.
     */
    private static void collapse(List<Bone> bones, float death) {
        float[] tip = rot(0, -90F * topple(death));
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < bones.size(); i++) {
            Bone bone = bones.get(i);
            if (bone.part.equals("gun")) continue;
            float[] p = apply(tip, bone.p[0], bone.p[1], bone.p[2] + 4F);
            p[2] -= 4F;
            float[] r = mul(tip, bone.r);
            bones.set(i, new Bone(bone.part, r, p));
            lowest = Math.min(lowest, p[1] + lowest(bone.part, r));
        }
        float drop = ease((death - 3F) / 9F);
        for (int i = 0; i < bones.size(); i++) {
            Bone bone = bones.get(i);
            if (bone.part.equals("gun")) {
                float ground = -lowest("gun", bone.r);
                float[] p = {bone.p[0] - 7F * drop, Math.max(mix(drop * drop, bone.p[1], ground), ground),
                        bone.p[2] - 6F * drop};
                bones.set(i, new Bone(bone.part, bone.r, p));
            } else {
                bones.set(i, new Bone(bone.part, bone.r, new float[]{bone.p[0], bone.p[1] - lowest, bone.p[2]}));
            }
        }
    }

    /** The lowest point of a part when turned this way, relative to its joint. */
    public static float lowest(String part, float[] r) {
        float low = 0F;
        for (TrooperMesh.Quad q : TrooperMesh.part(part)) {
            for (int i = 0; i < 4; i++) {
                low = Math.min(low, r[3] * q.p()[i * 3] + r[4] * q.p()[i * 3 + 1] + r[5] * q.p()[i * 3 + 2]);
            }
        }
        return low;
    }
}
