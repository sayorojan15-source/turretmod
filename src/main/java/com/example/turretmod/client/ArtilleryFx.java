package com.example.turretmod.client;

import com.example.turretmod.ArtilleryBlockEntity;
import com.example.turretmod.ArtilleryFxPayload;
import com.example.turretmod.ArtilleryMesh;
import com.example.turretmod.ArtilleryShell;
import com.example.turretmod.Ballistics;
import com.example.turretmod.SiloBlockEntity;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The noise, smoke and dust of the howitzer. */
public final class ArtilleryFx {
    private static final RandomSource RANDOM = RandomSource.create();

    private ArtilleryFx() {}

    private static void sound(SoundEvent sound, Vec3 at, float volume, float pitch) {
        // Volume above 1 carries further: 16 blocks for each point.
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.BLOCKS,
                volume, pitch, RandomSource.create(RANDOM.nextLong()), at.x, at.y, at.z));
    }

    private static void particle(ClientLevel level, ParticleOptions type, Vec3 at, double vx, double vy, double vz) {
        level.addParticle(type, true, at.x, at.y, at.z, vx, vy, vz);
    }

    private static double spread(double size) {
        return RANDOM.nextGaussian() * size;
    }

    /** Clods of whatever the ground is made of, kicked up in a ring. Nothing is actually dug. */
    private static void dust(ClientLevel level, Vec3 centre, double inner, double outer, int count, double lift) {
        for (int i = 0; i < count; i++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2, radius = inner + RANDOM.nextDouble() * (outer - inner);
            double x = centre.x + Math.cos(angle) * radius, z = centre.z + Math.sin(angle) * radius;
            BlockPos ground = BlockPos.containing(x, centre.y + 0.5, z);
            for (int drop = 0; drop < 4 && level.getBlockState(ground).isAir(); drop++) ground = ground.below();
            BlockState state = level.getBlockState(ground);
            if (state.isAir()) continue;
            Vec3 at = new Vec3(x, ground.getY() + 1.05, z);
            particle(level, new BlockParticleOption(ParticleTypes.BLOCK, state), at,
                    Math.cos(angle) * 0.2, lift * (0.5 + RANDOM.nextDouble()), Math.sin(angle) * 0.2);
            if (i % 4 == 0) particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, at,
                    Math.cos(angle) * 0.05, 0.015, Math.sin(angle) * 0.05);
        }
    }

    public static void handle(ArtilleryFxPayload fx) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (fx.kind() == ArtilleryFxPayload.FIRE) fire(level, fx);
        else if (fx.kind() == ArtilleryFxPayload.BOULDER) boulderImpact(level, fx.at());
        else if (fx.kind() == ArtilleryFxPayload.GRENADE) grenadeImpact(level, fx.at());
        else if (fx.kind() == ArtilleryFxPayload.CANNON) cannonImpact(level, fx.at());
        else if (fx.kind() == ArtilleryFxPayload.SLUG) slugImpact(level, fx.at());
        else impact(level, fx.at());
    }

    private static void fire(ClientLevel level, ArtilleryFxPayload fx) {
        if (level.getBlockEntity(fx.gun()) instanceof ArtilleryBlockEntity gun) gun.fired(fx.yaw(), fx.pitch());
        Vec3 muzzle = fx.at();
        Vec3 dir = Vec3.directionFromRotation(-fx.pitch(), -fx.yaw());
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize();
        sound(TurretMod.ARTILLERY_FIRE.get(), muzzle, 9F, 0.96F + RANDOM.nextFloat() * 0.08F);
        particle(level, ParticleTypes.FLASH, muzzle, 0, 0, 0);
        for (int i = 0; i < 24; i++) {
            double speed = 0.3 + RANDOM.nextDouble() * 0.7;
            particle(level, ParticleTypes.FLAME, muzzle, dir.x * speed + spread(0.07), dir.y * speed + spread(0.07),
                    dir.z * speed + spread(0.07));
        }
        for (int i = 0; i < 36; i++) { // a cloud thrown forward
            double speed = 0.05 + RANDOM.nextDouble() * 0.45;
            particle(level, ParticleTypes.LARGE_SMOKE, muzzle, dir.x * speed + spread(0.04),
                    dir.y * speed + spread(0.04), dir.z * speed + spread(0.04));
        }
        for (int i = -8; i <= 8; i++) { // jets out of both sides of the brake
            particle(level, ParticleTypes.CLOUD, muzzle, side.x * i * 0.06 + spread(0.02), spread(0.03),
                    side.z * i * 0.06 + spread(0.02));
        }
        for (int i = 0; i < 6; i++) {
            particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, muzzle.add(spread(0.5), spread(0.5), spread(0.5)),
                    spread(0.01), 0.02, spread(0.01));
        }
        Vec3 base = Vec3.atBottomCenterOf(fx.gun());
        dust(level, base, 1.8, 5.5, 90, 0.35); // the ground jumps
        ArtilleryShake.add(base, 4.5F, 48, 22);
    }

    private static void impact(ClientLevel level, Vec3 at) {
        sound(TurretMod.ARTILLERY_IMPACT.get(), at, 10F, 0.92F + RANDOM.nextFloat() * 0.16F);
        particle(level, ParticleTypes.EXPLOSION_EMITTER, at, 0, 0, 0);
        particle(level, ParticleTypes.FLASH, at.add(0, 1, 0), 0, 0, 0);
        for (int i = 0; i < 30; i++) {
            particle(level, ParticleTypes.FLAME, at.add(0, 0.3, 0), spread(0.22), Math.abs(spread(0.2)), spread(0.22));
            particle(level, ParticleTypes.LARGE_SMOKE, at.add(spread(1.2), Math.abs(spread(0.8)), spread(1.2)),
                    spread(0.08), 0.05 + Math.abs(spread(0.1)), spread(0.08));
        }
        for (int i = 0; i < 10; i++) { // the column that hangs afterwards
            particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, at.add(spread(1), 0.5 + i * 0.25, spread(1)),
                    spread(0.01), 0.04, spread(0.01));
        }
        for (int i = 0; i < 14; i++) particle(level, ParticleTypes.LAVA, at.add(spread(0.8), 0.3, spread(0.8)), 0, 0, 0);
        for (int i = 0; i < 40; i++) { // shock ring
            double angle = i * Math.PI / 20;
            particle(level, ParticleTypes.CLOUD, at.add(Math.cos(angle), 0.2, Math.sin(angle)),
                    Math.cos(angle) * 0.6, 0, Math.sin(angle) * 0.6);
        }
        dust(level, at, 0.3, 4.5, 80, 0.6);
        ArtilleryShake.add(at, 3.5F, 40, 16);
    }

    /** The silo's launch: hatch, steam, then the thump that throws the rock. */
    public static void silo(SiloBlockEntity silo) {
        if (silo.fireAge > 40 || !(silo.getLevel() instanceof ClientLevel level)) return;
        Vec3 centre = silo.centre(), mouth = centre.add(0, 0.85, 0);
        if (silo.fireAge == 0) sound(TurretMod.SILO_HATCH.get(), mouth, 1.2F, 0.7F);
        if (silo.fireAge < 10) {
            particle(level, ParticleTypes.CLOUD, mouth.add(spread(0.25), 0, spread(0.25)), spread(0.04), 0.03, spread(0.04));
        }
        if (silo.fireAge == Ballistics.SILO_WINDUP) {
            sound(TurretMod.SILO_LAUNCH.get(), mouth, 2.5F, 1.35F);
            for (int i = 0; i < 18; i++) {
                particle(level, ParticleTypes.LARGE_SMOKE, mouth.add(spread(0.3), 0, spread(0.3)),
                        spread(0.05), 0.08 + Math.abs(spread(0.14)), spread(0.05));
                double angle = i * Math.PI / 9;
                particle(level, ParticleTypes.CLOUD, mouth.add(Math.cos(angle) * 0.7, 0, Math.sin(angle) * 0.7),
                        Math.cos(angle) * 0.18, 0.02, Math.sin(angle) * 0.18);
            }
            dust(level, centre, 1.1, 2.6, 34, 0.25);
            ArtilleryShake.add(centre, 1.2F, 16, 9);
        } else if (silo.fireAge > Ballistics.SILO_WINDUP && silo.fireAge % 3 == 0) {
            particle(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, mouth.add(spread(0.2), 0, spread(0.2)), 0, 0.03, 0);
        }
    }

    private static void boulderImpact(ClientLevel level, Vec3 at) {
        sound(TurretMod.SILO_IMPACT.get(), at, 3F, 1.25F + RANDOM.nextFloat() * 0.15F);
        BlockParticleOption rock = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState());
        particle(level, ParticleTypes.EXPLOSION, at.add(0, 0.5, 0), 0, 0, 0);
        for (int i = 0; i < 40; i++) {
            particle(level, rock, at.add(spread(0.3), 0.3, spread(0.3)), spread(0.25), Math.abs(spread(0.3)), spread(0.25));
        }
        for (int i = 0; i < 14; i++) {
            particle(level, ParticleTypes.LARGE_SMOKE, at.add(spread(0.8), 0.2, spread(0.8)),
                    spread(0.05), 0.03, spread(0.05));
        }
        dust(level, at, 0.3, 3, 45, 0.4);
        ArtilleryShake.add(at, 1.8F, 20, 10);
    }

    private static void grenadeImpact(ClientLevel level, Vec3 at) {
        sound(TurretMod.SILO_IMPACT.get(), at, 2F, 1.6F + RANDOM.nextFloat() * 0.2F);
        particle(level, ParticleTypes.EXPLOSION, at.add(0, 0.4, 0), 0, 0, 0);
        for (int i = 0; i < 8; i++) {
            particle(level, ParticleTypes.LARGE_SMOKE, at.add(spread(0.6), 0.2, spread(0.6)), spread(0.04), 0.03, spread(0.04));
            particle(level, ParticleTypes.FLAME, at.add(0, 0.2, 0), spread(0.14), Math.abs(spread(0.1)), spread(0.14));
        }
        dust(level, at, 0.2, 2, 16, 0.25);
    }

    private static void cannonImpact(ClientLevel level, Vec3 at) {
        sound(TurretMod.ARTILLERY_IMPACT.get(), at, 4F, 1.35F + RANDOM.nextFloat() * 0.15F);
        particle(level, ParticleTypes.EXPLOSION, at.add(0, 0.5, 0), 0, 0, 0);
        particle(level, ParticleTypes.FLASH, at.add(0, 0.6, 0), 0, 0, 0);
        for (int i = 0; i < 12; i++) {
            particle(level, ParticleTypes.LARGE_SMOKE, at.add(spread(0.6), 0.2, spread(0.6)), spread(0.05), 0.04, spread(0.05));
            particle(level, ParticleTypes.FLAME, at.add(0, 0.2, 0), spread(0.18), Math.abs(spread(0.14)), spread(0.18));
        }
        dust(level, at, 0.2, 2.6, 30, 0.4);
        ArtilleryShake.add(at, 1.6F, 22, 9);
    }

    private static void slugImpact(ClientLevel level, Vec3 at) {
        sound(TurretMod.ARTILLERY_IMPACT.get(), at, 4F, 1.6F);
        particle(level, ParticleTypes.EXPLOSION_EMITTER, at, 0, 0, 0);
        particle(level, ParticleTypes.FLASH, at.add(0, 0.5, 0), 0, 0, 0);
        for (int i = 0; i < 30; i++) {
            particle(level, ParticleTypes.ELECTRIC_SPARK, at, spread(0.7), spread(0.7), spread(0.7));
            if (i % 3 == 0) particle(level, ParticleTypes.LARGE_SMOKE, at.add(spread(0.5), 0.2, spread(0.5)),
                    spread(0.06), 0.05, spread(0.06));
        }
        dust(level, at, 0.3, 3, 34, 0.5);
        ArtilleryShake.add(at, 2F, 24, 9);
    }

    /** Smoke that trails from the barrel after a shot. */
    public static void gun(ArtilleryBlockEntity gun) {
        if (gun.fireAge >= 70 || gun.fireAge % 3 != 0 || !(gun.getLevel() instanceof ClientLevel level)) return;
        float[] at = ArtilleryMesh.onBarrel(gun.viewPitch, ArtilleryMesh.MUZZLE, 0F);
        double a = Math.toRadians(gun.viewYaw);
        Vec3 muzzle = Vec3.atBottomCenterOf(gun.getBlockPos())
                .add(Math.sin(a) * at[1] / 16, at[0] / 16.0, Math.cos(a) * at[1] / 16);
        particle(level, ParticleTypes.LARGE_SMOKE, muzzle, spread(0.01), 0.04, spread(0.01));
    }

    /** Smoke trail, and the whistle that warns of the landing. */
    public static void shell(ArtilleryShell shell) {
        if (!(shell.level() instanceof ClientLevel level)) return;
        Vec3 step = shell.getDeltaMovement();
        if (shell.kind() == ArtilleryShell.SLUG) { // sparks and a thin vapour ring left in its wake
            for (int i = 0; i < 4; i++) {
                Vec3 at = shell.position().subtract(step.scale(i / 4.0));
                particle(level, ParticleTypes.ELECTRIC_SPARK, at, spread(0.12), spread(0.12), spread(0.12));
                if (i % 2 == 0) particle(level, ParticleTypes.SMOKE, at, 0, 0.01, 0);
            }
            return;
        }
        if (shell.kind() == ArtilleryShell.GRENADE || shell.kind() == ArtilleryShell.ROCKET) {
            particle(level, ParticleTypes.SMOKE, shell.position(), 0, 0, 0);
            return;
        }
        if (shell.kind() == ArtilleryShell.BOULDER) { // grit shaken loose, no burning trail
            particle(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState()),
                    shell.position(), spread(0.05), 0, spread(0.05));
            if (shell.tickCount % 2 == 0) particle(level, ParticleTypes.SMOKE, shell.position().subtract(step), 0, 0.01, 0);
            return;
        }
        for (int i = 0; i < 3; i++) {
            particle(level, ParticleTypes.SMOKE, shell.position().subtract(step.scale(i / 3.0)), 0, 0.01, 0);
        }
        particle(level, ParticleTypes.FLAME, shell.position(), 0, 0, 0);
        if (shell.tickCount == Math.max(1, shell.flight() - 24)) sound(TurretMod.ARTILLERY_WHISTLE.get(), shell.target(), 3F, 1F);
    }
}
