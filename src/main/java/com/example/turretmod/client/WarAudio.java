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
    private WarAudio() {}

    static void tick(WarMachine machine) {
        BossMusic.join(machine);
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
