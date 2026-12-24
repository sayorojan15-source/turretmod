package com.example.turretmod.client;

import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretKind;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.LevelRenderer;

public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {
    private static final ResourceLocation BODY = texture("body");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation DARK = texture("dark");
    private static final ResourceLocation BARREL = texture("barrel");
    private static final ResourceLocation ARMOR = texture("armor");
    private static final ResourceLocation AMMO_BOX = texture("ammo_box");
    private static final ResourceLocation LENS = texture("lens");
    private static final ResourceLocation WARHEAD = texture("warhead");
    private static final ResourceLocation BRASS = texture("brass");
    private static final ResourceLocation MUZZLE_FLASH = texture("muzzle_flash");
    private static final ResourceLocation TRACER = texture("tracer");
    private static final ResourceLocation FIREBALL = texture("fireball");
    private static final ResourceLocation BLAST_SMOKE = texture("blast_smoke");
    private static final ResourceLocation COPPER = texture("copper");
    private static final ResourceLocation CERAMIC = texture("ceramic");
    private static final ResourceLocation CAMO = ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/block/camo.png");
    private static final ResourceLocation HAZARD = ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/block/hazard.png");
    private static final ResourceLocation PIXEL = texture("pixel");
    private static final ResourceLocation PLUME = texture("plume");
    private static final ResourceLocation FLASH_STAR = texture("flash_star");
    private static final int FULL_BRIGHT = 0xF000F0;
    private int tint = -1; // ARGB colour applied to boxes

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        TurretKind kind = turret.kind();
        float deploy = turret.deployProgress(partial);
        float yaw = Mth.rotLerp(partial, turret.oldYaw, turret.yaw);
        float pitch = Mth.lerp(partial, turret.oldPitch, turret.pitch);
        Vec3 pivot = Vec3.atLowerCornerOf(turret.getBlockPos()).add(0.5, kind.pivotHeight, 0.5);

        // Effects, positioned relative to the weapon's pivot
        pose.pushPose();
        pose.translate(pivot.x - turret.getBlockPos().getX(), pivot.y - turret.getBlockPos().getY(),
                pivot.z - turret.getBlockPos().getZ());
        renderCasings(turret, partial, pose, buffers, light, overlay);
        renderRockets(turret, partial, pivot, pose, buffers, overlay);
        renderTracers(turret, partial, pose, buffers, overlay);
        renderBlasts(turret, partial, pivot, pose, buffers, overlay);
        renderArcs(turret, partial, pivot, pose, buffers);
        pose.popPose();

        if (kind == TurretKind.TESLA) {
            renderTeslaBox(deploy, pose, buffers, light, overlay);
            renderTesla(turret, partial, deploy, pose, buffers, light, overlay);
            return;
        }
        if (kind == TurretKind.HEAVY) {
            renderGoliath(turret, partial, deploy, yaw, pitch, pose, buffers, light, overlay);
            return;
        }
        renderBase(deploy, pose, buffers, light, overlay);

        // The column lifts the mount out of the base
        boolean rocket = kind == TurretKind.ROCKET;
        float rise = rocket ? ease(deploy, 0.12F, 0.36F) : bounce(deploy, 0.18F, 0.42F);
        float arms = rocket ? ease(deploy, 0.3F, 0.44F) : bounce(deploy, 0.4F, 0.56F);
        // A quick look left and right once the minigun is assembled
        float scan = !rocket && deploy > 0.78F && deploy < 1F
                ? Mth.sin((deploy - 0.78F) / 0.22F * (float) (Math.PI * 2)) * 28F : 0F;

        pose.pushPose();
        pose.translate(0.5, 0.95 - (1F - rise) * 6.5F / 16F, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw + scan));
        cube(STEEL, -4, -6.6F, -4, 8, 1, 8, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        cube(DARK, -3.5F, -6.8F, -3.5F, 7, 1.4F, 7, pose, buffers, light, overlay);
        pose.popPose();
        cube(BODY, -2, -5.6F, -2, 4, 2, 4, pose, buffers, light, overlay);
        float arm = rocket ? 2.2F : 3.6F;
        cube(BODY, -arm - 1, -4.6F, -1.5F, arm * 2 + 2, 1.2F, 3, pose, buffers, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose(); // support arms swing up from flat
            pose.translate(side * arm / 16F, -4F / 16F, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * 90F * (1F - arms)));
            cube(ARMOR, -0.5F, 0, -1.8F, 1, 5, 3.6F, pose, buffers, light, overlay);
            cube(STEEL, -0.8F, 3.1F, -0.9F, 1.6F, 1.8F, 1.8F, pose, buffers, light, overlay);
            pose.popPose();
            pose.pushPose(); // diagonal brace
            pose.translate(side * (arm + 1F) / 16F, -5.6F / 16F, -3.6F / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(38F + 52F * (1F - arms)));
            cube(BODY, -0.6F, 0, -0.9F, 1.2F, 7, 1.8F, pose, buffers, light, overlay);
            pose.popPose();
        }

        if (rocket) {
            if (deploy > 0.3F) {
                pose.mulPose(Axis.XP.rotationDegrees(-pitch));
                renderLauncher(deploy, pose, buffers, light, overlay);
            }
        } else if (deploy > 0.45F) {
            // The gun flips up from pointing at the floor
            float unfold = bounce(deploy, 0.5F, 0.72F);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch + 80F * (1F - unfold)));
            renderMinigun(turret, partial, deploy, pose, buffers, light, overlay);
        }
        pose.popPose();
    }

    /** Smooth 0 to 1 as the animation moves from "from" to "to". */
    private static float ease(float progress, float from, float to) {
        float t = Mth.clamp((progress - from) / (to - from), 0F, 1F);
        return 1F - (1F - t) * (1F - t) * (1F - t);
    }

    /** Like ease, but overshoots a little and settles. */
    private static float bounce(float progress, float from, float to) {
        float t = Mth.clamp((progress - from) / (to - from), 0F, 1F) - 1F;
        return 1F + 2.7F * t * t * t + 1.7F * t * t;
    }

    /** The platform. Its feet slide out from the middle. Units are pixels above the floor. */
    private void renderBase(float deploy, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float spread = bounce(deploy, 0F, 0.2F);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                float cx = x * (2F + 4F * spread), cz = z * (2F + 4F * spread);
                cube(BODY, cx - 2, 0, cz - 2, 4, 2, 4, pose, buffers, light, overlay);
                cube(STEEL, cx - 1, 2, cz - 1, 2, 0.6F, 2, pose, buffers, light, overlay);
            }
        }
        cube(CAMO, -6, 1, -6, 12, 3, 12, pose, buffers, light, overlay);
        cube(HAZARD, -6.2F, 4, -6.2F, 12.4F, 1, 12.4F, pose, buffers, light, overlay);
        cube(CAMO, -5, 5, -5, 10, 2, 10, pose, buffers, light, overlay);
        cube(BODY, -4, 7, -4, 8, 1, 8, pose, buffers, light, overlay);
        cube(STEEL, -2, 8, -2, 4, 2, 4, pose, buffers, light, overlay);
        pose.popPose();
    }

    private void renderMinigun(TurretBlockEntity turret, float partial, float deploy, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay) {
        // Receiver with top cover, rear drive motor and grips
        cube(BODY, -2.8F, -2.6F, -5, 5.6F, 5.2F, 8, pose, buffers, light, overlay);
        cube(STEEL, -2.2F, 2.6F, -4, 4.4F, 0.7F, 6, pose, buffers, light, overlay);
        cube(DARK, -2, -2, -7.5F, 4, 4, 2.5F, pose, buffers, light, overlay);
        cube(STEEL, -1.4F, -1.4F, -9, 2.8F, 2.8F, 1.5F, pose, buffers, light, overlay);
        cube(DARK, -2.6F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        cube(DARK, 1.8F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        // Optic pops up last
        if (deploy > 0.7F) {
            float up = (1F - bounce(deploy, 0.7F, 0.85F)) * -2.5F;
            cube(DARK, -0.4F, 3.3F + up, -2, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
            cube(BODY, -1, 4 + up, -3, 2, 2, 4.5F, pose, buffers, light, overlay);
            cube(LENS, -0.7F, 4.3F + up, 1.5F, 1.4F, 1.4F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        }
        // Ejection port
        cube(STEEL, -3.3F, -1.2F, -2.5F, 0.6F, 2.4F, 4, pose, buffers, light, overlay);
        cube(DARK, -3.45F, -0.6F, -1.8F, 0.3F, 1.2F, 2.6F, pose, buffers, light, overlay);
        // Ammo box swings in from the side, then the feed belt connects
        if (deploy > 0.66F) {
            float in = (1F - bounce(deploy, 0.66F, 0.82F)) * 7F;
            cube(AMMO_BOX, 4.4F + in, -6, -4.5F, 4, 5, 6, pose, buffers, light, overlay);
            cube(DARK, 4.6F + in, -1, -4.3F, 3.6F, 0.5F, 5.6F, pose, buffers, light, overlay);
        }
        if (deploy > 0.8F) {
            float[][] chute = {{5.2F, -0.8F}, {4.8F, 0.1F}, {4.1F, 0.7F}, {3.2F, 0.8F}};
            for (float[] link : chute) {
                cube(STEEL, link[0] - 0.5F, link[1], -2, 1.1F, 0.9F, 2.4F, pose, buffers, light, overlay);
                cube(BRASS, link[0] - 0.2F, link[1] + 0.9F, -1.8F, 0.5F, 0.4F, 2, pose, buffers, light, overlay);
            }
        }
        cube(STEEL, -2.4F, -2.4F, 3, 4.8F, 4.8F, 1.2F, pose, buffers, light, overlay);

        boolean flash = turret.isFiring() && turret.getLevel() != null && turret.getLevel().getGameTime() % 2 == 0;
        float extend = bounce(deploy, 0.6F, 0.78F);
        float testSpin = ease(deploy, 0.76F, 1F) * 720F; // barrel check
        pose.pushPose();
        pose.translate(0, 0, -(1F - extend) * 10F / 16F); // barrels slide out of the receiver
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, turret.oldSpin, turret.spin) + testSpin));
        cube(DARK, -0.7F, -0.7F, 4, 1.4F, 1.4F, 11, pose, buffers, light, overlay);
        for (int i = 0; i < 6; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(i * 60F));
            cube(BARREL, -0.55F, 1.25F, 4.2F, 1.1F, 1.1F, 13, pose, buffers, light, overlay);
            cube(DARK, -0.7F, 1.1F, 17.2F, 1.4F, 1.4F, 1, pose, buffers, light, overlay);
            for (float z : new float[]{5, 10.5F, 15.5F}) {
                cube(STEEL, -1.3F, 0.7F, z, 2.6F, 2.1F, 0.8F, pose, buffers, light, overlay);
            }
            pose.popPose();
        }
        pose.popPose();

        if (flash) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees((turret.getLevel().getGameTime() % 360) * 73F));
            cube(MUZZLE_FLASH, -5, 0, 16, 10, 0.02F, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(MUZZLE_FLASH, 0, -5, 16, 0.02F, 10, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(MUZZLE_FLASH, -4, -4, 18.6F, 8, 8, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
    }

    private void renderLauncher(float deploy, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        // Sensor head rises out of the mount
        float head = (1F - ease(deploy, 0.3F, 0.46F)) * -4F;
        cube(BODY, -1.7F, -2 + head, -3, 3.4F, 4, 6, pose, buffers, light, overlay);
        cube(DARK, -1.3F, -1.3F + head, 3, 2.6F, 2.6F, 0.8F, pose, buffers, light, overlay);
        if (deploy > 0.9F) {
            cube(LENS, -0.8F, -0.8F, 3.8F, 1.6F, 1.6F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        }
        if (deploy <= 0.4F) return;

        // Pods start upright against the head, slide apart, then tip down level
        float apart = ease(deploy, 0.46F, 0.62F);
        float tip = bounce(deploy, 0.62F, 0.8F);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(-side * (1F - apart) * 3F / 16F, 0, 0);
            pose.translate(side * 6.2F / 16F, 0, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-90F * (1F - tip)));
            float x = -3.2F;
            cube(ARMOR, x, -3.2F, -6, 6.4F, 6.4F, 13, pose, buffers, light, overlay);
            cube(STEEL, x - 0.2F, -3.4F, 6, 6.8F, 6.8F, 1.2F, pose, buffers, light, overlay);
            cube(DARK, x - 0.2F, -3.4F, -6.6F, 6.8F, 6.8F, 0.8F, pose, buffers, light, overlay);
            cube(AMMO_BOX, x + 1.2F, 3.2F, -4, 4, 0.5F, 7, pose, buffers, light, overlay);
            for (int col = 0; col < 2; col++) {
                for (int row = 0; row < 2; row++) {
                    float tx = x + 0.5F + col * 2.9F, ty = -2.7F + row * 2.9F;
                    cube(DARK, tx, ty, 7.2F, 2.5F, 2.5F, 0.3F, pose, buffers, light, overlay);
                    // Rockets load into the tubes one column at a time
                    if (deploy > 0.78F + col * 0.05F + row * 0.025F) {
                        cube(WARHEAD, tx + 0.6F, ty + 0.6F, 7.5F, 1.3F, 1.3F, 0.9F, pose, buffers, light, overlay);
                    }
                }
            }
            pose.popPose();
        }
    }

    /** A crate that drops in, opens its lid, then folds its walls flat to make the base. */
    private void renderTeslaBox(float deploy, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float drop = (1F - bounce(deploy, 0F, 0.12F)) * 14F;
        float lid = ease(deploy, 0.18F, 0.34F) * 125F;
        float walls = bounce(deploy, 0.76F, 0.94F) * 90F;

        pose.pushPose();
        pose.translate(0.5, drop / 16F, 0.5);
        cube(BODY, -7, 0, -7, 14, 3, 14, pose, buffers, light, overlay);
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 90F));
            // Each wall hinges at its bottom edge
            pose.translate(0, 2F / 16F, 7F / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(walls));
            cube(ARMOR, -7 + 0.02F * i, 0, -1, 14, 10, 1, pose, buffers, light, overlay);
            cube(STEEL, -5, 3, -0.02F, 10, 1.5F, 0.3F, pose, buffers, light, overlay);
            cube(LENS, -0.8F, 6.5F, 0, 1.6F, 1.6F, 0.4F, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
        // Two lid flaps swing open, then travel down with the walls
        if (walls < 5F) {
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * 7F / 16F, 12F / 16F, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-side * lid));
                cube(STEEL, side < 0 ? 0 : -7, 0, -7, 7, 1, 14, pose, buffers, light, overlay);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** A large box split into 16 pixel pieces, so the texture is not stretched. */
    private void bulk(ResourceLocation texture, float x, float y, float z, float w, float h, float d,
                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        for (float i = 0; i < w; i += 16) {
            for (float j = 0; j < h; j += 16) {
                for (float k = 0; k < d; k += 16) {
                    cube(texture, x + i, y + j, z + k, Math.min(16, w - i), Math.min(16, h - j),
                            Math.min(16, d - k), pose, buffers, light, overlay);
                }
            }
        }
    }

    /** Goliath: a thick armoured fortress on a solid 3 by 3 pedestal. Units are pixels. */
    private void renderGoliath(TurretBlockEntity turret, float partial, float deploy, float yaw, float pitch,
                               PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float spread = bounce(deploy, 0F, 0.14F);
        float column = ease(deploy, 0.1F, 0.28F);
        float hull = bounce(deploy, 0.24F, 0.44F);
        float guns = bounce(deploy, 0.44F, 0.62F);
        float barrels = ease(deploy, 0.62F, 0.76F);

        // Deck and pedestal fill the whole footprint and never turn
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(turret.facing()));
        bulk(CAMO, -23, 0, -23, 46, 6, 46, pose, buffers, light, overlay);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                float cx = x * (13 + 8 * spread), cz = z * (13 + 8 * spread);
                cube(STEEL, cx - 5, 0, cz - 5, 10, 10, 10, pose, buffers, light, overlay);
                cube(DARK, cx - 3, 10, cz - 3, 6, 1.5F, 6, pose, buffers, light, overlay);
                cube(LENS, cx - 1, 11.5F, cz - 1, 2, 1.5F, 2, pose, buffers, FULL_BRIGHT, overlay);
            }
        }
        bulk(BODY, -16, 6, -16, 32, 4 + 4 * column, 32, pose, buffers, light, overlay);
        pose.popPose();

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        // Wide turret ring that lifts the hull. It reaches from the pedestal up into the hull.
        float lift = 10 + 8 * column;
        disc(DARK, 12, 8, lift - 6, pose, buffers, light, overlay);
        pose.translate(0, (32F - (1F - hull) * 8F) / 16F, 0); // weapon pivot, 2 blocks up

        // Main hull: thick slab with stepped armour front and back
        bulk(ARMOR, -13, -14, -15, 26, 22, 28, pose, buffers, light, overlay);
        bulk(BODY, -11, -12, 13, 22, 16, 4, pose, buffers, light, overlay);
        bulk(STEEL, -9, -10, 17, 18, 9, 2, pose, buffers, light, overlay);
        bulk(BODY, -10, 8, -12, 20, 4, 20, pose, buffers, light, overlay);
        cube(DARK, -7, 0, 17, 14, 3, 1, pose, buffers, light, overlay);
        cube(LENS, -5.5F, 0.5F, 18, 2, 2, 0.5F, pose, buffers, FULL_BRIGHT, overlay);
        cube(LENS, 3.5F, 0.5F, 18, 2, 2, 0.5F, pose, buffers, FULL_BRIGHT, overlay);
        // Engine block and vents at the rear
        bulk(BODY, -10, -10, -22, 20, 14, 7, pose, buffers, light, overlay);
        for (int i = 0; i < 4; i++) {
            cube(DARK, -8, -8 + i * 3, -22.5F, 16, 1.2F, 0.6F, pose, buffers, light, overlay);
        }
        // Ammo drums drop in on top of the engine
        if (deploy > 0.7F) {
            float drop = (1F - bounce(deploy, 0.7F, 0.84F)) * 16F;
            for (int side = -1; side <= 1; side += 2) {
                cube(AMMO_BOX, side * 6 - 4, 4 + drop, -21, 8, 8, 8, pose, buffers, light, overlay);
            }
        }
        // Commander hatch and radar
        cube(STEEL, -5, 12, -8, 10, 2, 10, pose, buffers, light, overlay);
        if (deploy > 0.78F && turret.getLevel() != null) {
            float up = bounce(deploy, 0.78F, 0.92F);
            pose.pushPose();
            pose.translate(0, 14F / 16F, -3F / 16F);
            cube(DARK, -1, 0, -1, 2, 5 * up + 0.1F, 2, pose, buffers, light, overlay);
            pose.mulPose(Axis.YP.rotationDegrees(((turret.getLevel().getGameTime() % 90) + partial) * 4F));
            cube(STEEL, -7, 5 * up, -0.75F, 14, 4, 1.5F, pose, buffers, light, overlay);
            cube(LENS, -1, 5 * up + 4, -1, 2, 2, 2, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }

        // One heavy rotary cannon on each side. Only these tilt up and down.
        if (deploy > 0.42F) {
            float spin = Mth.lerp(partial, turret.oldSpin, turret.spin) + ease(deploy, 0.84F, 1F) * 720F;
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * (9F + 10F * guns) / 16F, 0, 0);
                pose.mulPose(Axis.XP.rotationDegrees(-Mth.clamp(pitch, -30F, 45F)));
                bulk(BODY, -5.5F, -7, -13, 11, 13, 26, pose, buffers, light, overlay);
                cube(STEEL, -4.5F, 6, -9, 9, 2, 16, pose, buffers, light, overlay);
                cube(DARK, -6, -2, -10, 12, 3, 18, pose, buffers, light, overlay);
                cube(STEEL, -5, -5, 13, 10, 10, 3, pose, buffers, light, overlay);

                pose.translate(0, 0, -(1F - barrels) * 20F / 16F); // barrels slide out
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(side * spin));
                cube(DARK, -1.5F, -1.5F, 16, 3, 3, 16, pose, buffers, light, overlay);
                for (int i = 0; i < 6; i++) {
                    pose.pushPose();
                    pose.mulPose(Axis.ZP.rotationDegrees(i * 60F));
                    bulk(BARREL, -1.2F, 2, 16, 2.4F, 2.4F, 22, pose, buffers, light, overlay);
                    cube(STEEL, -2.4F, 1.4F, 24, 4.8F, 3.6F, 1.6F, pose, buffers, light, overlay);
                    cube(STEEL, -2.4F, 1.4F, 34, 4.8F, 3.6F, 1.6F, pose, buffers, light, overlay);
                    pose.popPose();
                }
                pose.popPose();
                if (turret.isFiring() && turret.getLevel() != null) {
                    renderGatlingFire(turret.getLevel().getGameTime() * 31 + side, partial, pose, buffers, overlay);
                }
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** A box plus a copy turned 45 degrees, which reads as round. */
    private void disc(ResourceLocation texture, float half, float y, float height, PoseStack pose,
                      MultiBufferSource buffers, int light, int overlay) {
        cube(texture, -half, y, -half, half * 2, height, half * 2, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        cube(texture, -half, y + 0.02F, -half, half * 2, height - 0.04F, half * 2, pose, buffers, light, overlay);
        pose.popPose();
    }

    private void renderTesla(TurretBlockEntity turret, float partial, float deploy, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        if (deploy < 0.2F) return; // still closed inside the crate
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        float grow = ease(deploy, 0.32F, 0.72F);
        disc(CERAMIC, 1.5F, 3, 3 + 14 * grow, pose, buffers, light, overlay);

        // Windings start stacked at the bottom and telescope apart
        for (int i = 0; i < 5; i++) {
            float folded = 3 + i * 1.15F, open = 10.6F + i * 2F;
            disc(COPPER, 3.4F - i * 0.25F, Mth.lerp(bounce(deploy, 0.34F + i * 0.03F, 0.66F + i * 0.04F), folded, open),
                    1.1F, pose, buffers, light, overlay);
        }
        // Side rods slide up
        float rods = ease(deploy, 0.55F, 0.75F);
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 90F + 45F));
            cube(STEEL, -0.4F, 3, 6, 0.8F, 1 + 11 * rods, 0.8F, pose, buffers, light, overlay);
            cube(COPPER, -0.8F, 4 + 11 * rods, 5.6F, 1.6F, 1.6F, 1.6F, pose, buffers, light, overlay);
            pose.popPose();
        }
        // The orb rides up on the core
        float orb = Mth.lerp(bounce(deploy, 0.36F, 0.76F), 9F, 22F);
        disc(COPPER, 3.6F, orb, 2, pose, buffers, light, overlay);
        disc(STEEL, 2.6F, orb - 1.2F, 4.4F, pose, buffers, light, overlay);
        disc(COPPER, 1.6F, orb + 3.2F, 0.8F, pose, buffers, light, overlay);
        pose.popPose();

        // Idle crackle, heavier while charging
        boolean charging = turret.getTargetEntity() != null;
        if (deploy < 0.8F || turret.getLevel() == null) return;
        long time = turret.getLevel().getGameTime();
        boolean setup = deploy < 1F;
        if (!setup && !charging && (time / 4) % 7 != 0) return;
        RandomSource random = RandomSource.create(time / 2 * 341L + turret.getBlockPos().asLong());
        Vec3 top = new Vec3(0.5, 1.45, 0.5);
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < (charging || setup ? 5 : 1); i++) {
            Vec3 end = top.add(randomDirection(random).scale(0.45 + random.nextDouble() * 0.3));
            bolt(glow, pose, top, end, random, 0.6F);
        }
    }

    /** A jagged glowing line from one point to another. */
    private void bolt(VertexConsumer glow, PoseStack pose, Vec3 from, Vec3 to, RandomSource random, float width) {
        int steps = Math.max(3, (int) (from.distanceTo(to) * 4));
        double jitter = Math.min(0.28, from.distanceTo(to) * 0.12);
        Vec3 last = from;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, i / (double) steps);
            if (i < steps) point = point.add(randomDirection(random).scale(random.nextDouble() * jitter));
            Vec3 d = point.subtract(last);
            float length = (float) d.length() * 16F;
            pose.pushPose();
            pose.translate(last.x, last.y, last.z);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            glowBox(glow, pose.last(), 0.22F * width, 0, length, 235, 250, 255, 255);
            glowBox(glow, pose.last(), 0.8F * width, 0, length, 80, 160, 255, 90);
            pose.popPose();
            last = point;
        }
    }

    private void renderArcs(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                            MultiBufferSource buffers) {
        for (TurretBlockEntity.Arc arc : turret.arcs) {
            RandomSource random = RandomSource.create(arc.seed + arc.age / 2); // reshapes as it fades
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            float width = 1.3F * (1F - (arc.age + partial) / (TurretBlockEntity.Arc.LIFETIME + 1F));
            for (int i = 1; i < arc.points.size(); i++) {
                Vec3 from = arc.points.get(i - 1).subtract(pivot), to = arc.points.get(i).subtract(pivot);
                bolt(glow, pose, from, to, random, width);
                bolt(glow, pose, from, to, random, width * 0.5F);
            }
        }
    }

    private void renderCasings(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                               int light, int overlay) {
        for (TurretBlockEntity.Casing c : turret.casings) {
            Vec3 at = c.oldPos.lerp(c.pos, partial);
            float spin = Mth.lerp(partial, c.oldSpin, c.spin);
            float size = c.age > 70 ? Math.max(0.05F, (80 - c.age) / 10F) : 1F; // shrink away at the end
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotationDegrees(spin * 0.7F));
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            pose.scale(size, size, size);
            cube(BRASS, -0.4F, -0.4F, -1, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    private void renderTracers(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                               int overlay) {
        for (TurretBlockEntity.Tracer t : turret.tracers) {
            double head = t.start + Mth.lerp(partial, t.oldTravelled, t.travelled);
            if (head >= t.length) continue;
            Vec3 d = t.direction;
            pose.pushPose();
            pose.translate(t.offset.x, t.offset.y, t.offset.z);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            float z = (float) head * 16F;
            cube(TRACER, -0.22F, -0.22F, z, 0.44F, 0.44F, 5, pose, buffers, FULL_BRIGHT, overlay);
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            glowBox(glow, pose.last(), 0.5F, z - 0.5F, 6, 255, 190, 40, 140);
            glowBox(glow, pose.last(), 1.0F, z - 1, 7, 255, 110, 10, 50);
            pose.popPose();
        }
    }

    private void renderRockets(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                               MultiBufferSource buffers, int overlay) {
        for (TurretBlockEntity.Rocket r : turret.rockets) {
            Vec3 at = r.oldPos.lerp(r.pos, partial);
            Vec3 d = r.velocity;
            int light = LevelRenderer.getLightColor(turret.getLevel(), net.minecraft.core.BlockPos.containing(at));
            pose.pushPose();
            pose.translate(at.x - pivot.x, at.y - pivot.y, at.z - pivot.z);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            cube(ARMOR, -1.2F, -1.2F, -5, 2.4F, 2.4F, 8, pose, buffers, light, overlay);
            cube(WARHEAD, -1, -1, 3, 2, 2, 2, pose, buffers, light, overlay);
            cube(WARHEAD, -0.5F, -0.5F, 5, 1, 1, 1.2F, pose, buffers, light, overlay);
            cube(STEEL, -2.6F, -0.2F, -5, 5.2F, 0.4F, 2.2F, pose, buffers, light, overlay);
            cube(STEEL, -0.2F, -2.6F, -5, 0.4F, 5.2F, 2.2F, pose, buffers, light, overlay);
            cube(TRACER, -0.8F, -0.8F, -6, 1.6F, 1.6F, 1, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
    }

    /** Blocky explosion: square fire, smoke, shockwave and debris, all made of little cubes. */
    private void renderBlasts(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                              MultiBufferSource buffers, int overlay) {
        for (TurretBlockEntity.Blast blast : turret.blasts) {
            float age = blast.age + partial;
            RandomSource random = RandomSource.create(blast.seed); // same pieces every frame
            pose.pushPose();
            pose.translate(blast.pos.x - pivot.x, blast.pos.y - pivot.y, blast.pos.z - pivot.z);

            // White flash
            if (age < 3F) {
                voxel(0, 0, 0, 30 - age * 6, 0xFFFFFFE8, FULL_BRIGHT, pose, buffers, overlay);
            }
            // Fireball: white, then yellow, orange and red as it cools
            for (int i = 0; i < 48; i++) {
                Vec3 d = randomDirection(random);
                double reach = 0.5 + random.nextDouble() * 1.8;
                float size = 4 + random.nextInt(5);
                float life = 9 + random.nextInt(9);
                if (age >= life) continue;
                float t = age / life;
                double grow = reach * (1 - (1 - t) * (1 - t) * (1 - t));
                float heat = t + (float) reach * 0.12F;
                int color = heat < 0.25F ? 0xFFFFFFD0 : heat < 0.5F ? 0xFFFFD83C
                        : heat < 0.75F ? 0xFFFF8214 : 0xFFC83210;
                voxel(d.x * grow, d.y * grow, d.z * grow, size * (1 - t * t), color, FULL_BRIGHT,
                        pose, buffers, overlay);
            }
            // Smoke blocks that drift up and shrink away
            for (int i = 0; i < 34; i++) {
                Vec3 d = randomDirection(random);
                double reach = 0.6 + random.nextDouble() * 1.4;
                float size = 3 + random.nextInt(5);
                float start = 3 + random.nextInt(6), end = 22 + random.nextInt(12);
                int shade = 45 + random.nextInt(4) * 28;
                if (age < start || age >= end) continue;
                float t = (age - start) / (end - start);
                double grow = reach * (1 - (1 - t) * (1 - t));
                voxel(d.x * grow, d.y * grow * 0.7 + t * t * 1.6, d.z * grow,
                        size * Math.min(1F, (1 - t) * 1.8F), 0xFF000000 | shade * 0x010101, 0xC000C0,
                        pose, buffers, overlay);
            }
            // Square shockwave ring racing outward
            if (age < 10F) {
                double radius = 0.5 + age * 0.38;
                for (int i = 0; i < 40; i++) {
                    float a = i * (float) (Math.PI * 2) / 40;
                    voxel(Mth.cos(a) * radius, -0.2, Mth.sin(a) * radius, 3.5F * (1 - age / 10F),
                            i % 2 == 0 ? 0xFFFFFFFF : 0xFFFFC060, FULL_BRIGHT, pose, buffers, overlay);
                }
            }
            // Flying embers and rubble, pulled down by gravity
            for (int i = 0; i < 30; i++) {
                Vec3 d = randomDirection(random);
                double speed = 0.16 + random.nextDouble() * 0.24;
                boolean ember = i % 2 == 0;
                if (age >= (ember ? 18 : 26)) continue;
                double x = d.x * speed * age, z = d.z * speed * age;
                double y = (Math.abs(d.y) * speed + 0.15) * age - 0.02 * age * age;
                voxel(x, y, z, ember ? 1.6F : 2.6F, ember ? 0xFFFFAA28 : 0xFF4A3426,
                        ember ? FULL_BRIGHT : 0xC000C0, pose, buffers, overlay);
            }
            pose.popPose();
        }
    }

    /** One coloured cube. Position is in blocks (snapped to the pixel grid), size in pixels. */
    void voxel(double x, double y, double z, float size, int argb, int light, PoseStack pose,
                       MultiBufferSource buffers, int overlay) {
        if (size < 0.3F) return;
        pose.pushPose();
        pose.translate(Math.round(x * 16) / 16.0, Math.round(y * 16) / 16.0, Math.round(z * 16) / 16.0);
        tint = argb;
        cube(PIXEL, -size / 2, -size / 2, -size / 2, size, size, size, pose, buffers, light, overlay);
        tint = -1;
        pose.popPose();
    }

    static Vec3 randomDirection(RandomSource random) {
        return new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.3, random.nextDouble() - 0.5).normalize();
    }

    /** An additive box, so overlapping layers brighten like a glow. */
    void glowBox(VertexConsumer out, PoseStack.Pose p, float half, float z, float length,
                         int r, int g, int b, int a) {
        float n = -half / 16F, h = half / 16F, z0 = z / 16F, z1 = (z + length) / 16F;
        float[][] corners = {
                {h, n, z0}, {n, n, z0}, {n, h, z0}, {h, h, z0},
                {n, n, z1}, {h, n, z1}, {h, h, z1}, {n, h, z1},
                {n, n, z0}, {n, n, z1}, {n, h, z1}, {n, h, z0},
                {h, n, z1}, {h, n, z0}, {h, h, z0}, {h, h, z1},
                {n, n, z0}, {h, n, z0}, {h, n, z1}, {n, n, z1},
                {n, h, z1}, {h, h, z1}, {h, h, z0}, {n, h, z0}};
        for (float[] c : corners) {
            out.addVertex(p, c[0], c[1], c[2]).setColor(r, g, b, a);
        }
    }

    /** Draws a textured box. Units are pixels (1/16 block). */
    void cube(ResourceLocation texture, float x, float y, float z, float w, float h, float d,
                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        PoseStack.Pose p = pose.last();
        float x0 = x / 16F, y0 = y / 16F, z0 = z / 16F;
        float x1 = (x + w) / 16F, y1 = (y + h) / 16F, z1 = (z + d) / 16F;

        // Glowing effects stretch the whole texture; solid parts keep Minecraft's pixel size.
        boolean fit = light == FULL_BRIGHT;
        float uw = fit ? 1 : Math.max(1, w) / 16F, uh = fit ? 1 : Math.max(1, h) / 16F;
        float ud = fit ? 1 : Math.max(1, d) / 16F;
        uw = Math.min(1, uw);
        uh = Math.min(1, uh);
        ud = Math.min(1, ud);

        face(out, p, light, overlay, uw, uh, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        face(out, p, light, overlay, uw, uh, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        face(out, p, light, overlay, ud, uh, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        face(out, p, light, overlay, ud, uh, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        face(out, p, light, overlay, uw, ud, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        face(out, p, light, overlay, uw, ud, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
    }

    private void face(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float u, float v,
                      float nx, float ny, float nz,
                      float ax, float ay, float az, float bx, float by, float bz,
                      float cx, float cy, float cz, float dx, float dy, float dz) {
        vertex(out, p, light, overlay, nx, ny, nz, ax, ay, az, 0, v);
        vertex(out, p, light, overlay, nx, ny, nz, bx, by, bz, u, v);
        vertex(out, p, light, overlay, nx, ny, nz, cx, cy, cz, u, 0);
        vertex(out, p, light, overlay, nx, ny, nz, dx, dy, dz, 0, 0);
    }

    private void vertex(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float nx, float ny, float nz,
                        float x, float y, float z, float u, float v) {
        out.addVertex(p, x, y, z).setColor(tint).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(p, nx, ny, nz);
    }

    /** A huge, constantly flickering fireball at the muzzle, like a ship's close-in gun. */
    private void renderGatlingFire(long seed, float partial, PoseStack pose, MultiBufferSource buffers, int overlay) {
        RandomSource random = RandomSource.create(seed + (partial > 0.5F ? 7919 : 0)); // changes 40 times a second
        float length = 0.75F + random.nextFloat() * 0.5F;
        float width = 0.8F + random.nextFloat() * 0.35F;
        pose.pushPose();
        pose.translate(0, 0, 37F / 16F);

        // Long ragged tongue of fire, built from crossed sheets
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(random.nextFloat() * 60F));
        pose.scale(width, width, length);
        for (int i = 0; i < 4; i++) {
            cube(PLUME, -13, 0, -2, 26, 0, 54, pose, buffers, FULL_BRIGHT, overlay);
            pose.mulPose(Axis.ZP.rotationDegrees(45));
        }
        pose.popPose();

        // Spiked star right at the barrels
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(random.nextFloat() * 360F));
        float star = 30F + random.nextFloat() * 12F;
        cube(FLASH_STAR, -star / 2, -star / 2, 2, star, star, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
        pose.mulPose(Axis.ZP.rotationDegrees(34));
        cube(FLASH_STAR, -star / 3, -star / 3, 9, star / 1.5F, star / 1.5F, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
        pose.popPose();

        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        glowBox(glow, pose.last(), 3.5F * width, 0, 14 * length, 255, 235, 170, 150);
        glowBox(glow, pose.last(), 7F * width, -1, 24 * length, 255, 140, 30, 70);
        glowBox(glow, pose.last(), 11F * width, -3, 16 * length, 255, 90, 10, 35);

        // Sparks spat forward
        for (int i = 0; i < 10; i++) {
            double z = (14 + random.nextInt(40)) / 16.0;
            voxel((random.nextFloat() - 0.5) * z * 0.7, (random.nextFloat() - 0.5) * z * 0.7, z,
                    0.7F + random.nextFloat() * 0.9F, 0xFFFFC840, FULL_BRIGHT, pose, buffers, overlay);
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(TurretBlockEntity turret) {
        return new AABB(turret.getBlockPos()).inflate(40.0); // rockets and bullets fly this far
    }

    @Override
    public boolean shouldRenderOffScreen(TurretBlockEntity turret) {
        return true;
    }
}
