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

/** The pod's jet, touchdown dust and door effects. All made on the client. */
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
            double height = EradSpec.height(age);
            particle(level, ParticleTypes.SOUL_FIRE_FLAME, x + RANDOM.nextGaussian() * 0.25, y - 0.2,
                    z + RANDOM.nextGaussian() * 0.25, 0, -0.25, 0);
            particle(level, ParticleTypes.SMOKE, x + RANDOM.nextGaussian() * 0.7, y + 4.5, z + RANDOM.nextGaussian() * 0.7,
                    0, 0.02, 0);
            if (height < 7) { // the jet reaches the ground and kicks up dust before the pod arrives
                double ground = y - height;
                for (int i = 0; i < 3; i++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2, c = Math.cos(a), s = Math.sin(a);
                    particle(level, ParticleTypes.CLOUD, x + c, ground + 0.15, z + s, c * 0.3, 0.01, s * 0.3);
                }
            }
            return;
        }
        if (pod.sawFall && !pod.sawImpact) {
            pod.sawImpact = true;
            impact(pod, level);
        }
        int since = age - EradSpec.FALL;
        if (since == EradSpec.SETTLE) { // the door bolts fire
            sound(TurretMod.ERAD_HATCH.get(), pod, 2F, 1F);
            Vec3 front = Vec3.directionFromRotation(0, pod.getYRot());
            for (int i = 0; i < 24; i++) {
                particle(level, i % 3 == 0 ? ParticleTypes.CRIT : ParticleTypes.CLOUD, x + front.x * 1.3 + RANDOM.nextGaussian() * 0.3,
                        y + 0.6 + RANDOM.nextDouble() * 2, z + front.z * 1.3 + RANDOM.nextGaussian() * 0.3,
                        front.x * 0.15 + RANDOM.nextGaussian() * 0.05, 0.02, front.z * 0.15 + RANDOM.nextGaussian() * 0.05);
            }
        }
    }

    private static void impact(EradPod pod, Level level) {
        double x = pod.getX(), y = pod.getY(), z = pod.getZ();
        sound(TurretMod.ERAD_IMPACT.get(), pod, 4F, 0.8F);
        ArtilleryShake.add(new Vec3(x, y, z), 1.6F, 14, 20);
        BlockState ground = level.getBlockState(BlockPos.containing(x, y - 0.5, z));
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI / 20, c = Math.cos(a), s = Math.sin(a);
            particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, x + c * 1.6, y + 0.1, z + s * 1.6, c * 0.09, 0.005, s * 0.09);
            particle(level, ParticleTypes.CLOUD, x + c * 1.4, y + 0.2, z + s * 1.4, c * 0.35, 0.01, s * 0.35);
            if (!ground.isAir() && i % 2 == 0) {
                particle(level, new BlockParticleOption(ParticleTypes.BLOCK, ground), x + c * 1.8, y + 0.1, z + s * 1.8,
                        c * 0.3, 0.25, s * 0.3);
            }
        }
    }
}
