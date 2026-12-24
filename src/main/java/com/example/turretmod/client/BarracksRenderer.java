package com.example.turretmod.client;

import com.example.turretmod.BarracksBlockEntity;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** A small fortified command post that grows as it is upgraded. The door is on the +z side. */
public class BarracksRenderer implements BlockEntityRenderer<BarracksBlockEntity> {
    private static final ResourceLocation WALL = texture("wall");
    private static final ResourceLocation ROOF = texture("roof");
    private static final ResourceLocation SANDBAG = texture("sandbag");
    private static final ResourceLocation METAL = texture("pod_gun");
    private static final ResourceLocation DARK = texture("dark");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation GLOW = texture("window");
    private static final ResourceLocation FLAG = texture("flag");
    private static final ResourceLocation PLASMA = texture("plasma");
    private static final ResourceLocation LENS = texture("lens");
    private static final int FULL_BRIGHT = 0xF000F0;
    private final TurretRenderer draw;

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public BarracksRenderer(BlockEntityRendererProvider.Context context) {
        draw = new TurretRenderer(context);
    }

    @Override
    public void render(BarracksBlockEntity barracks, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        // The centre block is buried inside the model, so take the light from above the roof.
        int light = LevelRenderer.getLightColor(barracks.getLevel(), barracks.getBlockPos().above(2));
        int rank = barracks.rank();
        float time = barracks.getLevel().getGameTime() % 24000 + partial;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-barracks.front().toYRot()));

        // Floor, walls and roof. Units are pixels; the building is 48 wide.
        box(DARK, -23, 0, -23, 46, 2, 46, pose, buffers, light, overlay);
        big(WALL, -21, 2, -21, 42, 24, 3, pose, buffers, light, overlay);  // back
        big(WALL, -21, 2, -18, 3, 24, 34, pose, buffers, light, overlay);  // sides
        big(WALL, 18, 2, -18, 3, 24, 34, pose, buffers, light, overlay);
        big(WALL, -18, 2, 13, 11, 24, 3, pose, buffers, light, overlay);   // front, either side of the door
        big(WALL, 7, 2, 13, 11, 24, 3, pose, buffers, light, overlay);
        big(WALL, -7, 22, 13, 14, 4, 3, pose, buffers, light, overlay);    // lintel
        box(DARK, -7, 2, -6, 14, 20, 1, pose, buffers, light, overlay);    // dark inside
        big(ROOF, -23, 26, -23, 46, 3, 42, pose, buffers, light, overlay);
        big(ROOF, -16, 29, -17, 32, 2, 30, pose, buffers, light, overlay);
        for (int x = -1; x <= 1; x += 2) {
            box(METAL, x * 20F - 2, 2, 12.5F, 4, 25, 4, pose, buffers, light, overlay);
            // Lit windows
            box(METAL, x * 12.5F - 4, 11, 15.8F, 8, 7, 0.8F, pose, buffers, light, overlay);
            box(GLOW, x * 12.5F - 3, 12, 16.4F, 6, 5, 0.4F, pose, buffers, FULL_BRIGHT, overlay);
            box(METAL, x * 12.5F - 0.4F, 12, 16.6F, 0.8F, 5, 0.3F, pose, buffers, light, overlay);
        }

        // Door slides up into the lintel
        float open = 0F;
        if (barracks.door > 0) {
            float left = Mth.lerp(partial, barracks.oldDoor, barracks.door);
            open = Math.min(1F, Math.min((BarracksBlockEntity.DOOR_TICKS - left) / 6F, left / 8F));
            open = Mth.clamp(open, 0F, 1F);
        }
        box(METAL, -7, 2 + 19 * open, 14, 14, 20 - 19 * open, 1.5F, pose, buffers, light, overlay);
        box(STEEL, -5, 11 + 10 * open, 15.5F, 10, 1.2F, 0.4F, pose, buffers, light, overlay);
        box(barracks.door > 0 ? GLOW : LENS, -1, 23, 16, 2, 2, 0.6F, pose, buffers, FULL_BRIGHT, overlay);

        // Sandbags beside the door, a taller stack at higher levels
        for (int side = -1; side <= 1; side += 2) {
            for (int row = 0; row < Math.min(3, 1 + rank / 2); row++) {
                for (int i = 0; i < 2; i++) {
                    float x = side * (11F + i * 7F) + (row % 2) * 1.5F * side - 3.3F;
                    box(SANDBAG, x, 2 + row * 3, 18, 6.6F, 3, 4.6F, pose, buffers, light, overlay);
                }
            }
        }

        // Flag with a gentle wave
        box(STEEL, -20.5F, 29, -20.5F, 1.2F, 22, 1.2F, pose, buffers, light, overlay);
        for (int i = 0; i < 5; i++) {
            float wave = Mth.sin(time * 0.18F - i * 0.9F) * i * 0.35F;
            box(FLAG, -19.3F + i * 2.6F, 43, -20.3F + wave, 2.6F, 7, 0.8F, pose, buffers, light, overlay);
        }
        // Rank plates above the door, one per level
        for (int i = 0; i < rank; i++) {
            box(FLAG, -rank * 2F + i * 4F + 0.6F, 26.5F, 19, 2.8F, 2, 0.6F, pose, buffers, FULL_BRIGHT, overlay);
        }

        if (rank >= 2) { // radio mast
            box(METAL, 14, 29, -18, 4, 4, 4, pose, buffers, light, overlay);
            box(STEEL, 15.6F, 33, -16.4F, 0.8F, 18, 0.8F, pose, buffers, light, overlay);
            box(((int) time / 10) % 2 == 0 ? LENS : DARK, 15, 51, -17, 2, 2, 2, pose, buffers, FULL_BRIGHT, overlay);
        }
        if (rank >= 3) { // armour plating and a sweeping searchlight
            for (int side = -1; side <= 1; side += 2) {
                big(METAL, side * 21.8F - 0.8F, 4, -20, 1.6F, 16, 36, pose, buffers, light, overlay);
            }
            pose.pushPose();
            pose.translate(0, 31F / 16F, 9F / 16F);
            box(DARK, -1.5F, 0, -1.5F, 3, 3, 3, pose, buffers, light, overlay);
            pose.mulPose(Axis.YP.rotationDegrees(Mth.sin(time * 0.03F) * 55F));
            box(METAL, -3, 3, -3, 6, 5, 6, pose, buffers, light, overlay);
            box(GLOW, -2, 4, 3, 4, 3, 0.6F, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
        if (rank >= 4) { // power core for the rail troopers
            box(METAL, -7, 31, -12, 14, 3, 14, pose, buffers, light, overlay);
            float pulse = 1F + Mth.sin(time * 0.2F) * 0.1F;
            pose.pushPose();
            pose.translate(0, 38F / 16F, -5F / 16F);
            pose.mulPose(Axis.YP.rotationDegrees(time * 3F));
            box(PLASMA, -3 * pulse, -3 * pulse, -3 * pulse, 6 * pulse, 6 * pulse, 6 * pulse, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
            for (int x = -1; x <= 1; x += 2) {
                box(STEEL, x * 6F - 1, 34, -6, 2, 9, 2, pose, buffers, light, overlay);
            }
        }
        pose.popPose();
    }

    private void box(ResourceLocation texture, float x, float y, float z, float w, float h, float d, PoseStack pose,
                     MultiBufferSource buffers, int light, int overlay) {
        draw.cube(texture, x, y, z, w, h, d, pose, buffers, light, overlay);
    }

    /** Splits a large box into 16 pixel tiles so the texture is not stretched. */
    private void big(ResourceLocation texture, float x, float y, float z, float w, float h, float d, PoseStack pose,
                     MultiBufferSource buffers, int light, int overlay) {
        for (float a = 0; a < w; a += 16) {
            for (float b = 0; b < h; b += 16) {
                for (float c = 0; c < d; c += 16) {
                    box(texture, x + a, y + b, z + c, Math.min(16, w - a), Math.min(16, h - b), Math.min(16, d - c),
                            pose, buffers, light, overlay);
                }
            }
        }
    }

    @Override
    public AABB getRenderBoundingBox(BarracksBlockEntity barracks) {
        return new AABB(barracks.getBlockPos()).inflate(2, 0, 2).expandTowards(0, 4, 0);
    }
}
