package com.example.turretmod.client;

import com.example.turretmod.BehemothSpec;
import com.example.turretmod.BehemothTank;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The dust, smoke, engine noise and camera shake of a Behemoth. */
public final class BehemothClient {
    private static final RandomSource RANDOM = RandomSource.create();

    private BehemothClient() {}

    public static void tick(BehemothTank tank) {
        Level level = tank.level();
        var player = Minecraft.getInstance().player;
        if (player == null || player.distanceToSqr(tank) > 80 * 80) return; // too far to see or hear
        double dx = tank.getX() - tank.xo, dz = tank.getZ() - tank.zo, speed = Math.sqrt(dx * dx + dz * dz);
        boolean moving = speed > 0.02 || Math.abs(tank.getYRot() - tank.yRotO) > 1F;

        if ((tank.tickCount + tank.getId()) % (moving ? 14 : 34) == 0) {
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(TurretMod.BEHEMOTH_ENGINE.get(),
                    SoundSource.NEUTRAL, moving ? 0.7F : 0.25F, moving ? 1.05F : 0.7F,
                    RandomSource.create(RANDOM.nextLong()), tank.getX(), tank.getY() + 1, tank.getZ()));
        }
        double yaw = Math.toRadians(tank.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
        if (moving && tank.onGround() && tank.tickCount % 3 == 0) { // earth thrown up behind each track
            for (int side = -1; side <= 1; side += 2) {
                double x = tank.getX() + side * 1.25 * cos + 2.2 * sin, z = tank.getZ() + side * 1.25 * sin - 2.2 * cos;
                BlockPos below = BlockPos.containing(x, tank.getY() - 0.3, z);
                BlockState state = level.getBlockState(below);
                if (state.isAir()) continue;
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, tank.getY() + 0.15, z,
                        -dx * 2, 0.12, -dz * 2);
            }
        }
        if (tank.shotAge == 0) fired(tank, level);
        if (!tank.laser() && tank.shotAge > 0 && tank.shotAge < 16 && tank.shotAge % 3 == 0) {
            Vec3 m = muzzle(tank);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, m.x, m.y, m.z, 0, 0.02, 0);
        }
        if (tank.laser() && tank.charging() && tank.tickCount % 2 == 0) { // energy drawn into the emitter
            Vec3 m = muzzle(tank);
            double ox = RANDOM.nextGaussian() * 0.8, oy = RANDOM.nextGaussian() * 0.6, oz = RANDOM.nextGaussian() * 0.8;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, m.x + ox, m.y + oy, m.z + oz, -ox * 0.4, -oy * 0.4, -oz * 0.4);
        }
    }

    private static Vec3 muzzle(BehemothTank tank) {
        double[] p = BehemothSpec.turretPoint(BehemothSpec.barrelX(tank.laser(), tank.rank(), tank.barrel),
                BehemothSpec.BARREL_Y, BehemothSpec.muzzle(tank.laser(), tank.rank()), tank.getYRot(), tank.turretYaw);
        return tank.position().add(p[0], p[1], p[2]);
    }

    private static void fired(BehemothTank tank, Level level) {
        Vec3 m = muzzle(tank);
        double t = Math.toRadians(tank.turretYaw), fx = -Math.sin(t), fz = Math.cos(t);
        level.addParticle(ParticleTypes.FLASH, m.x, m.y, m.z, 0, 0, 0);
        if (!tank.laser()) {
            for (int i = 0; i < 14; i++) {
                double v = 0.05 + RANDOM.nextDouble() * 0.3;
                level.addParticle(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z,
                        fx * v + RANDOM.nextGaussian() * 0.03, 0.02, fz * v + RANDOM.nextGaussian() * 0.03);
            }
        } else {
            Vec3 end = tank.position().add(tank.beam().x, tank.beam().y, tank.beam().z);
            level.addParticle(ParticleTypes.EXPLOSION_EMITTER, end.x, end.y, end.z, 0, 0, 0);
            level.addParticle(ParticleTypes.FLASH, end.x, end.y, end.z, 0, 0, 0);
            for (int i = 0; i < 40; i++) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z,
                        RANDOM.nextGaussian() * 0.6, RANDOM.nextGaussian() * 0.6, RANDOM.nextGaussian() * 0.6);
                if (i % 3 == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, end.x, end.y, end.z,
                        RANDOM.nextGaussian() * 0.08, 0.06, RANDOM.nextGaussian() * 0.08);
            }
            ArtilleryShake.add(end, 3F, 32, 14);
        }
        // Blast rolling off the ground under the muzzle.
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            level.addParticle(ParticleTypes.CLOUD, tank.getX() + Math.cos(a) * 2.4, tank.getY() + 0.2,
                    tank.getZ() + Math.sin(a) * 2.4, Math.cos(a) * 0.15, 0.01, Math.sin(a) * 0.15);
        }
        ArtilleryShake.add(tank.position(), tank.laser() ? 3F : 1.8F, 24, tank.laser() ? 16 : 9);
    }
}
