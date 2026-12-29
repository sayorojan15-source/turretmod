package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/**
 * What Alpha Predator's effects are made of: hand drawn sprites from textures/entity/alpha_fx.png, placed for
 * one frame. Positions are in blocks in the model's own space, before it is turned with the body. No Minecraft
 * types, so the effects can be previewed outside the game.
 */
public final class AlphaFx {
    /** Cells of the sheet, eight to a row. BOOM, SMOKE, FIRE and RIFT are the first of a run of frames. */
    public static final int BOOM = 0, SMOKE = 8, FIRE = 12, FLASH = 16, SPARK = 17, FLARE = 18, SCORCH = 19,
            DEBRIS = 20, RIFT = 21, BEAM = 24,
            STREAK = 25, MOTE = 26;

    /** flat lies on the ground; bright ignores the light where it stands. */
    public record Sprite(int cell, float x, float y, float z, float w, float h, float roll, float alpha,
                         boolean flat, boolean bright) {}

    public record Beam(float[] from, float[] to, float width, int cell) {
        public Beam(float[] from, float[] to, float width) {
            this(from, to, width, BEAM);
        }
    }

    public record Frame(List<Sprite> sprites, List<Beam> beams) {}

    private static final float TAU = (float) (Math.PI * 2);

    private AlphaFx() {}

