package com.example.turretmod.client;

import com.example.turretmod.AlphaPredator;
import com.example.turretmod.AlphaSpec;
import com.example.turretmod.MusicPriority;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The only thing that plays boss music, so there is never more than one theme at a time. It is on the Music
 * volume slider. War Machine X has priority over Alpha Predator.
 */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public final class BossMusic {
    /** Alpha's theme comes in as its spawn recording dies down. */
    private static final int ALPHA_FROM = AlphaSpec.WARP + 50;

    private static final List<LivingEntity> BOSSES = new ArrayList<>();
    private static Track track;
    private static int wait; // not asked for again at once if it would not start
    private static boolean quiet;

    private BossMusic() {}

    /** While a theme is on, no other music or record may start. */
    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (!quiet || sound == null || sound instanceof Track) return;
        if (sound.getSource() == SoundSource.MUSIC || sound.getSource() == SoundSource.RECORDS) event.setSound(null);
    }

    /** Bosses report in from their client tick. */
    static void join(LivingEntity boss) {
        if (!BOSSES.contains(boss)) BOSSES.add(boss);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            quiet = false;
            stop();
            BOSSES.clear();
            return;
        }
        if (mc.isPaused()) return;
        if (wait > 0) wait--;
        BOSSES.removeIf(boss -> boss.isRemoved() || boss.level() != mc.level);

        LivingEntity war = null, alpha = null;
        double warAt = Double.POSITIVE_INFINITY, alphaAt = Double.POSITIVE_INFINITY;
        for (LivingEntity boss : BOSSES) {
            if (!boss.isAlive()) continue;
            double distance = Math.sqrt(mc.player.distanceToSqr(boss));
            // Whoever already has the music keeps it over another of its kind a little nearer.
            double rank = track != null && track.boss == boss ? distance - 24 : distance;
            if (boss instanceof WarMachine machine && warMusic(machine) != null) {
                if (rank < warAt) {
                    war = machine;
                    warAt = rank;
                }
            } else if (boss instanceof AlphaPredator predator && predator.age() >= ALPHA_FROM) {
                if (rank < alphaAt) {
                    alpha = predator;
                    alphaAt = rank;
                }
            }
        }
        boolean playing = track != null && !track.isStopped() && mc.getSoundManager().isActive(track);
        int current = !playing ? MusicPriority.NONE
                : track.boss instanceof WarMachine ? MusicPriority.WAR : MusicPriority.ALPHA;
        int choice = MusicPriority.choose(warAt, alphaAt, current);
        LivingEntity wanted = choice == MusicPriority.WAR ? war : choice == MusicPriority.ALPHA ? alpha : null;

        quiet = playing || wanted != null;
        if (quiet) {
            // Nothing else is heard behind a theme: not the game's music, not a jukebox.
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.RECORDS);
        }
        if (playing) {
            if (track.boss == wanted) {
                track.fading = false;
            } else if (wanted instanceof WarMachine) {
                stop(); // priority: cut straight over
                play(wanted);
            } else {
                track.fading = true; // the next starts only once this one has gone
            }
        } else if (wanted != null && (wait == 0 || track == null || track.boss != wanted)) {
            stop();
            play(wanted);
        }
        // The startup recording belongs to its moment: missed, it is not played late.
        for (LivingEntity boss : BOSSES) {
            if (boss instanceof WarMachine machine && machine.age() >= WarSpec.INTRO_AT + 10) machine.saidIntro = true;
        }
    }

    /** What this War Machine would have playing now, or null while it has nothing to play. */
    private static SoundEvent warMusic(WarMachine machine) {
        int age = machine.age();
        if (age >= WarSpec.LANDED) return TurretMod.WAR_MUSIC.get();
        boolean introRunning = track != null && track.boss == machine && !track.isStopped();
        boolean introDue = !machine.saidIntro && age >= WarSpec.INTRO_AT && age < WarSpec.INTRO_AT + 10;
        return introRunning || introDue ? TurretMod.WAR_INTRO.get() : null;
    }

    private static void play(LivingEntity boss) {
        if (boss instanceof WarMachine machine) {
            SoundEvent sound = warMusic(machine);
            if (sound == null) return;
            boolean intro = sound == TurretMod.WAR_INTRO.get();
            if (intro) machine.saidIntro = true;
            track = new Track(boss, sound, !intro, 1F);
        } else {
            track = new Track(boss, TurretMod.ALPHA_MUSIC.get(), true, 0F); // swells in
        }
        wait = 100;
        quiet = true;
        // Whatever else is already on the Music slider, the game's or another mod's, is cut before ours begins.
        Minecraft.getInstance().getSoundManager().stop(null, SoundSource.MUSIC);
        Minecraft.getInstance().getSoundManager().play(track);
    }

    private static void stop() {
        if (track != null) Minecraft.getInstance().getSoundManager().stop(track);
        track = null;
    }

    private static final class Track extends AbstractTickableSoundInstance {
        private final LivingEntity boss;
        private boolean fading;
        private float level, duck = 1F;

        Track(LivingEntity boss, SoundEvent sound, boolean loop, float level) {
            super(sound, SoundSource.MUSIC, RandomSource.create());
            this.boss = boss;
            this.level = level;
            looping = loop;
            delay = 0;
            attenuation = SoundInstance.Attenuation.NONE;
            relative = true; // music: it comes from nowhere in particular
            follow();
        }

        private void follow() {
            var player = Minecraft.getInstance().player;
            double distance = player == null ? 0 : Math.sqrt(player.distanceToSqr(boss));
            float mix;
            if (boss instanceof WarMachine machine) {
                // Full while the startup voiceline is in it, a little down after the drop, well down while it
                // talks in a fight. Eased so it never jumps.
                int age = machine.age();
                float wanted = age < WarSpec.LANDED ? 1F
                        : machine.tickCount < machine.voiceUntil ? (age < WarSpec.LANDED + 50 ? 0.65F : 0.3F) : 0.8F;
                duck += (wanted - duck) * 0.2F;
                mix = duck * (float) Math.max(0, Math.min(1, (80 - distance) / 56));
            } else {
                mix = 0.6F * (float) Math.max(0, Math.min(1, (96 - distance) / 48));
            }
            volume = Math.max(0F, Math.min(1F, level)) * mix;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (boss instanceof WarMachine machine && machine.deathTime > 0) level -= 0.34F; // ends as it is destroyed
            else if (fading || boss.isRemoved() || !boss.isAlive()) level -= 0.05F;
            else level = Math.min(1F, level + 0.025F);
            if (level <= 0F) {
                stop();
                return;
            }
            follow();
        }
    }
}
