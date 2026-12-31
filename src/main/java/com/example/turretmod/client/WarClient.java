package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import com.example.turretmod.WarFlare;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** War Machine X's beacon light, sky entry, footfalls, dust, fire particles and camera shake. */
public final class WarClient {
    private static final RandomSource RANDOM = RandomSource.create();

    private WarClient() {}

    private static void sound(SoundEvent sound, Vec3 at, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.BLOCKS, volume, pitch,
                RandomSource.create(RANDOM.nextLong()), at.x, at.y, at.z));
    }

    public static void tick(WarMachine machine) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.distanceToSqr(machine) > 128 * 128) return;
        WarAudio.tick(machine);
        Level level = machine.level();
        int age = machine.age();
        Vec3 ground = new Vec3(machine.getX(), machine.ground(), machine.getZ());
        if (machine.deathTime > 0) {
            death(level, machine);
            return;
        }

        if (age < WarSpec.COUNTDOWN) {
            beacon(level, ground, age);
            return;
        }
        if (age < WarSpec.LANDED) {
            machine.sawFall = true;
            if (age == WarSpec.LANDED - 30) sound(TurretMod.WAR_FALL.get(), ground, 0.6F, 1F); // the last of the fall
            for (int i = 0; i < 4; i++) { // the trail it burns coming down
                level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true,
                        machine.getX() + RANDOM.nextGaussian() * 0.8, machine.getY() + 4 + RANDOM.nextDouble() * 4,
                        machine.getZ() + RANDOM.nextGaussian() * 0.8, 0, 0.15, 0);
            }
            for (int i = 0; i < 3; i++) {
                billow(machine.getX() + RANDOM.nextGaussian() * 0.7, machine.getY() + 5 + i * 1.6,
                        machine.getZ() + RANDOM.nextGaussian() * 0.7, 0, 0.05, 0,
                        1.3F + RANDOM.nextFloat() * 0.6F, 34, shade(0x6E6A68), 0.006F, -1.0E9);
            }
            return;
        }
        if (machine.sawFall && !machine.sawImpact) {
            machine.sawImpact = true;
            impact(level, ground);
        }
        if (age < WarSpec.LANDED + 60) smoke(level, ground, age - WarSpec.LANDED);
        if (machine.anim.takeStep() && age >= WarSpec.READY && machine.tickCount - machine.lastStep >= 8) {
            machine.lastStep = machine.tickCount;
            sound(TurretMod.WAR_STEP.get(), machine.position(), 1.4F, 1F);
            ArtilleryShake.add(machine.position(), 1F, 20, 6);
            ring(level, machine.position(), 1.8, 16, 0.1);
        }
        int action = machine.action();
        int t = (int) machine.actionAge(0F);
        if (action == WarSpec.STOMP && t == WarSpec.STOMP_HIT) {
            ArtilleryShake.add(machine.position(), 5.5F, 32, 18);
            ring(level, machine.position(), 2, 30, 0.3);
            ring(level, machine.position(), 5, 48, 0.2);
            ring(level, machine.position(), 8, 64, 0.1);
            level.addParticle(ParticleTypes.EXPLOSION, machine.getX(), machine.getY() + 0.3, machine.getZ(), 0, 0, 0);
        }
        if (action == WarSpec.PUNCH && t == WarSpec.PUNCH_HIT) {
            double yaw = Math.toRadians(machine.yBodyRot);
            Vec3 at = machine.position().add(-Math.sin(yaw) * 3.2, 2.2, Math.cos(yaw) * 3.2);
            level.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 0, 0, 0);
            level.addParticle(ParticleTypes.FLASH, at.x, at.y, at.z, 0, 0, 0);
            for (int i = 0; i < 40; i++) {
                level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z,
                        -Math.sin(yaw) * (0.3 + RANDOM.nextDouble()) + RANDOM.nextGaussian() * 0.3, RANDOM.nextGaussian() * 0.25,
                        Math.cos(yaw) * (0.3 + RANDOM.nextDouble()) + RANDOM.nextGaussian() * 0.3);
            }
            ring(level, machine.position(), 2.5, 32, 0.35);
            ArtilleryShake.add(machine.position(), 4F, 24, 12);
        }
        // Watches for the shot being passed, not an exact tick: it comes so soon that a late packet would skip it.
        int before = action == machine.heardAction ? machine.heardAge : -1;
        machine.heardAction = action;
        machine.heardAge = t;
        if (action == WarSpec.SHIELD) {
            if (passed(before, t, 0)) sound(TurretMod.WAR_SHIELD.get(), machine.position().add(0, 4, 0), 5F, 1F);
            for (int thump : WarSpec.THUMPS) {
                if (!passed(before, t, thump)) continue;
                ArtilleryShake.add(machine.position(), 3F, 24, 8);
                ring(level, machine.position(), 2.5, 28, 0.25);
            }
            if (passed(before, t, WarSpec.SLAM)) {
                ArtilleryShake.add(machine.position(), 5F, 32, 14);
                ring(level, machine.position(), 2, 30, 0.35);
                ring(level, machine.position(), 5, 40, 0.15);
                level.addParticle(ParticleTypes.FLASH, machine.getX(), machine.getY() + 4, machine.getZ(), 0, 0, 0);
            }
        }
        if (action == WarSpec.PLASMA) {
            Vec3 guns = machine.position().add(0, 5, 0);
            if (passed(before, t, 0)) sound(TurretMod.WAR_PLASMA_CHARGE.get(), guns, 4F, 1F);
            if (passed(before, t, WarSpec.PLASMA_FIRE)) sound(TurretMod.WAR_PLASMA_FIRE.get(), guns, 5F, 1F);
        }
        if (action == WarSpec.PLASMA && t >= WarSpec.PLASMA_FIRE && t < WarSpec.PLASMA_FIRE + WarSpec.PLASMA_TICKS) {
            if (passed(before, t, WarSpec.PLASMA_FIRE)) ArtilleryShake.add(machine.position(), 5F, 40, 12);
            if (machine.tickCount % 6 == 0) ArtilleryShake.add(machine.position(), 1.4F, 32, 8);
            Vec3 end = machine.position().add(machine.aim().x, machine.aim().y, machine.aim().z);
            for (int i = 0; i < 5; i++) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, RANDOM.nextGaussian() * 0.25,
                        RANDOM.nextGaussian() * 0.25, RANDOM.nextGaussian() * 0.25);
            }
            if (t % 4 == 0) ring(level, machine.position(), 2.2, 10, 0.12);
        }
        if (action == WarSpec.RAIL && (passed(before, t, WarSpec.RAIL_FIRE)
                || passed(before, t, WarSpec.RAIL_FIRE + WarSpec.RAIL_GAP))) {
            ArtilleryShake.add(machine.position(), 4F, 40, 9);
            double yaw = Math.toRadians(machine.yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
            for (int side = -1; side <= 1; side += 2) { // smoke and sparks roughly at each muzzle
                Vec3 m = machine.position().add(cos * side * 0.7 - sin * 2.6, 5.4, sin * side * 0.7 + cos * 2.6);
                level.addParticle(ParticleTypes.FLASH, m.x, m.y, m.z, 0, 0, 0);
                for (int i = 0; i < 5; i++) { // gas rolling off the barrel
                    billow(m.x, m.y, m.z, -sin * (0.08 + i * 0.09) + RANDOM.nextGaussian() * 0.04,
                            RANDOM.nextGaussian() * 0.03, cos * (0.08 + i * 0.09) + RANDOM.nextGaussian() * 0.04,
                            0.4F + RANDOM.nextFloat() * 0.35F, 18 + RANDOM.nextInt(12), shade(0xB9C4CC), 0.004F, -1.0E9);
                }
                for (int i = 0; i < 6; i++) {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, m.x, m.y, m.z,
                            -sin * RANDOM.nextDouble() * 0.5 + RANDOM.nextGaussian() * 0.08, RANDOM.nextGaussian() * 0.06,
                            cos * RANDOM.nextDouble() * 0.5 + RANDOM.nextGaussian() * 0.08);
                }
            }
            ring(level, machine.position(), 2, 24, 0.25); // dust blown out from under it
        }
        if (machine.getHealth() < machine.getMaxHealth() * 0.35F && age >= WarSpec.READY && machine.tickCount % 3 == 0) {
            billow(machine.getX() + RANDOM.nextGaussian() * 0.5, machine.getY() + 4.5,
                    machine.getZ() + RANDOM.nextGaussian() * 0.5, 0, 0.05, 0,
                    0.55F + RANDOM.nextFloat() * 0.3F, 32, shade(0x454240), 0.006F, -1.0E9);
        }
        if (action == WarSpec.FLAME && machine.firing()) fire(level, machine);
    }

    /** Smoke and sparks while it dies, and everything the final explosion throws up. */
    private static void death(Level level, WarMachine machine) {
        int t = machine.deathTime;
        Vec3 at = machine.position();
        if (!machine.heardDeath) { // one recording for the whole death, started with the animation
            machine.heardDeath = true;
            if (t < 10) sound(TurretMod.WAR_DEATH.get(), at.add(0, 4, 0), 8F, 1F);
        }
        if (t == WarSpec.DEATH_LEFT || t == WarSpec.DEATH_LEFT_2) {
            ArtilleryShake.add(at, 2.5F, 40, 10);
            sparks(level, at.add(0, 4, 0), 24, 0.45);
        }
        if (t <= 2) {
            var sounds = Minecraft.getInstance().getSoundManager();
            sounds.stop(TurretMod.WAR_SHIELD.getId(), SoundSource.BLOCKS);
            sounds.stop(TurretMod.WAR_PLASMA_CHARGE.getId(), SoundSource.BLOCKS);
            sounds.stop(TurretMod.WAR_PLASMA_FIRE.getId(), SoundSource.BLOCKS);
        }
        if (t == 1 || t == WarSpec.DEATH_SHOULDER || t == WarSpec.DEATH_ARM || t == WarSpec.DEATH_LAST) {
            ArtilleryShake.add(at, t == 1 ? 5F : 3F, 40, 12);
            level.addParticle(ParticleTypes.EXPLOSION, at.x, at.y + (t == 1 ? 4.5 : 3.5), at.z, 0, 0, 0);
            sparks(level, at.add(0, 4, 0), 30, 0.5);
            ring(level, at, 2.5, 18, 0.2);
        }
        if (t < WarSpec.DEATH_BOOM) {
            if (t > WarSpec.FIRE_LEFT && t % 2 == 0) {
                billow(at.x + RANDOM.nextGaussian() * 0.8, at.y + 4.5 + RANDOM.nextDouble(),
                        at.z + RANDOM.nextGaussian() * 0.8, 0, 0.09, 0, 1F + RANDOM.nextFloat(), 40, shade(0x35302E),
                        0.004F, -1.0E9);
                sparks(level, at.add(0, 4.5, 0), 3, 0.2);
            }
            return;
        }
        if (t != WarSpec.DEATH_BOOM) return;
        ArtilleryShake.add(at, 10F, 80, 45);
        WarFlash.flash(at);
        level.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 3, at.z, 0, 0, 0);
        level.addParticle(ParticleTypes.FLASH, at.x, at.y + 4, at.z, 0, 0, 0);
        ring(level, at, 2, 40, 0.6);
        ring(level, at, 5, 56, 0.35);
        sparks(level, at.add(0, 3, 0), 160, 0.9);
        for (int i = 0; i < 40; i++) {
            level.addParticle(ParticleTypes.LAVA, at.x + RANDOM.nextGaussian() * 1.5, at.y + 1 + RANDOM.nextDouble() * 3,
                    at.z + RANDOM.nextGaussian() * 1.5, 0, 0, 0);
        }
        for (int i = 0; i < 55; i++) { // the column of smoke it leaves behind
            billow(at.x + RANDOM.nextGaussian() * 1.6, at.y + 0.5 + RANDOM.nextDouble() * 6,
                    at.z + RANDOM.nextGaussian() * 1.6, RANDOM.nextGaussian() * 0.12, 0.03 + RANDOM.nextDouble() * 0.1,
                    RANDOM.nextGaussian() * 0.12, 1.6F + RANDOM.nextFloat() * 1.6F, 60 + RANDOM.nextInt(60),
                    shade(i % 3 == 0 ? 0x5A4A40 : 0x2E2B2A), 0.004F, at.y + 0.4);
        }
    }

    private static void sparks(Level level, Vec3 at, int count, double speed) {
        for (int i = 0; i < count; i++) {
            level.addParticle(i % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z,
                    RANDOM.nextGaussian() * speed, Math.abs(RANDOM.nextGaussian()) * speed, RANDOM.nextGaussian() * speed);
        }
    }

    private static boolean passed(int before, int now, int at) {
        return before < at && now >= at && now < at + 6;
    }

    /** A few sparks drawn in to the canister. The rest is drawn by the renderer. */
    private static void beacon(Level level, Vec3 ground, int age) {
        if (age % 3 != 0) return;
        double a = RANDOM.nextDouble() * Math.PI * 2, r = 2 + RANDOM.nextDouble() * 2;
        double x = Math.cos(a), z = Math.sin(a);
        level.addParticle(ParticleTypes.ELECTRIC_SPARK, ground.x + x * r, ground.y + 0.15, ground.z + z * r,
                -x * 0.1, 0.05, -z * 0.1);
    }

    /** One of the mod's smoke billows. Added straight to the engine, so it is seen however far off. */
    private static void billow(double x, double y, double z, double vx, double vy, double vz, float size, int life,
                               int rgb, float lift, double floor) {
        var particle = Minecraft.getInstance().particleEngine.createParticle(TurretMod.WAR_SMOKE.get(), x, y, z, vx, vy, vz);
        if (particle instanceof WarSmoke smoke) smoke.shape(size, life, rgb, lift, floor);
    }

    /** A grey, a little lighter or darker each time. */
    private static int shade(int rgb) {
        float k = 0.88F + RANDOM.nextFloat() * 0.22F;
        return channel(rgb >> 16 & 255, k) << 16 | channel(rgb >> 8 & 255, k) << 8 | channel(rgb & 255, k);
    }

    private static int channel(int value, float k) {
        return Math.min(255, (int) (value * k));
    }

    /** The colour of the dust kicked up here: grey, leaning towards whatever the ground is. */
    private static int dust(Level level, Vec3 at) {
        BlockPos under = BlockPos.containing(at.x, at.y - 0.3, at.z);
        BlockState below = level.getBlockState(under);
        int grey = 0xA8A29A;
        if (below.isAir()) return grey;
        int map = below.getMapColor(level, under).col, out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            out |= (int) ((grey >> shift & 255) * 0.62F + (map >> shift & 255) * 0.38F) << shift;
        }
        return out;
    }

    /** Dust and debris thrown outwards along the ground, unevenly, by a footfall or a blow. */
    private static void ring(Level level, Vec3 at, double radius, int count, double speed) {
        BlockState below = level.getBlockState(BlockPos.containing(at.x, at.y - 0.3, at.z));
        int tone = dust(level, at);
        for (int i = 0; i < count; i++) {
            double a = (i + RANDOM.nextDouble()) * Math.PI * 2 / count, cos = Math.cos(a), sin = Math.sin(a);
            double r = radius * (0.8 + RANDOM.nextDouble() * 0.4);
            if (i % 2 == 0) {
                double push = speed * (0.6 + RANDOM.nextDouble() * 0.8);
                billow(at.x + cos * r, at.y + 0.3, at.z + sin * r, cos * push, 0.015, sin * push,
                        (float) (0.4 + speed * 1.3) * (0.7F + RANDOM.nextFloat() * 0.6F), 18 + RANDOM.nextInt(16),
                        shade(tone), 0.002F, at.y + 0.25);
            }
            if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), at.x + cos * r, at.y + 0.15,
                        at.z + sin * r, cos * speed * 4, 0.3, sin * speed * 4);
            }
        }
    }

    private static void impact(Level level, Vec3 at) {
        level.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 0, 0, 0);
        level.addParticle(ParticleTypes.FLASH, at.x, at.y + 1, at.z, 0, 0, 0);
        ring(level, at, 2.5, 36, 0.45);
        int tone = dust(level, at);
        for (int i = 0; i < 80; i++) { // a fast wall of dust thrown outwards
            double a = (i + RANDOM.nextDouble()) * Math.PI * 2 / 80, speed = 0.55 + RANDOM.nextDouble() * 0.75;
            billow(at.x + Math.cos(a) * 2, at.y + 0.5 + RANDOM.nextDouble() * 1.2, at.z + Math.sin(a) * 2,
                    Math.cos(a) * speed, 0.01 + RANDOM.nextDouble() * 0.05, Math.sin(a) * speed,
                    1.1F + RANDOM.nextFloat() * 0.8F, 40 + RANDOM.nextInt(30), shade(tone), 0.002F, at.y + 0.7);
        }
        for (int i = 0; i < 70; i++) { // the thick bank that hangs where it came down
            double a = RANDOM.nextDouble() * Math.PI * 2, r = Math.sqrt(RANDOM.nextDouble()) * 5.5;
            billow(at.x + Math.cos(a) * r, at.y + 0.6 + RANDOM.nextDouble() * 2.6 * (1 - r / 7), at.z + Math.sin(a) * r,
                    Math.cos(a) * 0.09, 0.02, Math.sin(a) * 0.09,
                    1.6F + RANDOM.nextFloat() * 1.3F, 80 + RANDOM.nextInt(60), shade(0x8B8581), 0.0015F, at.y + 0.9);
        }
        for (int i = 0; i < 18; i++) { // and the column punched up the middle
            billow(at.x + RANDOM.nextGaussian(), at.y + 1, at.z + RANDOM.nextGaussian(),
                    RANDOM.nextGaussian() * 0.05, 0.2 + i * 0.045, RANDOM.nextGaussian() * 0.05,
                    1.3F + RANDOM.nextFloat() * 0.9F, 50 + RANDOM.nextInt(30), shade(0x6F6966), 0.008F, at.y + 0.9);
        }
        ArtilleryShake.add(at, 6F, 48, 24);
    }

    /** For three seconds after it lands the dust keeps rolling outwards. */
    private static void smoke(Level level, Vec3 at, int since) {
        double radius = 3 + Math.min(1, since / 40.0) * 6;
        int tone = dust(level, at);
        for (int i = 0, n = 6 - since / 12; i < n; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, r = radius * (0.6 + RANDOM.nextDouble() * 0.4);
            billow(at.x + Math.cos(a) * r, at.y + 0.5 + RANDOM.nextDouble() * 0.6, at.z + Math.sin(a) * r,
                    Math.cos(a) * 0.12, 0.01, Math.sin(a) * 0.12,
                    1F + RANDOM.nextFloat() * 0.9F, 40 + RANDOM.nextInt(30), shade(tone), 0.0015F, at.y + 0.6);
        }
    }

    /** Where the thrown beacon strikes: a flash, sparks leaping up and a kick of dust. */
    public static void flareLanded(WarFlare flare) {
        Level level = flare.level();
        Vec3 at = flare.position();
        level.addParticle(ParticleTypes.FLASH, at.x, at.y + 0.4, at.z, 0, 0, 0);
        for (int i = 0; i < 36; i++) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.2, at.z, RANDOM.nextGaussian() * 0.5,
                    RANDOM.nextDouble() * 0.9, RANDOM.nextGaussian() * 0.5);
        }
        for (int i = 0; i < 14; i++) {
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 0.2, at.z, RANDOM.nextGaussian() * 0.04,
                    0.08 + RANDOM.nextDouble() * 0.22, RANDOM.nextGaussian() * 0.04);
        }
        int tone = dust(level, at);
        for (int i = 0; i < 14; i++) {
            double a = (i + RANDOM.nextDouble()) * Math.PI * 2 / 14, speed = 0.12 + RANDOM.nextDouble() * 0.18;
            billow(at.x, at.y + 0.35, at.z, Math.cos(a) * speed, 0.02, Math.sin(a) * speed,
                    0.5F + RANDOM.nextFloat() * 0.4F, 20 + RANDOM.nextInt(16), shade(tone), 0.003F, at.y + 0.3);
        }
    }

    private static void fire(Level level, WarMachine machine) {
        var aim = machine.aim();
        double yaw = Math.toRadians(machine.yBodyRot);
        // Roughly the nozzle: forward and to the machine's left.
        Vec3 from = machine.position().add(Math.cos(yaw) * 1.4 - Math.sin(yaw) * 2.0, 3.0,
                Math.sin(yaw) * 1.4 + Math.cos(yaw) * 2.0);
        Vec3 way = machine.position().add(aim.x, aim.y, aim.z).subtract(from).normalize();
        for (int i = 0; i < 14; i++) {
            double speed = 0.8 + RANDOM.nextDouble() * 0.65; // far enough to fill the longer reach
            level.addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, way.x * speed + RANDOM.nextGaussian() * 0.06,
                    way.y * speed + RANDOM.nextGaussian() * 0.05, way.z * speed + RANDOM.nextGaussian() * 0.06);
        }
        if (machine.tickCount % 3 == 0) {
            Vec3 end = from.add(way.scale(WarSpec.FLAME_RANGE * 0.8));
            billow(end.x, end.y, end.z, way.x * 0.05, 0.08, way.z * 0.05, 0.8F + RANDOM.nextFloat() * 0.4F, 30,
                    shade(0x3C3634), 0.007F, -1.0E9);
        }
    }
}
