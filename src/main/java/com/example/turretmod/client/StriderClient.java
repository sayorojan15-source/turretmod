package com.example.turretmod.client;

import com.example.turretmod.StriderGait;
import com.example.turretmod.StriderSpec;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarStrider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sounds, shell cases, smoke and dust. All of it is made on the client, and only near the camera. */
public final class StriderClient {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final Map<Integer, GunLoop> LOOPS = new HashMap<>();

    private StriderClient() {}

    private static void sound(SoundEvent sound, double x, double y, double z, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.NEUTRAL,
                volume, pitch, RandomSource.create(RANDOM.nextLong()), x, y, z));
    }

    public static void tick(WarStrider strider) {
        Level level = strider.level();
        boolean landed = strider.gait.takeLanded(), lifted = strider.gait.takeLifted();
        boolean near = strider.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 48 * 48;
        if (!near) return;

        if (lifted) sound(TurretMod.STRIDER_SERVO.get(), strider.getX(), strider.getY() + 2, strider.getZ(), 0.5F,
                0.9F + RANDOM.nextFloat() * 0.2F);
        else if (strider.tickCount % 110 == 0) { // settling noises while idle
            sound(TurretMod.STRIDER_SERVO.get(), strider.getX(), strider.getY() + 3, strider.getZ(), 0.2F,
                    0.6F + RANDOM.nextFloat() * 0.2F);
        }
        if (landed) footfall(strider, level);
        if (!strider.isAlive()) return;

        if (strider.lobAge == 0) launcher(strider, level);
        if (strider.firing()) guns(strider, level);

        LOOPS.values().removeIf(loop -> loop.isStopped() || loop.strider.level() != level
                || !Minecraft.getInstance().getSoundManager().isActive(loop));
        if (strider.firing() && strider.rank() >= 3 && !LOOPS.containsKey(strider.getId()) && LOOPS.size() < 3) {
            GunLoop loop = new GunLoop(strider);
            LOOPS.put(strider.getId(), loop);
            Minecraft.getInstance().getSoundManager().play(loop);
        }
    }

    /** Thud, dust and a small shake wherever a foot has just come down. */
    private static void footfall(WarStrider strider, Level level) {
        StriderGait.Foot foot = strider.gait.feet[0];
        StriderGait.Foot other = strider.gait.feet[1];
        // The foot that moved last tick is the one that landed.
        if (Math.abs(other.x - other.oldX) + Math.abs(other.y - other.oldY) + Math.abs(other.z - other.oldZ)
                > Math.abs(foot.x - foot.oldX) + Math.abs(foot.y - foot.oldY) + Math.abs(foot.z - foot.oldZ)) foot = other;
        sound(TurretMod.STRIDER_STEP.get(), foot.x, foot.y, foot.z, 1.3F, 0.9F + RANDOM.nextFloat() * 0.15F);
        BlockState ground = level.getBlockState(BlockPos.containing(foot.x, foot.y - 0.1, foot.z));
        if (!ground.isAir()) {
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI / 5;
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), foot.x + Math.cos(a) * 0.45,
                        foot.y + 0.05, foot.z + Math.sin(a) * 0.45, Math.cos(a) * 0.1, 0.15, Math.sin(a) * 0.1);
            }
        }
        ArtilleryShake.add(new Vec3(foot.x, foot.y, foot.z), 0.3F, 10, 4);
    }

    private static Vec3 at(WarStrider strider, StriderSpec.Weapon w, float muzzle) {
        StriderSpec.Weapon point = new StriderSpec.Weapon(w.type(), w.x(), w.y(), w.z(), muzzle);
        double[] m = StriderSpec.muzzle(point, strider.yHeadRot, strider.getXRot());
        return strider.position().add(m[0], m[1], m[2]);
    }

    private static void guns(WarStrider strider, Level level) {
        List<StriderSpec.Weapon> weapons = StriderSpec.weapons(strider.rank());
        List<StriderSpec.Weapon> guns = weapons.stream().filter(w -> w.type() != StriderSpec.GRENADE).toList();
        StriderSpec.Weapon gun = guns.get(strider.tickCount % guns.size());
        Vec3 muzzle = at(strider, gun, gun.muzzle()), breech = at(strider, gun, -2F);
        Vec3 aim = at(strider, gun, gun.muzzle() + 16F).subtract(muzzle);
        if (gun.type() == StriderSpec.MG && strider.tickCount % 4 == 0) {
            sound(TurretMod.STRIDER_MG.get(), muzzle.x, muzzle.y, muzzle.z, 0.9F, 0.75F + RANDOM.nextFloat() * 0.08F);
        }
        if (strider.tickCount % 2 == 0) { // spent cases fall from the breech
            level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)),
                    breech.x, breech.y - 0.15, breech.z, RANDOM.nextGaussian() * 0.04, 0.08, RANDOM.nextGaussian() * 0.04);
        }
        if (strider.tickCount % 3 == 0) {
            level.addParticle(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, aim.x * 0.05, 0.02, aim.z * 0.05);
            level.addParticle(ParticleTypes.CRIT, muzzle.x, muzzle.y, muzzle.z, aim.x * 2.4, aim.y * 2.4, aim.z * 2.4); // tracer
        }
    }

    private static void launcher(WarStrider strider, Level level) {
        for (StriderSpec.Weapon w : StriderSpec.weapons(strider.rank())) {
            if (w.type() != StriderSpec.GRENADE) continue;
            Vec3 muzzle = at(strider, w, w.muzzle());
            sound(TurretMod.STRIDER_GRENADE.get(), muzzle.x, muzzle.y, muzzle.z, 1.4F, 0.95F + RANDOM.nextFloat() * 0.1F);
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z,
                        RANDOM.nextGaussian() * 0.03, 0.03, RANDOM.nextGaussian() * 0.03);
            }
        }
    }

    /** The miniguns' roar, for as long as they fire. */
    private static final class GunLoop extends AbstractTickableSoundInstance {
        private final WarStrider strider;

        GunLoop(WarStrider strider) {
            super(TurretMod.STRIDER_MINIGUN.get(), SoundSource.NEUTRAL, RandomSource.create());
            this.strider = strider;
            looping = true;
            delay = 0;
            volume = 0.1F;
            follow();
        }

        private void follow() {
            x = strider.getX();
            y = strider.getY() + 3;
            z = strider.getZ();
        }

        @Override
        public void tick() {
            boolean on = strider.firing() && !strider.isRemoved() && strider.isAlive();
            volume = Math.min(strider.rank() >= 5 ? 1F : 0.75F, volume + (on ? 0.2F : -0.15F));
            pitch = strider.rank() >= 5 ? 0.85F : 1F;
            follow();
            if (volume <= 0F) stop();
        }
    }
}