    private static float hash(int n) {
        double v = Math.sin(n * 127.1 + 311.7) * 43758.5453;
        return (float) (v - Math.floor(v));
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    private static float sin(float v) { return (float) Math.sin(v); }

    private static float cos(float v) { return (float) Math.cos(v); }

    private static void add(Frame f, int cell, float[] at, float size, float roll, float alpha, boolean bright) {
        if (size > 0.03F && alpha > 0.02F) {
            f.sprites.add(new Sprite(cell, at[0], at[1], at[2], size, size, roll, Math.min(1F, alpha), false, bright));
        }
    }

    private static void ground(Frame f, int cell, float x, float z, float size, float roll, float alpha, boolean bright) {
        if (alpha > 0.02F) f.sprites.add(new Sprite(cell, x, 0.04F, z, size, size, roll, Math.min(1F, alpha), true, bright));
    }

    private static float[] at(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    private static float[] blocks(float[] pixels) {
        return at(pixels[0] / 16F, pixels[1] / 16F, pixels[2] / 16F);
    }

    /** A fireball: several animated bursts, each a little later than the last, ending as smoke. */
    private static void explosion(Frame f, float[] c, float since, float size, int count, int seed) {
        for (int i = 0; i < count; i++) {
            float delay = i == 0 ? 0 : hash(seed + i) * 6F, age = since - delay;
            if (age < 0 || age >= 20) continue;
            float out = i == 0 ? 0 : size * (0.35F + 0.5F * hash(seed + i * 7));
            float a = i * 2.4F + seed;
            float[] p = at(c[0] + cos(a) * out, c[1] + hash(seed + i * 3) * size * 0.6F + age * 0.06F, c[2] + sin(a) * out);
            add(f, BOOM + Math.min(7, (int) (age / 2.5F)), p, size * (i == 0 ? 1.5F : 0.9F) * (0.7F + 0.3F * Math.min(1F, age / 6F)),
                    hash(seed + i * 11) * 360F, age > 15 ? (20 - age) / 5F : 1F, age < 9);
        }
    }

    /** Dust thrown outwards along the ground, settling as it goes. */
    private static void dustRing(Frame f, float x, float z, float since, float life, float radius, int count, int seed) {
        if (since < 0 || since >= life) return;
        float k = since / life, out = 0.8F + radius * (float) Math.sqrt(k);
        for (int i = 0; i < count; i++) {
            float a = (i + hash(seed + i) * 0.7F) * TAU / count, r = out * (0.85F + 0.25F * hash(seed + i * 5));
            float size = (0.8F + 1.3F * k) * (0.7F + 0.6F * hash(seed + i * 9));
            add(f, SMOKE + Math.min(3, (int) (k * 4)), at(x + cos(a) * r, size * 0.34F + k * 0.5F * hash(i + seed * 3), z + sin(a) * r),
                    size, (int) (hash(seed + i * 13) * 4) * 90F, 0.9F * (1F - k * k), false);
        }
    }

    /** Lumps of ground flung up and falling back. */
    private static void debris(Frame f, float[] c, float since, float speed, int count, int seed) {
        if (since < 0 || since >= 26) return;
        for (int i = 0; i < count; i++) {
            float a = hash(seed + i) * TAU, out = speed * (0.4F + hash(seed + i * 3)), up = 0.35F + 0.45F * hash(seed + i * 7);
            float y = c[1] + up * since - 0.033F * since * since;
            if (y < 0) continue;
            add(f, DEBRIS, at(c[0] + cos(a) * out * since, y, c[2] + sin(a) * out * since), 0.25F + 0.4F * hash(seed + i * 11),
                    since * (i % 2 == 0 ? 28F : -22F) + i * 40F, 1F, false);
        }
    }

    private static void sparks(Frame f, float[] c, float spread, float size, int count, float time, int seed) {
        for (int i = 0; i < count; i++) {
            int step = (int) (time * 0.5F + i * 0.37F) * 31 + i + seed;
            add(f, SPARK, at(c[0] + (hash(step) - 0.5F) * spread, c[1] + (hash(step + 1) - 0.5F) * spread,
                    c[2] + (hash(step + 2) - 0.5F) * spread), size * (0.5F + hash(step + 3)), hash(step + 4) * 360F, 1F, true);
        }
    }

    /**
     * aim is where it is looking, in blocks in its own space. since is ticks since it came through the warp,
     * dying ticks since death or -1.
     */
    public static Frame frame(int action, float t, float time, AlphaRig.Pose p, float[] aim, float since, float dying) {
        Frame f = new Frame(new ArrayList<>(), new ArrayList<>());
        if (since >= 0 && since < 34) {
            dustRing(f, 0, 0, since, 34, 10, 36, 5);
            debris(f, at(0, 0.2F, 0), since, 0.2F, 18, 9);
            ground(f, SCORCH, 0, 0, 8F, 20F, 1F - since / 34F, false);
            explosion(f, at(0, 2.5F, 0), since, 3F, 5, 91);
        }
        if (dying >= 0) {
            explosion(f, at(0.8F, 4F, 1.2F), dying - 20, 1.3F, 3, 17);
            explosion(f, at(-1.2F, 3F, 0.6F), dying - 38, 1.3F, 3, 29);
            explosion(f, at(0, 2.5F, 0), dying - AlphaRig.COLLAPSE, 3F, 7, 43);
            dustRing(f, 0, 0, dying - AlphaRig.COLLAPSE - 8, 40, 7, 26, 61);
            return f;
        }
        float[] eye = blocks(AlphaRig.eye(p));
        // the single eye always burns, and flares before and while it fires
        float flare = action == AlphaSpec.BEAM || action == AlphaSpec.SWEEP ? WarRig.ramp(t, 0, 8) : 0F;
        float[] front = at(eye[0], eye[1], eye[2] + 0.12F);
        add(f, FLARE, front, 0.62F + 1.4F * flare + 0.05F * sin(time * 0.4F), 0F, 0.75F + 0.25F * flare, true);

        switch (action) {
            case AlphaSpec.ROCKETS -> {
                for (int i = 0; i < AlphaSpec.ROCKET_COUNT; i++) {
                    float age = t - (AlphaSpec.ROCKET_FIRST + i * AlphaSpec.ROCKET_GAP);
                    if (age < 0) continue;
                    float[] mouth = blocks(AlphaRig.tube(p, i));
                    if (age < 3) add(f, FLASH, at(mouth[0], mouth[1], mouth[2] + 0.35F), 2F - age * 0.4F, i * 67F, 1F, true);
                    if (age < 18) { // back blast out of the rear
                        add(f, SMOKE + (int) (age / 4.5F), at(mouth[0] + (hash(i) - 0.5F) * age * 0.12F, mouth[1] + age * 0.05F,
                                mouth[2] - 5F - age * 0.16F), 0.9F + age * 0.11F, i * 90F, 0.85F * (1F - age / 18F), false);
                    }
                }
            }
            case AlphaSpec.BEAM -> {
                if (t < AlphaSpec.BEAM_FROM) sparks(f, front, 1.6F * (1F - t / AlphaSpec.BEAM_FROM), 0.35F, 8, time, 3);
                if (t >= AlphaSpec.BEAM_FROM && t < AlphaSpec.BEAM_FROM + AlphaSpec.BEAM_PULSES * AlphaSpec.BEAM_EVERY) {
                    f.beams.add(new Beam(front, aim, 0.55F * (1F + 0.12F * sin(time * 3F))));
                    add(f, FLASH, aim, 1.7F + 0.3F * sin(time * 5F), time * 37F, 1F, true);
                    add(f, BOOM + 1 + ((int) time & 1), aim, 1.4F, time * 53F, 0.9F, true);
                    sparks(f, aim, 2.2F, 0.4F, 9, time, 11);
                }
            }
            case AlphaSpec.SWEEP -> {
                for (float past = AlphaSpec.SWEEP_FROM; past <= Math.min(t, AlphaSpec.SWEEP_TO); past += 1F) {
                    float[] spot = swept(past);
                    float age = t - past;
                    ground(f, SCORCH, spot[0], spot[2], 1.9F, past * 47F, 1F - age / 26F, false);
                    if (age < 20) {
                        add(f, FIRE + (((int) (time * 0.5F) + (int) past) & 3), at(spot[0], 0.5F + age * 0.02F, spot[2]),
                                1.3F * (1F - age / 26F), 0F, 1F - age / 20F, true);
                    }
                }
                if (t >= AlphaSpec.SWEEP_FROM && t <= AlphaSpec.SWEEP_TO) {
                    float[] to = swept(t);
                    f.beams.add(new Beam(front, to, 0.42F));
                    add(f, FLASH, at(to[0], 0.35F, to[2]), 1.5F, time * 37F, 1F, true);
                    sparks(f, at(to[0], 0.5F, to[2]), 1.8F, 0.35F, 7, time, 19);
                }
            }
            case AlphaSpec.SLAM -> {
                float[] drum = blocks(AlphaRig.drum(p));
                if (t >= AlphaSpec.SLAM_PLANT - 1 && t < AlphaSpec.SLAM_BOOM) {
                    // armed: the detonator beeps faster and faster before it goes
                    float k = (t - AlphaSpec.SLAM_PLANT) / (float) (AlphaSpec.SLAM_BOOM - AlphaSpec.SLAM_PLANT);
                    if (sin(t * (1.1F + 1.8F * k)) > 0) add(f, FLARE, at(drum[0], 0.55F, drum[2] + 0.95F), 1.2F + k, 0F, 1F, true);
                    sparks(f, at(drum[0], 0.3F, drum[2]), 2F, 0.25F + 0.2F * k, 5, time, 23);
                    dustRing(f, drum[0], drum[2], t - AlphaSpec.SLAM_PLANT, 14, 2.5F, 12, 71);
                }
                float age = t - AlphaSpec.SLAM_BOOM;
                if (age >= 0) {
                    AlphaRig.Pose planted = new AlphaRig.Pose();
                    AlphaRig.act(planted, AlphaSpec.SLAM, AlphaSpec.SLAM_PLANT + 4);
                    float[] c = blocks(AlphaRig.drum(planted));
                    ground(f, SCORCH, c[0], c[2], 11F, 30F, (58F - age) / 20F, false);
                    if (age < 3) add(f, FLASH, at(c[0], 1.5F, c[2]), 9F - age * 2F, age * 30F, 1F, true);
                    explosion(f, at(c[0], 1.4F, c[2]), age, 3.6F, 11, 101);
                    dustRing(f, c[0], c[2], age, 30, AlphaSpec.SLAM_RADIUS, 40, 131);
                    debris(f, at(c[0], 0.3F, c[2]), age, 0.28F, 30, 151);
                }
            }
            case AlphaSpec.CHEST -> {
                for (int strikeAt : new int[]{20, 34}) {
                    float age = t - strikeAt;
                    if (age >= 0 && age < 5) {
                        add(f, FLASH, at(0, 4.2F, 1.6F), 2.4F - age * 0.35F, age * 20F, 1F - age / 6F, true);
                        sparks(f, at(0, 4.2F, 1.7F), 1.4F + age * 0.4F, 0.35F, 9, time, strikeAt);
                    }
                }
                float age = t - AlphaSpec.CHEST_BOOM;
                if (age >= 0) {
                    if (age < 4) add(f, FLASH, at(0, 4F, 1.9F), 8F - age * 1.4F, age * 25F, 1F, true);
                    dustRing(f, 0, 0, age, 24, AlphaSpec.CHEST_RADIUS, 48, 181);
                    dustRing(f, 0, 0, age - 3, 22, AlphaSpec.CHEST_RADIUS * 0.6F, 28, 191);
                    debris(f, at(0, 0.3F, 0), age, 0.42F, 26, 197);
                    ground(f, SCORCH, 0, 0, 7F, 0F, (34F - age) / 20F, false);
                }
            }
            case AlphaSpec.FLAME -> {
                if (t >= AlphaSpec.FLAME_FROM && t < AlphaSpec.FLAME_TO + 8) flame(f, p, t, time);
            }
            case AlphaSpec.THRUST -> {
                if (t >= 14 && t <= AlphaSpec.THRUST_LAND) {
                    float power = WarRig.ramp(t, 14, AlphaSpec.THRUST_LIFT);
                    int n = 0;
                    for (AlphaRig.Placed placed : AlphaRig.build(p, true)) {
                        if (!placed.part().equals("foot")) continue;
                        float[] jet = blocks(WarRig.apply(placed.m(), 0, -8F, -21F));
                        n++;
                        for (int i = 0; i < 9; i++) {
                            float at = frac(i / 9F + time * 0.21F);
                            add(f, at < 0.7F ? FIRE + ((i + (int) time) & 3) : SMOKE + 1,
                                    at(jet[0] + (hash(i * 7 + n) - 0.5F) * at * 0.5F, jet[1] - at * 2.2F * power,
                                            jet[2] - at * 0.8F), (0.9F - 0.3F * at + (at > 0.7F ? 0.7F : 0F)) * power,
                                    i * 90F, 1F - at * 0.6F, at < 0.7F);
                        }
                        add(f, FLARE, jet, 1.3F * power, 0F, 0.8F, true);
                    }
                }
                dustRing(f, 0, 0, t - AlphaSpec.THRUST_LIFT, 18, 4, 18, 211);
                float age = t - AlphaSpec.THRUST_LAND;
                dustRing(f, 0, 0, age, 22, 7, 30, 223);
                debris(f, at(0, 0.2F, 0), age, 0.22F, 16, 227);
                if (age >= 0) ground(f, SCORCH, 0, 0, 6F, 45F, 1F - age / 14F, false);
            }
            case AlphaSpec.CRUSH -> {
                float[] hand = blocks(AlphaRig.leftHand(p, 14F));
                float age = t - AlphaSpec.CRUSH_BOOM;
                if (t >= 112 && t < 140) { // the torn mountings spit sparks as the core comes away
                    float[] socket = blocks(AlphaRig.socket(p));
                    add(f, FLARE, socket, 1.3F * (1F - WarRig.ramp(t, 127, 140)), time * 9F, 1F, true);
                    sparks(f, socket, 1.6F, 0.35F, t >= 119 && t < 128 ? 16 : 6, time, 43);
                }
                if (t >= 118 && age < 0) {
                    float k = (t - 118F) / (AlphaSpec.CRUSH_BOOM - 118F);
                    add(f, FLARE, hand, 1F + 1.8F * k + 0.2F * sin(time * 4F), 0F, 1F, true);
                    sparks(f, hand, 1F + 3F * k, 0.3F + 0.3F * k, 4 + (int) (k * 12), time, 41);
                }
                if (age >= 0 && age < 30) {
                    if (age < 3) add(f, FLASH, hand, 7F - age * 1.6F, age * 33F, 1F, true);
                    explosion(f, hand, age, 2.4F, 8, 233);
                    dustRing(f, 0, 0, age, 28, AlphaSpec.CRUSH_RADIUS, 36, 239);
                    debris(f, hand, age, 0.3F, 20, 241);
                }
                if (age >= 24) sparks(f, at(0, 4F, 0), 3.5F, 0.3F, 5, time, 251);
            }
            default -> {}
        }
        return f;
    }

    /** Where the sweeping beam met the ground at a time. */
    private static float[] swept(float t) {
        float a = AlphaSpec.sweepAngle(t) * TAU / 360F;
        float reach = 22F - 8F * WarRig.ramp(t, AlphaSpec.SWEEP_FROM, AlphaSpec.SWEEP_TO);
        return at(sin(a) * reach, 0.1F, cos(a) * reach);
    }

    /** A stream of fire from the spinning hand: each tongue keeps the heading it left with, and burns into smoke. */
    private static void flame(Frame f, AlphaRig.Pose p, float t, float time) {
        float[] from = blocks(AlphaRig.leftHand(p, 22F));
        final int count = 70;
        final float life = 9F;
        for (int i = 0; i < count; i++) {
            float age = frac(i / (float) count + time / life) * life, born = t - age;
            if (born < AlphaSpec.FLAME_FROM || born >= AlphaSpec.FLAME_TO) continue;
            float k = age / life, yaw = AlphaSpec.flameAngle(born) * TAU / 360F;
            float far = AlphaSpec.FLAME_RANGE * k * (1.1F - 0.25F * k), wide = k * 1.5F;
            float[] at = at(from[0] + sin(yaw) * far + (hash(i * 7) - 0.5F) * wide,
                    Math.max(0.3F, from[1] - far * 0.2F + (hash(i * 13) - 0.5F) * wide + k * k * 1.2F),
                    from[2] + cos(yaw) * far + (hash(i * 17) - 0.5F) * wide);
            int cell = k < 0.72F ? FIRE + Math.min(3, (int) (k * 5.5F)) : SMOKE + 1 + (i & 1);
            add(f, cell, at, 0.55F + 2.1F * k, (i & 3) * 90F + age * 9F, k < 0.72F ? 1F : (1F - k) / 0.28F * 0.8F, k < 0.72F);
        }
        if (t < AlphaSpec.FLAME_TO) add(f, FLASH, from, 1.2F + 0.2F * sin(time * 7F), time * 61F, 1F, true);
    }

    /** How long the warhead's blast is drawn, in ticks. */
    public static final int NUKE_LIFE = 80;

    /**
     * The warhead going off, at the origin: a white flash, a fireball, two walls of dust racing out, and a
     * mushroom cloud that climbs, burns down to smoke and thins away. Its own pieces only; age in ticks.
     */
    public static Frame nuke(float age) {
        Frame f = new Frame(new ArrayList<>(), new ArrayList<>());
        if (age < 0 || age >= NUKE_LIFE) return f;
        float radius = AlphaSpec.NUKE_RADIUS, gone = WarRig.ramp(age, 52, NUKE_LIFE);
        ground(f, SCORCH, 0, 0, radius * 2.3F, 15F, 1F - gone, false);
        if (age < 6) add(f, FLASH, at(0, 2.5F, 0), 24F - age * 3F, age * 14F, 1F - age / 7F, true);
        explosion(f, at(0, 2F, 0), age, 5.5F, 14, 307);
        dustRing(f, 0, 0, age, 34, radius * 1.7F, 60, 311);
        dustRing(f, 0, 0, age - 5, 34, radius * 1.1F, 40, 331);
        debris(f, at(0, 0.5F, 0), age, 0.55F, 48, 347);
        for (int i = 0; i < 40; i++) { // embers thrown high
            float a = hash(i + 401) * TAU, out = (0.15F + 0.3F * hash(i + 443)) * age, up = 0.4F + 0.5F * hash(i + 487);
            float y = 1F + up * age - 0.018F * age * age;
            if (age < 36 && y > 0) add(f, SPARK, at(cos(a) * out, y, sin(a) * out), 0.7F, i * 50F + age * 20F, 1F - age / 36F, true);
        }
        // the mushroom: it climbs fast, then slows
        float climb = 1F - (float) Math.pow(1F - Math.min(1F, age / 55F), 2), top = 2F + 11F * climb;
        float grown = WarRig.ramp(age, 2, 16);
        for (int i = 0; i < 18; i++) { // the stem, always rising
            float k = frac(i / 18F + age * 0.025F);
            puff(f, at(sin(i * 2.4F) * 0.7F, 0.6F + k * (top - 1.5F), cos(i * 2.4F) * 0.7F), 2.6F * grown, age + k * 8F,
                    i * 90F, gone);
        }
        for (int ring = 0; ring < 2; ring++) { // the cap, rolling over on itself
            int n = ring == 0 ? 16 : 9;
            for (int i = 0; i < n; i++) {
                float a = i * TAU / n + ring * 0.4F + age * 0.004F, roll = age * 0.09F + i * 1.7F;
                float wide = (ring == 0 ? 1.5F + 3.8F * climb : 0.6F + 1.9F * climb) + cos(roll) * 0.45F;
                float y = top + ring * 1.7F + sin(roll) * 0.5F;
                puff(f, at(cos(a) * wide, y, sin(a) * wide), (3.4F - ring * 0.3F) * grown * (0.7F + 0.5F * climb),
                        age + ring * -5F, i * 90F + age, gone);
            }
        }
        return f;
    }

    /** One lump of the cloud: burning at first, then darkening, then pale smoke thinning out. */
    private static void puff(Frame f, float[] c, float size, float age, float roll, float gone) {
        if (age < 34) {
            add(f, BOOM + Math.max(1, Math.min(5, (int) (age / 7F) + 1)), c, size, roll, 1F, age < 24);
        } else {
            add(f, BOOM + 5, c, size, roll, 1F - WarRig.ramp(age, 34, 60), false);
            add(f, SMOKE + Math.min(3, (int) (gone * 4F)), c, size * (1F + 0.3F * gone), roll,
                    WarRig.ramp(age, 34, 48) * (1F - gone), false);
        }
    }

    /**
     * What hangs in the air while the screen bends (AlphaWarpScreen): light drawn out into streaks towards one
     * point, grit spiralling in, and near the end everything dragged together. No hole, no tear.
     */
    public static Frame warp(float age) {
        Frame f = new Frame(new ArrayList<>(), new ArrayList<>());
        float k = Math.min(1F, age / AlphaSpec.APPEAR);
        float collapse = Math.max(0F, (age - (AlphaSpec.APPEAR - 30)) / 30F);
        float[] heart = at(0, 3.6F, 0);
        int streaks = 6 + (int) (k * k * 54);
        for (int i = 0; i < streaks; i++) {
            float speed = 0.012F + 0.05F * k * k;
            float run = age * speed + hash(i * 3), in = frac(run);
            int life = (int) Math.floor(run); // a new direction each time round
            float a = hash(i * 17 + life) * TAU, up = hash(i * 23 + life * 5) * 1.7F - 0.5F;
            float flat = (float) Math.sqrt(Math.max(0F, 1F - up * up * 0.3F));
            float far = (13F - 12F * in) * (1F - 0.6F * collapse) + 0.3F, length = (0.3F + 4.5F * k * k) * in;
            float x = cos(a) * flat, y = up * 0.6F, z = sin(a) * flat;
            f.beams.add(new Beam(at(x * far, 3.6F + y * far, z * far),
                    at(x * (far + length), 3.6F + y * (far + length), z * (far + length)), 0.04F + 0.1F * in * k, STREAK));
        }
        for (int i = 0; i < 24; i++) { // grit spiralling in
            float in = frac(i / 24F + age * (0.008F + 0.02F * k)), r = 9F * (1F - in) + 0.3F, a = i * 2.4F + in * 4F + age * 0.03F;
            float[] p = at(cos(a) * r, 0.3F + in * 3.3F + sin(i * 1.7F) * (1F - in) * 2F, sin(a) * r);
            add(f, i % 3 == 0 ? DEBRIS : MOTE, p, (i % 3 == 0 ? 0.3F : 0.5F) * (0.4F + k), age * 9F + i * 40F,
                    Math.min(1F, in * 3F) * Math.min(1F, k * 4F), i % 3 != 0);
        }
        add(f, MOTE, heart, 1F + 9F * collapse * collapse, age * 4F, collapse, true);
        return f;
    }
}
