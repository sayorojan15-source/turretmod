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
 * The call-down voicelines and the theme. They run on each client from the machine's age: coordinates, startup,
 * drop, "War Machine online" on the beat, then the theme round and round. A client that only meets the machine
 * later hears the theme and none of the introduction.
 */
final class WarAudio {
    private static Track theme;
    private static WarMachine owner;
    private static int wait; // not asked for again at once if it would not start, as with the volume off

    private WarAudio() {}

    static void tick(WarMachine machine) {
        int age = machine.age();
        if (!machine.saidCoords && due(age, WarSpec.COORDS_AT)) {
            machine.saidCoords = true;
            line(machine, TurretMod.WAR_VO_COORDS.get());
        }
        if (!machine.saidIntro && due(age, WarSpec.INTRO_AT)) {
            machine.saidIntro = true;
            line(machine, TurretMod.WAR_INTRO.get());
        }
        if (!machine.saidOnline && due(age, WarSpec.LANDED)) {
            machine.saidOnline = true;
            machine.voiceUntil = machine.tickCount + 44;
            line(machine, TurretMod.WAR_VO_ONLINE.get());
        }
        // One theme at a time, however many machines are about.
        var sounds = Minecraft.getInstance().getSoundManager();
        boolean playing = theme != null && !theme.isStopped() && sounds.isActive(theme)
                && owner.level() == machine.level();
        if (wait > 0) wait--;
        if (age >= WarSpec.COUNTDOWN && machine.isAlive() && !playing && (wait == 0 || owner != machine)) {
            wait = 100;
            if (theme != null) sounds.stop(theme);
            owner = machine;
            theme = new Track(machine, TurretMod.WAR_MUSIC.get(), SoundSource.RECORDS, true);
            sounds.play(theme);
        }
    }

    private static boolean due(int age, int at) {
        return age >= at && age < at + 10;
    }

    private static void line(WarMachine machine, SoundEvent sound) {
        Minecraft.getInstance().getSoundManager().play(new Track(machine, sound, SoundSource.VOICE, false));
    }

    /** A sound that goes with a machine: loud near it, fading with distance, and gone when it is. */
    private static final class Track extends AbstractTickableSoundInstance {
        private final WarMachine machine;
        private final boolean music;
        private float level = 1F, duck = 1F;

        Track(WarMachine machine, SoundEvent sound, SoundSource source, boolean music) {
            super(sound, source, RandomSource.create());
            this.machine = machine;
            this.music = music;
            looping = music;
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
            float near = (float) Math.max(0, Math.min(1, (80 - distance) / 56));
            float mix = 1F;
            if (music) {
                // Well down while the machine is talking, eased so it never jumps.
                duck += ((machine.tickCount < machine.voiceUntil ? 0.3F : 0.8F) - duck) * 0.2F;
                if (machine.tickCount < 2) duck = 0.8F;
                mix = duck;
            }
            volume = near * level * mix;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (machine.isRemoved() || !machine.isAlive()) level -= 0.04F; // fades out rather than cuts
            if (level <= 0F) {
                stop();
                return;
            }
            follow();
            if (music && volume > 0.05F) Minecraft.getInstance().getMusicManager().stopPlaying();
        }
    }
}
