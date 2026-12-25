package com.example.turretmod.client;

import com.example.turretmod.PatrolSpots;
import com.example.turretmod.RallyMath;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

/** A top-down picture of the six chunks around a barracks, with the patrol route drawn over it. */
public final class RallyMap implements AutoCloseable {
    public static final int SIZE = 144;
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "rally_map");
    private final BlockPos barracks;
    private DynamicTexture texture;

    public RallyMap(BlockPos barracks) {
        this.barracks = barracks;
    }

    public int originX() { return barracks.getX() - RallyMath.HALF; }
    public int originZ() { return barracks.getZ() - RallyMath.HALF; }

    /** Repaints the terrain from the chunks the client has. */
    public void refresh() {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (texture == null) {
            texture = new DynamicTexture(RallyMath.SPAN, RallyMath.SPAN, false);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
        }
        NativeImage image = texture.getPixels();
        if (image == null) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int px = 0; px < RallyMath.SPAN; px++) {
            int x = originX() + px;
            int northHeight = height(level, x, originZ() - 1);
            for (int pz = 0; pz < RallyMath.SPAN; pz++) {
                int z = originZ() + pz;
                int height = height(level, x, z);
                int rgb = 0x1B2016; // not loaded
                if (level.hasChunk(x >> 4, z >> 4)) {
                    pos.set(x, height - 1, z);
                    BlockState state = level.getBlockState(pos);
                    rgb = state.getMapColor(level, pos).col;
                    // Lighter going up, darker going down, like a paper map.
                    int shade = height > northHeight ? 255 : height < northHeight ? 180 : 220;
                    rgb = scale(rgb, shade);
                }
                image.setPixelRGBA(px, pz, 0xFF000000 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF));
                northHeight = height;
            }
        }
        texture.upload();
    }

    private static int height(Level level, int x, int z) {
        return level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) : 0;
    }

    private static int scale(int rgb, int by) {
        return (rgb >> 16 & 0xFF) * by / 255 << 16 | (rgb >> 8 & 0xFF) * by / 255 << 8 | (rgb & 0xFF) * by / 255;
    }

    /** The column under a spot on the map, or null if a soldier cannot patrol there. */
    public BlockPos pick(double mapX, double mapY) {
        int x = originX() + RallyMath.toBlock(mapX, SIZE);
        int z = originZ() + RallyMath.toBlock(mapY, SIZE);
        if (!RallyMath.allowed(x - barracks.getX(), z - barracks.getZ())) return null;
        return PatrolSpots.find(Minecraft.getInstance().level, barracks, x, z);
    }

    public int screenX(int left, BlockPos point) { return left + RallyMath.toPixel(point.getX() - originX(), SIZE); }
    public int screenY(int top, BlockPos point) { return top + RallyMath.toPixel(point.getZ() - originZ(), SIZE); }

    /** Terrain, chunk grid, barracks and player. */
    public void draw(GuiGraphics g, int left, int top) {
        if (texture != null) {
            g.blit(ID, left, top, SIZE, SIZE, 0F, 0F, RallyMath.SPAN, RallyMath.SPAN, RallyMath.SPAN, RallyMath.SPAN);
        }
        for (int block = 0; block < RallyMath.SPAN; block++) {
            int at = block * SIZE / RallyMath.SPAN;
            if ((originX() + block & 15) == 0) g.fill(left + at, top, left + at + 1, top + SIZE, 0x40000000);
            if ((originZ() + block & 15) == 0) g.fill(left, top + at, left + SIZE, top + at + 1, 0x40000000);
        }
        int cx = screenX(left, barracks), cy = screenY(top, barracks);
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF11150C);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF45C4FF);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            int x = player.getBlockX() - originX(), z = player.getBlockZ() - originZ();
            if (x >= 2 && z >= 2 && x < RallyMath.SPAN - 2 && z < RallyMath.SPAN - 2) {
                int sx = left + RallyMath.toPixel(x, SIZE), sy = top + RallyMath.toPixel(z, SIZE);
                float yaw = player.getYRot() * Mth.DEG_TO_RAD;
                line(g, sx, sy, sx - Math.round(Mth.sin(yaw) * 5), sy + Math.round(Mth.cos(yaw) * 5), 0xFFFFFFFF, 1);
                g.fill(sx - 1, sy - 1, sx + 2, sy + 2, 0xFFFFFFFF);
            }
        }
    }

    /** Numbered points joined in patrol order, closing the loop back to the first. */
    public void drawRoute(GuiGraphics g, Font font, int left, int top, List<BlockPos> route, int color, int dash) {
        int size = route.size();
        for (int i = 0; i < size && size > 1; i++) {
            if (i == size - 1 && size == 2) break; // two points: there and back along one line
            BlockPos a = route.get(i), b = route.get((i + 1) % size);
            line(g, screenX(left, a), screenY(top, a), screenX(left, b), screenY(top, b), color, dash);
        }
        for (int i = 0; i < size; i++) {
            int x = screenX(left, route.get(i)), y = screenY(top, route.get(i));
            g.fill(x - 4, y - 5, x + 5, y + 5, 0xFF11150C);
            g.fill(x - 3, y - 4, x + 4, y + 4, color);
            g.drawString(font, String.valueOf(i + 1), x - 2, y - 4, 0xFF11150C, false);
        }
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int dash) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            if (dash > 1 && (i / dash & 1) == 1) continue;
            int x = steps == 0 ? x0 : x0 + Math.round((x1 - x0) * i / (float) steps);
            int y = steps == 0 ? y0 : y0 + Math.round((y1 - y0) * i / (float) steps);
            g.fill(x, y, x + 2, y + 2, color);
        }
    }

    @Override
    public void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(ID);
        texture = null;
    }
}
