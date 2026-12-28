package com.example.turretmod.client;

import com.example.turretmod.AlphaMissile;
import com.example.turretmod.AlphaPredator;
import com.example.turretmod.AlphaSpec;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.Map;
import java.util.WeakHashMap;

/** Alpha Predator's sounds, particles, camera shake, and the bending of the view while it warps in. */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public final class AlphaClient {
    private static final RandomSource RANDOM = RandomSource.create();

    /** What has already been heard from each one. */
    private static final class Heard {
        int action = -1;
        SoundInstance sound;
        boolean appeared, entered;
    }

    private static final Map<AlphaPredator, Heard> HEARD = new WeakHashMap<>();
    private static float warp;
    private static long warpTime = Long.MIN_VALUE;

    private AlphaClient() {}

    public static void tick(AlphaPredator alpha) {
        var mc = Minecraft.getInstance();
        BossMusic.join(alpha);
        if (mc.player == null || mc.player.distanceToSqr(alpha) > 160 * 160) return;
        Level level = alpha.level();
        Heard heard = HEARD.computeIfAbsent(alpha, key -> new Heard());
        int age = alpha.age();
        if (age < AlphaSpec.APPEAR + 30) AlphaWarpScreen.see(mc.player.position(), alpha, age);
        if (age < AlphaSpec.APPEAR) {
            warping(mc.player.position(), alpha, age);
            return;
        }
        if (!heard.appeared) {
            heard.appeared = true;
            if (age < AlphaSpec.APPEAR + 10) {
                level.addParticle(ParticleTypes.FLASH, alpha.getX(), alpha.getY() + 3, alpha.getZ(), 0, 0, 0);
                level.addParticle(ParticleTypes.SONIC_BOOM, alpha.getX(), alpha.getY() + 3.5, alpha.getZ(), 0, 0, 0);
                ring(level, alpha.position(), 3, 48, 0.5);
                ArtilleryShake.add(alpha.position(), 6F, 64, 30);
            }
        }

        // The entrance, once the warp is wholly over. Only heard by someone there as it begins.
        int entrance = age - AlphaSpec.WARP;
        if (!heard.entered && entrance >= 0) {
            heard.entered = true;
            if (entrance < 8) {
                mc.getSoundManager().play(new EntityBoundSoundInstance(TurretMod.ALPHA_SPAWN.get(), SoundSource.HOSTILE,
                        5F, 1F, alpha, RANDOM.nextLong()));
            }
        }
        if (entrance == 16) ArtilleryShake.add(alpha.position(), 2F, 32, 10);
        if (entrance == AlphaSpec.ENTRANCE_STAMP) {
            ArtilleryShake.add(alpha.position(), 5F, 48, 20);
            ring(level, alpha.position(), 3, 40, 0.35);
        }

        int action = alpha.deathTime > 0 ? AlphaSpec.NONE : alpha.action();
        if (action != heard.action) {
            if (heard.sound != null) mc.getSoundManager().stop(heard.sound); // cut off when interrupted
            heard.sound = null;
            SoundEvent sound = alpha.abilitySound(action);
            // Not replayed for someone who walks up half way through. Once it is being followed, a new ability is
            // always heard: the client's clock can be far enough off to make it look old.
            if (sound != null && (heard.action != -1 || alpha.actionAge(0F) < 10)) {
                heard.sound = new EntityBoundSoundInstance(sound, SoundSource.HOSTILE, 5F, 1F, alpha, RANDOM.nextLong());
                mc.getSoundManager().play(heard.sound);
            }
            heard.action = action;
        }

        if (alpha.anim.takeStep()) {
            level.playLocalSound(alpha.getX(), alpha.getY(), alpha.getZ(), TurretMod.ALPHA_STEP.get(), SoundSource.HOSTILE,
                    2.5F, 0.92F + RANDOM.nextFloat() * 0.12F, false);
            ArtilleryShake.add(alpha.position(), 1.3F, 24, 7);
            ring(level, alpha.position(), 2.2, 20, 0.1);
        }
        int t = (int) alpha.actionAge(0F);
        if (action == AlphaSpec.SLAM && t == AlphaSpec.SLAM_PLANT) ArtilleryShake.add(alpha.position(), 2.5F, 32, 10);
        if (action == AlphaSpec.SLAM && t == AlphaSpec.SLAM_BOOM) {
            ArtilleryShake.add(alpha.position(), 6F, 64, 30);
            ring(level, alpha.position(), 4, 48, 0.5);
            ring(level, alpha.position(), 7, 64, 0.3);
        }
        if (action == AlphaSpec.CHEST && (t == 20 || t == 34)) ArtilleryShake.add(alpha.position(), 2F, 32, 8);
        if (action == AlphaSpec.CHEST && t == AlphaSpec.CHEST_BOOM) {
            ArtilleryShake.add(alpha.position(), 5F, 48, 20);
            ring(level, alpha.position(), 3, 48, 0.8);
        }
        if (action == AlphaSpec.CRUSH && t == AlphaSpec.CRUSH_BOOM) {
            ArtilleryShake.add(alpha.position(), 6F, 64, 30);
            ring(level, alpha.position(), 3, 60, 0.6);
        }
        if (action == AlphaSpec.THRUST && t >= 14 && t <= AlphaSpec.THRUST_LAND) {
            for (int i = 0; i < 6; i++) { // smoke from the jets
                level.addParticle(i % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        alpha.getX() + RANDOM.nextGaussian() * 0.9, alpha.getY() + 0.3, alpha.getZ() + RANDOM.nextGaussian() * 0.9,
                        RANDOM.nextGaussian() * 0.08, -0.05, RANDOM.nextGaussian() * 0.08);
            }
            if (t == AlphaSpec.THRUST_LIFT) {
                ring(level, alpha.position(), 2, 36, 0.4);
                ArtilleryShake.add(alpha.position(), 3.5F, 40, 16);
            }
            if (t == AlphaSpec.THRUST_LAND) ArtilleryShake.add(alpha.position(), 5F, 48, 18);
        }
        if (action == AlphaSpec.FLAME && t >= AlphaSpec.FLAME_FROM && t < AlphaSpec.FLAME_TO) flame(level, alpha, t);
        if (alpha.crushed() && alpha.deathTime == 0 && action != AlphaSpec.CRUSH && alpha.tickCount % 3 == 0) {
            level.addParticle(ParticleTypes.FLAME, alpha.getX() + RANDOM.nextGaussian() * 0.5, alpha.getY() + 4,
                    alpha.getZ() + RANDOM.nextGaussian() * 0.5, 0, 0.04, 0); // burning from inside
        }
        if (alpha.deathTime > 0 && alpha.tickCount % 2 == 0) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, alpha.getX() + RANDOM.nextGaussian() * 1.5, alpha.getY() + 1.5,
                    alpha.getZ() + RANDOM.nextGaussian() * 1.5, 0, 0.05, 0);
        }
    }

    private static void warping(Vec3 viewer, AlphaPredator alpha, int age) {
        Level level = alpha.level();
        float k = age / (float) AlphaSpec.APPEAR;
        Vec3 heart = alpha.position().add(0, 3.5, 0);
        float near = (float) Math.max(0, 1 - viewer.distanceTo(heart) / 48);
        warp = near * k * k * k; // barely there for the first few seconds, violent by the end
        warpTime = level.getGameTime();
        for (int i = 0; i < 1 + (int) (k * k * 16); i++) { // the air dragged in
            double a = RANDOM.nextDouble() * Math.PI * 2, r = 3 + RANDOM.nextDouble() * 9, y = RANDOM.nextGaussian() * 3;
            double x = Math.cos(a) * r, z = Math.sin(a) * r;
            level.addParticle(i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL, heart.x + x, heart.y + y,
                    heart.z + z, -x * 0.07 - z * 0.04, -y * 0.07, -z * 0.07 + x * 0.04);
        }
        if (age % 20 == 0) ArtilleryShake.add(heart, 0.3F + 4F * k * k, 48, 20);
    }

    private static void flame(Level level, AlphaPredator alpha, int t) {
        double yaw = Math.toRadians(alpha.yBodyRot - AlphaSpec.flameAngle(t));
        Vec3 way = new Vec3(-Math.sin(yaw), -0.12, Math.cos(yaw));
        Vec3 from = alpha.position().add(way.x * 3, 3.6, way.z * 3);
        for (int i = 0; i < 16; i++) {
            double speed = 0.45 + RANDOM.nextDouble() * 0.4;
            level.addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, way.x * speed + RANDOM.nextGaussian() * 0.07,
                    way.y * speed + RANDOM.nextGaussian() * 0.05, way.z * speed + RANDOM.nextGaussian() * 0.07);
        }
    }

    public static void missile(AlphaMissile missile) {
        Level level = missile.level();
        if (missile.exploded()) {
            if (missile.blastAge() == 1) ArtilleryShake.add(missile.position(), 9F, 80, 45);
            return;
        }
        Vec3 move = missile.getDeltaMovement();
        for (int i = 0; i < 3; i++) {
            double k = i / 3.0;
            double x = missile.getX() - move.x * k, y = missile.getY() - move.y * k, z = missile.getZ() - move.z * k;
            if (!missile.nuke()) { // the warhead is thrown, not driven: it leaves nothing behind it
                level.addAlwaysVisibleParticle(i == 0 ? ParticleTypes.FLAME : ParticleTypes.SMOKE, true, x, y, z, 0, 0, 0);
            }
        }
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

    /** How strongly the view is being bent right now. */
    private static float bend() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || Math.abs(mc.level.getGameTime() - warpTime) > 2) return 0F;
        return warp * mc.options.screenEffectScale().get().floatValue();
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        float bend = bend();
        if (bend <= 0F) return;
        double time = Minecraft.getInstance().level.getGameTime() + event.getPartialTick();
        event.setFOV(event.getFOV() * (1 + bend * (0.14 * Math.sin(time * 0.55) + 0.06 * Math.sin(time * 1.7))));
    }

    @SubscribeEvent
    public static void roll(ViewportEvent.ComputeCameraAngles event) {
        float bend = bend();
        if (bend <= 0F) return;
        double time = Minecraft.getInstance().level.getGameTime() + event.getPartialTick();
        event.setRoll(event.getRoll() + (float) Math.sin(time * 0.4) * bend * 7F);
    }
}
