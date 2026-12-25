package com.example.turretmod.client;

import com.example.turretmod.RallyMath;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** One voice line at a time. It is a radio reply, so it is not tied to a place in the world. */
public final class RelocationVoice {
    private static final RandomSource RANDOM = RandomSource.create();
    private static SoundInstance playing;
    private static int previous = -1;

    private RelocationVoice() {}

    public static void play() {
        var sounds = Minecraft.getInstance().getSoundManager();
        if (playing != null && sounds.isActive(playing)) return; // let the current line finish
        previous = RallyMath.pickLine(TurretMod.RELOCATION_LINES.size(), previous, RANDOM.nextInt(1 << 20));
        playing = new SimpleSoundInstance(TurretMod.RELOCATION_LINES.get(previous).get().getLocation(),
                SoundSource.VOICE, 1F, 1F, RandomSource.create(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        sounds.play(playing);
    }
}
