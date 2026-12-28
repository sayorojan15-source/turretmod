package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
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

        if (age < WarSpec.COUNTDOWN) {
            beacon(level, ground, age);
            return;
        }
        if (age < WarSpec.LANDED) {
            machine.sawFall = true;
            if (age == WarSpec.LANDED - 30) sound(TurretMod.WAR_FALL.get(), ground, 0.6F, 1F); // the last of the fall
            for (int i = 0; i < 8; i++) { // the trail it burns coming down
                level.addAlwaysVisibleParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE, true,
                        machine.getX() + RANDOM.nextGaussian() * 0.8, machine.getY() + 4 + RANDOM.nextDouble() * 4,
                        machine.getZ() + RANDOM.nextGaussian() * 0.8, 0, 0.15, 0);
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
                level.addParticle(i % 2 == 0 ? ParticleTypes.CRIT : ParticleTypes.CLOUD, at.x, at.y, at.z,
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
        if (action == WarSpec.RAIL && (passed(before, t, WarSpec.RAIL_FIRE)
                || passed(before, t, WarSpec.RAIL_FIRE + WarSpec.RAIL_GAP))) {
            ArtilleryShake.add(machine.position(), 4F, 40, 9);
            double yaw = Math.toRadians(machine.yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
            for (int side = -1; side <= 1; side += 2) { // smoke and sparks roughly at each muzzle
                Vec3 m = machine.position().add(cos * side * 0.7 - sin * 2.6, 5.4, sin * side * 0.7 + cos * 2.6);
                level.addParticle(ParticleTypes.FLASH, m.x, m.y, m.z, 0, 0, 0);
                for (int i = 0; i < 12; i++) {
                    level.addParticle(i % 2 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.ELECTRIC_SPARK, m.x, m.y, m.z,
                            -sin * RANDOM.nextDouble() * 0.5 + RANDOM.nextGaussian() * 0.08, RANDOM.nextGaussian() * 0.06,
                            cos * RANDOM.nextDouble() * 0.5 + RANDOM.nextGaussian() * 0.08);
                }
            }
            ring(level, machine.position(), 2, 24, 0.25); // dust blown out from under it
        }
        if (machine.getHealth() < machine.getMaxHealth() * 0.35F && age >= WarSpec.READY) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, machine.getX() + RANDOM.nextGaussian() * 0.6, machine.getY() + 4.5,
                    machine.getZ() + RANDOM.nextGaussian() * 0.6, 0, 0.06, 0);
        }
        if (action == WarSpec.FLAME && machine.firing()) fire(level, machine);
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

    private static void ring(Level level, Vec3 at, double radius, int count, double speed) {
        BlockState below = level.getBlockState(BlockPos.containing(at.x, at.y - 0.3, at.z));
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count, cos = Math.cos(a), sin = Math.sin(a);
            level.addParticle(ParticleTypes.CLOUD, at.x + cos * radius, at.y + 0.2, at.z + sin * radius,
                    cos * speed, 0.02, sin * speed);
            if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), at.x + cos * radius, at.y + 0.15,
                        at.z + sin * radius, cos * speed * 4, 0.3, sin * speed * 4);
            }
        }
    }

    private static void impact(Level level, Vec3 at) {
        level.addParticle(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 0, 0, 0);
        level.addParticle(ParticleTypes.FLASH, at.x, at.y + 1, at.z, 0, 0, 0);
        ring(level, at, 2.5, 36, 0.45);
        ring(level, at, 1.5, 24, 0.22);
        for (int i = 0; i < 160; i++) { // a fast wall of smoke thrown outwards
            double a = i * Math.PI * 2 / 160 + RANDOM.nextDouble() * 0.1, speed = 0.2 + RANDOM.nextDouble() * 0.45;
            puff(level, i % 4 == 0 ? ParticleTypes.POOF : ParticleTypes.LARGE_SMOKE, at, 1.5, a,
                    RANDOM.nextDouble() * 1.5, speed, 0.02 + RANDOM.nextDouble() * 0.08);
        }
        for (int i = 0; i < 220; i++) { // and the thick cloud that stays
            puff(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, at, RANDOM.nextDouble() * 5, RANDOM.nextDouble() * Math.PI * 2,
                    RANDOM.nextDouble() * 2.5, 0.01 + RANDOM.nextDouble() * 0.05, 0.005 + RANDOM.nextDouble() * 0.025);
        }
        ArtilleryShake.add(at, 6F, 48, 24);
    }

    /** For three seconds after it lands the dust keeps rolling outwards. */
    private static void smoke(Level level, Vec3 at, int since) {
        double radius = 3 + Math.min(1, since / 40.0) * 7;
        for (int i = 0, n = 18 - since / 5; i < n; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2;
            puff(level, i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE, at,
                    radius * (0.6 + RANDOM.nextDouble() * 0.4), a, RANDOM.nextDouble(), 0.04, 0.008);
        }
    }

    /** Smoke at an angle and distance from a spot, drifting straight out. Always drawn, even far off. */
    private static void puff(Level level, ParticleOptions kind, Vec3 at, double out, double angle, double up,
                             double speed, double rise) {
        double x = Math.cos(angle), z = Math.sin(angle);
        level.addAlwaysVisibleParticle(kind, true, at.x + x * out, at.y + 0.2 + up, at.z + z * out,
                x * speed, rise, z * speed);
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
            level.addParticle(ParticleTypes.LARGE_SMOKE, end.x, end.y, end.z, way.x * 0.05, 0.08, way.z * 0.05);
        }
    }
}
