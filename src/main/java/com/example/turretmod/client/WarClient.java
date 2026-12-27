package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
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
        Level level = machine.level();
        int age = machine.age();
        Vec3 ground = new Vec3(machine.getX(), machine.ground(), machine.getZ());

        if (age < WarSpec.COUNTDOWN) {
            beacon(level, ground, age);
            return;
        }
        if (age < WarSpec.LANDED) {
            if (!machine.sawFall) {
                machine.sawFall = true;
                sound(TurretMod.WAR_FALL.get(), ground, 4F, 1F);
            }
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
        if (machine.anim.takeStep() && age >= WarSpec.READY) {
            sound(TurretMod.WAR_STEP.get(), machine.position(), 1.4F, 0.9F + RANDOM.nextFloat() * 0.2F);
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
        if (action == WarSpec.RAIL && (t == WarSpec.RAIL_FIRE || t == WarSpec.RAIL_FIRE + WarSpec.RAIL_GAP)) {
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

    /** Sparks drawn in to the canister, and pings that quicken as the drop nears. The rest is drawn by the renderer. */
    private static void beacon(Level level, Vec3 ground, int age) {
        for (int i = 0; i < 4; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, r = 3 + RANDOM.nextDouble() * 3;
            double x = Math.cos(a), z = Math.sin(a);
            level.addParticle(i % 2 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.SOUL_FIRE_FLAME,
                    ground.x + x * r, ground.y + 0.15, ground.z + z * r, -x * 0.12, 0.05, -z * 0.12);
        }
        level.addAlwaysVisibleParticle(ParticleTypes.END_ROD, true, ground.x + RANDOM.nextGaussian() * 0.3,
                ground.y + 1 + RANDOM.nextDouble() * 10, ground.z + RANDOM.nextGaussian() * 0.3, 0, 0.3, 0);
        int left = WarSpec.COUNTDOWN - age;
        if (age % Math.max(4, left / 6) == 0) sound(TurretMod.WAR_BEACON.get(), ground, 1.5F, 1F + age / 200F);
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
        for (int i = 0; i < 30; i++) {
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x + RANDOM.nextGaussian() * 2, at.y + 0.2,
                    at.z + RANDOM.nextGaussian() * 2, RANDOM.nextGaussian() * 0.04, 0.05, RANDOM.nextGaussian() * 0.04);
        }
        ArtilleryShake.add(at, 6F, 48, 24);
    }

    private static void fire(Level level, WarMachine machine) {
        var aim = machine.aim();
        double yaw = Math.toRadians(machine.yBodyRot);
        // Roughly the nozzle: forward and to the machine's left.
        Vec3 from = machine.position().add(Math.cos(yaw) * 1.4 - Math.sin(yaw) * 2.0, 3.0,
                Math.sin(yaw) * 1.4 + Math.cos(yaw) * 2.0);
        Vec3 way = machine.position().add(aim.x, aim.y, aim.z).subtract(from).normalize();
        for (int i = 0; i < 14; i++) {
            double speed = 0.5 + RANDOM.nextDouble() * 0.45;
            level.addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, way.x * speed + RANDOM.nextGaussian() * 0.06,
                    way.y * speed + RANDOM.nextGaussian() * 0.05, way.z * speed + RANDOM.nextGaussian() * 0.06);
        }
        if (machine.tickCount % 3 == 0) {
            Vec3 end = from.add(way.scale(WarSpec.FLAME_RANGE * 0.8));
            level.addParticle(ParticleTypes.LARGE_SMOKE, end.x, end.y, end.z, way.x * 0.05, 0.08, way.z * 0.05);
        }
    }
}
