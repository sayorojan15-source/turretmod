package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * The call-down voicelines. They run on each client from the machine's age: coordinates, then "War Machine online"
 * on the beat drop. The startup recording and the theme it carries on into are played by BossMusic.
 */
final class WarAudio {
    private static final int FLAME_START_TICKS = 72; // the length of the start recording

    private WarAudio() {}

    static void tick(WarMachine machine) {
        BossMusic.join(machine);
        flamethrower(machine);
        int age = machine.age();
        if (!machine.saidCoords && due(age, WarSpec.COORDS_AT)) {
            machine.saidCoords = true;
            line(machine, TurretMod.WAR_VO_COORDS.get());
        }
        if (!machine.saidOnline && due(age, WarSpec.LANDED)) {
            machine.saidOnline = true;
            machine.voiceUntil = machine.tickCount + 44;
            line(machine, TurretMod.WAR_VO_ONLINE.get());
        }
    }

    /** The start of the flamethrower, the roar it settles into for as long as it burns, and its cut-off. */
    private static void flamethrower(WarMachine machine) {
        boolean firing = machine.action() == WarSpec.FLAME && machine.firing() && machine.deathTime == 0;
        if (firing) {
            machine.flameGap = 0;
            if (machine.flameTicks == 0) flame(machine, TurretMod.WAR_FLAME_START.get(), false);
            if (machine.flameTicks == FLAME_START_TICKS) flame(machine, TurretMod.WAR_FLAME_LOOP.get(), true);
            machine.flameTicks++;
        } else if (machine.flameTicks > 0) {
            // A moment's grace, so a target slipping out of line does not make it stutter.
            if (++machine.flameGap < 6 && machine.deathTime == 0) {
                machine.flameTicks++;
                if (machine.flameTicks == FLAME_START_TICKS + 1) flame(machine, TurretMod.WAR_FLAME_LOOP.get(), true);
                return;
            }
            machine.flameTicks = 0;
            machine.flameGap = 0;
            flame(machine, TurretMod.WAR_FLAME_END.get(), false);
        }
    }

    private static void flame(WarMachine machine, SoundEvent sound, boolean loop) {
        Minecraft.getInstance().getSoundManager().play(new Flame(machine, sound, loop));
    }

    /** One part of the flamethrower's sound. The start and the loop go quiet as soon as the trigger is let go. */
    private static final class Flame extends AbstractTickableSoundInstance {
        private final WarMachine machine;
        private final boolean tail;

        Flame(WarMachine machine, SoundEvent sound, boolean loop) {
            super(sound, SoundSource.BLOCKS, RandomSource.create());
            this.machine = machine;
            this.tail = sound == TurretMod.WAR_FLAME_END.get();
            this.looping = loop;
            delay = 0;
            volume = 1F;
            x = machine.getX();
            y = machine.getY() + 3;
            z = machine.getZ();
        }

        @Override
        public void tick() {
            x = machine.getX();
            y = machine.getY() + 3;
            z = machine.getZ();
            if (!tail && (machine.flameTicks == 0 || machine.isRemoved())) volume -= 0.34F;
            if (volume <= 0F) stop();
        }
    }

    private static boolean due(int age, int at) {
        return age >= at && age < at + 10;
    }

    private static void line(WarMachine machine, SoundEvent sound) {
        Minecraft.getInstance().getSoundManager().play(new Line(machine, sound));
    }

    /** A voiceline that goes with a machine: loud near it, fading with distance, and gone when it is. */
    private static final class Line extends AbstractTickableSoundInstance {
        private final WarMachine machine;
        private float level = 1F;

        Line(WarMachine machine, SoundEvent sound) {
            super(sound, SoundSource.VOICE, RandomSource.create());
            this.machine = machine;
            delay = 0;
            attenuation = SoundInstance.Attenuation.NONE; // it is high overhead at first; distance is done by hand
            follow();
        }

        private void follow() {
            x = machine.getX();
            y = machine.ground() + 3;
            z = machine.getZ();
            var player = Minecraft.getInstance().player;
            double distance = player == null ? 0 : Math.sqrt(player.distanceToSqr(x, y, z));
            volume = (float) Math.max(0, Math.min(1, (80 - distance) / 56)) * level;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (machine.deathTime > 0) level -= 0.34F;
            else if (machine.isRemoved() || !machine.isAlive()) level -= 0.04F; // fades out rather than cuts
            if (level <= 0F) {
                stop();
                return;
            }
            follow();
        }
    }
}
