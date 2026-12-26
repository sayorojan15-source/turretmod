package com.example.turretmod.client;

import com.example.turretmod.RallyMath;
import com.example.turretmod.Soldier;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.HashMap;
import java.util.Map;

/** Weapon audio, played on the client in step with the animation. */
public final class UnitSounds {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final Map<SoundEvent, RallyMath.Limiter> LIMITS = new HashMap<>();
    private static final Map<Integer, FlameLoop> FLAMES = new HashMap<>();
    private static final Map<Integer, JetLoop> JETS = new HashMap<>();
    private static final int MAX_FLAMES = 3;

    private UnitSounds() {}

    private static void play(Soldier soldier, DeferredHolder<SoundEvent, SoundEvent> sound, float volume,
                             float spread, int length) {
        // At most three of the same sound at once, and never two on the same tick.
        if (!LIMITS.computeIfAbsent(sound.get(), key -> new RallyMath.Limiter(3, 1))
                .claim(soldier.level().getGameTime(), length)) return;
        float pitch = 1F - spread + RANDOM.nextFloat() * spread * 2F;
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound.get(), SoundSource.NEUTRAL,
                volume, pitch, RandomSource.create(RANDOM.nextLong()), soldier.getX(), soldier.getY() + 1.2, soldier.getZ()));
    }

    public static void shot(Soldier soldier) {
        boolean last = soldier.lastOfBurst();
        switch (soldier.unit()) {
            case SCOUT -> {
                if (soldier.rank() < 2) play(soldier, TurretMod.PISTOL_SHOT, 0.7F, 0.04F, 10);
                else if (last) play(soldier, TurretMod.RIFLE_TAIL, 0.65F, 0.03F, 9);
                else play(soldier, TurretMod.RIFLE_SHOT, 0.65F, 0.03F, 4);
            }
            case TROOPER -> {
                if (last) play(soldier, TurretMod.ROCKET_TAIL, 0.8F, 0.02F, 27);
                else play(soldier, TurretMod.ROCKET_SHOT, 0.8F, 0.02F, 10);
            }
            case RIOTER -> play(soldier, TurretMod.RIOTER_SHOT, 0.7F, 0.04F, 12);
            case RAIL -> play(soldier, TurretMod.PLASMA_SHOT, 0.9F, 0.03F, 24);
            case FLAME -> { // the flamethrower loops instead
            }
            case JET -> play(soldier, TurretMod.JET_RIFLE_SHOT, 0.7F, 0.04F, 6);
        }
    }

    /** Called every tick a soldier is spraying. Starts the loop once; the loop looks after itself. */
    public static void spray(Soldier soldier) {
        FLAMES.values().removeIf(loop -> loop.isStopped() || loop.soldier.level() != soldier.level()
                || !Minecraft.getInstance().getSoundManager().isActive(loop));
        if (FLAMES.containsKey(soldier.getId()) || FLAMES.size() >= MAX_FLAMES) return;
        if (soldier.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 32 * 32) return;
        FlameLoop loop = new FlameLoop(soldier);
        FLAMES.put(soldier.getId(), loop);
        play(soldier, TurretMod.FLAME_START, 0.65F, 0.04F, 10);
        Minecraft.getInstance().getSoundManager().play(loop);
    }

    /** Called every tick a jet trooper is in the air. */
    public static void jet(Soldier soldier) {
        JETS.values().removeIf(loop -> loop.isStopped() || loop.soldier.level() != soldier.level()
                || !Minecraft.getInstance().getSoundManager().isActive(loop));
        if (JETS.containsKey(soldier.getId()) || JETS.size() >= MAX_FLAMES) return;
        if (soldier.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 32 * 32) return;
        JetLoop loop = new JetLoop(soldier);
        JETS.put(soldier.getId(), loop);
        Minecraft.getInstance().getSoundManager().play(loop);
    }

    /** The thruster roar: swells on take-off and dies away after landing. */
    private static final class JetLoop extends AbstractTickableSoundInstance {
        private final Soldier soldier;

        JetLoop(Soldier soldier) {
            super(TurretMod.JET_LOOP.get(), SoundSource.NEUTRAL, RandomSource.create());
            this.soldier = soldier;
            looping = true;
            delay = 0;
            volume = 0.05F;
            pitch = 1.6F;
            x = soldier.getX();
            y = soldier.getY() + 1;
            z = soldier.getZ();
        }

        @Override
        public void tick() {
            boolean on = soldier.flying() && !soldier.isRemoved() && soldier.isAlive();
            volume = Math.min(0.3F, volume + (on ? 0.04F : -0.05F));
            x = soldier.getX();
            y = soldier.getY() + 1;
            z = soldier.getZ();
            if (volume <= 0F) stop();
        }
    }

    /** Fades in under the ignition and out under the shut-off. */
    private static final class FlameLoop extends AbstractTickableSoundInstance {
        private static final float VOLUME = 0.65F;
        private static final int GRACE = 5, FADE = 6;
        private final Soldier soldier;
        private int fade, quiet;
        private boolean ending;

        FlameLoop(Soldier soldier) {
            super(TurretMod.FLAME.get(), SoundSource.NEUTRAL, RandomSource.create());
            this.soldier = soldier;
            looping = true;
            delay = 0;
            volume = 0.05F;
            follow();
        }

        private void follow() {
            x = soldier.getX();
            y = soldier.getY() + 1.1;
            z = soldier.getZ();
        }

        @Override
        public void tick() {
            boolean gone = soldier.isRemoved() || !soldier.isAlive();
            // A short grace period keeps a brief loss of sight from restarting the flame.
            quiet = soldier.spraying() && !gone ? 0 : quiet + 1;
            if (!ending && (gone || quiet > GRACE)) {
                ending = true;
                play(soldier, TurretMod.FLAME_STOP, 0.65F, 0.03F, 13);
            }
            fade = ending ? fade - 1 : Math.min(FADE, fade + 1);
            if (ending && fade <= 0) {
                stop();
                return;
            }
            volume = VOLUME * Math.max(0.05F, fade / (float) FADE);
            follow();
        }
    }
}
