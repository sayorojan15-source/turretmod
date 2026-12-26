package com.example.turretmod.client;

import com.example.turretmod.EradPod;
import com.example.turretmod.EradSpec;
import com.example.turretmod.TurretMod;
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

/** Smoke trail, landing and hatch effects. All made on the client. */
public final class EradClient {
    private static final RandomSource RANDOM = RandomSource.create();

    private EradClient() {}

    private static void sound(SoundEvent sound, EradPod pod, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.BLOCKS, volume, pitch,
                RandomSource.create(RANDOM.nextLong()), pod.getX(), pod.getY() + 1, pod.getZ()));
    }

    private static void particle(Level level, ParticleOptions type, double x, double y, double z,
                                 double dx, double dy, double dz) {
        level.addAlwaysVisibleParticle(type, true, x, y, z, dx, dy, dz);
    }

    public static void tick(EradPod pod) {
        Level level = pod.level();
        int age = pod.age();
        double x = pod.getX(), y = pod.getY(), z = pod.getZ();
        if (age < EradSpec.FALL) {
            pod.sawFall = true;
            for (int i = 0; i < 6; i++) {
                double px = x + RANDOM.nextGaussian() * 0.6, pz = z + RANDOM.nextGaussian() * 0.6;
                particle(level, i < 2 ? ParticleTypes.FLAME : ParticleTypes.CAMPFIRE_COSY_SMOKE, px,
                        y + 3 + i * 0.5, pz, 0, 0.05, 0);
            }
            return;
        }
        if (pod.sawFall && !pod.sawImpact) {
            pod.sawImpact = true;
            impact(pod, level);
        }
        int since = age - EradSpec.FALL;
        if (since == EradSpec.SETTLE) sound(TurretMod.ERAD_HATCH.get(), pod, 2F, 1F);
        // steam from the seams while the hatches move
        if (since >= EradSpec.SETTLE && since < EradSpec.SETTLE + EradSpec.OPEN && since % 2 == 0) {
            Vec3 front = Vec3.directionFromRotation(0, pod.getYRot());
            for (int side = -1; side <= 1; side += 2) {
                particle(level, ParticleTypes.CLOUD, x + front.x * 1.5 - front.z * side * 0.9, y + 1,
                        z + front.z * 1.5 + front.x * side * 0.9, -front.z * side * 0.06, 0.02, front.x * side * 0.06);
            }
        }
        // the wreck smoulders for a while
        if (since > 4 && since < 400 && since % 8 == 0) {
            particle(level, ParticleTypes.SMOKE, x + RANDOM.nextGaussian(), y + 0.3, z + RANDOM.nextGaussian(), 0, 0.03, 0);
        }
    }

    private static void impact(EradPod pod, Level level) {
        double x = pod.getX(), y = pod.getY(), z = pod.getZ();
        sound(TurretMod.ERAD_IMPACT.get(), pod, 4F, 0.8F);
        ArtilleryShake.add(new Vec3(x, y, z), 4F, 40, 30);
        particle(level, ParticleTypes.EXPLOSION_EMITTER, x, y + 0.5, z, 0, 0, 0);
        particle(level, ParticleTypes.FLASH, x, y + 1, z, 0, 0, 0);
        BlockState ground = level.getBlockState(BlockPos.containing(x, y - 0.5, z));
        for (int i = 0; i < 64; i++) {
            double a = i * Math.PI / 32, c = Math.cos(a), s = Math.sin(a);
            particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, x + c * 2, y + 0.2, z + s * 2, c * 0.22, 0.01, s * 0.22);
            particle(level, ParticleTypes.CLOUD, x + c * 1.5, y + 0.3, z + s * 1.5, c * 0.6, 0.02, s * 0.6);
            if (!ground.isAir()) {
                for (int ring = 2; ring <= 4; ring += 2) { // debris thrown up in two rings
                    particle(level, new BlockParticleOption(ParticleTypes.BLOCK, ground), x + c * ring, y + 0.1,
                            z + s * ring, c * 0.5, 0.6 + RANDOM.nextDouble() * 0.5, s * 0.5);
                }
            }
        }
        for (int i = 0; i < 30; i++) {
            particle(level, ParticleTypes.LAVA, x + RANDOM.nextGaussian(), y + 0.3, z + RANDOM.nextGaussian(), 0, 0, 0);
        }
    }
}
