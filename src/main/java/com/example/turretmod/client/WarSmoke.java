package com.example.turretmod.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** A big billow of War Machine X's smoke: bursts out, drags to a stop, swells, turns slowly and breaks apart. */
public final class WarSmoke extends TextureSheetParticle {
    private final SpriteSet frames;
    private float size = 1F, lift;
    private final float spin;
    private double floor = -1.0E9;

    private WarSmoke(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet frames) {
        super(level, x, y, z);
        this.frames = frames;
        xd = vx;
        yd = vy;
        zd = vz;
        hasPhysics = false;
        lifetime = 40;
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        spin = (random.nextFloat() - 0.5F) * 0.04F;
        setSpriteFromAge(frames);
    }

    public static ParticleProvider<SimpleParticleType> provider(SpriteSet frames) {
        return (type, level, x, y, z, vx, vy, vz) -> new WarSmoke(level, x, y, z, vx, vy, vz, frames);
    }

    /** size is the half width in blocks once swollen; floor is the ground it may not sink into. */
    public void shape(float size, int life, int rgb, float lift, double floor) {
        this.size = size;
        this.lifetime = life;
        this.lift = lift;
        this.floor = floor;
        setColor((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F);
        setAlpha(0.92F);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        move(xd, yd, zd);
        if (y < floor) setPos(x, floor, z);
        xd *= 0.87;
        zd *= 0.87;
        yd = yd * 0.9 + lift;
        roll += spin;
        setSpriteFromAge(frames);
        float left = 1F - age / (float) lifetime;
        setAlpha(0.92F * Math.min(1F, left / 0.45F));
    }

    @Override
    public float getQuadSize(float partial) {
        float t = age + partial, burst = 1F - Math.min(1F, t / 9F);
        return size * (0.4F + 0.6F * (1F - burst * burst) + 0.3F * t / lifetime);
    }

    /** Lit from just above its middle, so a puff half in a slope does not turn black. */
    @Override
    public int getLightColor(float partial) {
        return LevelRenderer.getLightColor(level, BlockPos.containing(x, y + 0.6, z));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
