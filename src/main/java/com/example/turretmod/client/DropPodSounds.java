package com.example.turretmod.client;

import com.example.turretmod.DropPodBlockEntity;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Charge-up, firing loop and the stop tail of the drop pod's machine gun. */
public class DropPodSounds {
    private static class State {
        boolean charging, firing;
        PodSound charge, loop;
    }

    private static class PodSound extends AbstractTickableSoundInstance {
        private final DropPodBlockEntity pod;

        PodSound(DropPodBlockEntity pod, SoundEvent event, boolean loop) {
            super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.pod = pod;
            this.looping = loop;
            this.delay = 0;
            this.volume = 1.6F;
            this.x = pod.getBlockPos().getX() + 0.5;
            this.y = pod.getBlockPos().getY() + 1.3;
            this.z = pod.getBlockPos().getZ() + 0.5;
        }

        @Override
        public void tick() {
            if (pod.isRemoved() || (looping && !pod.isFiring())) stop();
        }

        void halt() {
            stop();
        }
    }

    public static void tick(DropPodBlockEntity pod) {
        if (!(pod.soundState instanceof State)) pod.soundState = new State();
        State state = (State) pod.soundState;
        boolean charging = pod.isCharging(), firing = pod.isFiring();

        if (charging && !state.charging && !firing) state.charge = play(pod, TurretMod.POD_CHARGE.get(), false);
        if (!charging && state.charging && state.charge != null) state.charge.halt();
        if (firing && !state.firing) {
            state.loop = play(pod, TurretMod.POD_FIRE.get(), true);
        } else if (!firing && state.firing) {
            if (state.loop != null) state.loop.halt();
            play(pod, TurretMod.POD_STOP.get(), false);
        }
        state.charging = charging;
        state.firing = firing;
    }

    private static PodSound play(DropPodBlockEntity pod, SoundEvent event, boolean loop) {
        PodSound sound = new PodSound(pod, event, loop);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }
}
