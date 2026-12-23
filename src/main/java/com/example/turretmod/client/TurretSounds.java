package com.example.turretmod.client;

import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Plays wind-up, the firing loop and wind-down on the client, so there are no gaps between them. */
public class TurretSounds {
    private static class State {
        boolean spinning, firing;
        TurretSound windUp, loop, windDown;
    }

    private static class TurretSound extends AbstractTickableSoundInstance {
        private final TurretBlockEntity turret;

        TurretSound(TurretBlockEntity turret, SoundEvent event, boolean loop) {
            super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.turret = turret;
            this.looping = loop;
            this.delay = 0;
            this.volume = 1.6F;
            this.x = turret.getBlockPos().getX() + 0.5;
            this.y = turret.getBlockPos().getY() + 0.9;
            this.z = turret.getBlockPos().getZ() + 0.5;
        }

        @Override
        public void tick() {
            if (turret.isRemoved() || (looping && !turret.isFiring())) stop();
        }

        void halt() {
            stop();
        }
    }

    public static void tick(TurretBlockEntity turret) {
        if (!(turret.soundState instanceof State)) turret.soundState = new State();
        State state = (State) turret.soundState;
        boolean spinning = turret.isSpinning();
        boolean firing = turret.isFiring();

        if (spinning && !state.spinning && !firing) {
            halt(state.windDown);
            state.windUp = play(turret, TurretMod.SPIN_UP.get(), false);
        }
        if (firing && !state.firing) {
            halt(state.windUp);
            halt(state.windDown);
            state.loop = play(turret, TurretMod.FIRE_LOOP.get(), true);
        } else if (!firing && state.firing) {
            halt(state.loop);
            state.windDown = play(turret, TurretMod.SPIN_DOWN.get(), false);
        }
        if (!spinning && state.spinning) halt(state.windUp);

        state.spinning = spinning;
        state.firing = firing;
    }

    private static TurretSound play(TurretBlockEntity turret, SoundEvent event, boolean loop) {
        TurretSound sound = new TurretSound(turret, event, loop);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    private static void halt(TurretSound sound) {
        if (sound != null) sound.halt();
    }
}
