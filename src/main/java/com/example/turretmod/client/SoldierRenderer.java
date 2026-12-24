package com.example.turretmod.client;

import com.example.turretmod.Soldier;
import com.example.turretmod.TurretMod;
import com.example.turretmod.UnitType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws every unit from boxes. The soldier faces +z, so its right hand is on the -x side.
 * Units are pixels, with the feet at zero and the top of the head at 32.
 */
public class SoldierRenderer extends EntityRenderer<Soldier> {
    private static final ResourceLocation SKIN = texture("skin");
    private static final ResourceLocation CLOTH = texture("cloth");
    private static final ResourceLocation PANTS = texture("pants");
    private static final ResourceLocation VEST = texture("vest");
    private static final ResourceLocation PLATE = texture("armor");
    private static final ResourceLocation HEAVY = texture("pod_gun");
    private static final ResourceLocation OLIVE = texture("pod_hull");
    private static final ResourceLocation ORANGE = texture("pod_trim");
    private static final ResourceLocation DARK = texture("dark");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation LENS = texture("lens");
    private static final ResourceLocation PLASMA = texture("plasma");
    private static final ResourceLocation SHIELD = texture("shield");
    private static final ResourceLocation GLASS = texture("window");
    private static final ResourceLocation STAR = texture("flash_star");
    private static final ResourceLocation WARHEAD = texture("warhead");
    private static final int FULL_BRIGHT = 0xF000F0;
    private final TurretRenderer draw = new TurretRenderer(null);

    private PoseStack pose;
    private MultiBufferSource buffers;
    private int light, overlay;

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public SoldierRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.45F;
    }

    @Override
    public ResourceLocation getTextureLocation(Soldier soldier) {
        return CLOTH;
    }

    private void box(ResourceLocation texture, float x, float y, float z, float w, float h, float d) {
        draw.cube(texture, x, y, z, w, h, d, pose, buffers, light, overlay);
    }

    private void glow(ResourceLocation texture, float x, float y, float z, float w, float h, float d) {
        draw.cube(texture, x, y, z, w, h, d, pose, buffers, FULL_BRIGHT, overlay);
    }

    /** Moves the origin to a joint, in pixels. */
    private void joint(float x, float y, float z) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
    }

    private void turnX(float degrees) { pose.mulPose(Axis.XP.rotationDegrees(degrees)); }
    private void turnY(float degrees) { pose.mulPose(Axis.YP.rotationDegrees(degrees)); }
    private void turnZ(float degrees) { pose.mulPose(Axis.ZP.rotationDegrees(degrees)); }

    @Override
    public void render(Soldier soldier, float entityYaw, float partial, PoseStack stack, MultiBufferSource source,
                       int packedLight) {
        pose = stack;
        buffers = source;
        light = packedLight;
        overlay = LivingEntityRenderer.getOverlayCoords(soldier, 0F);

        UnitType unit = soldier.unit();
        int rank = soldier.rank();
        float bodyYaw = Mth.rotLerp(partial, soldier.yBodyRotO, soldier.yBodyRot);
        float headYaw = Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial, soldier.yHeadRotO, soldier.yHeadRot) - bodyYaw), -60F, 60F);
        float headPitch = Mth.lerp(partial, soldier.xRotO, soldier.getXRot());
        float aim = Mth.lerp(partial, soldier.oldAim, soldier.aim);
        float time = soldier.tickCount + partial;
        float walk = soldier.walkAnimation.position(partial);
        float stride = Math.min(1F, soldier.walkAnimation.speed(partial));
        float swing = Mth.cos(walk * 0.6662F) * 45F * stride;
        float breathe = Mth.sin(time * 0.09F) * 0.25F;
        float recoil = soldier.recoil > 0 ? (soldier.recoil - partial) / 4F : 0F;
        float bash = soldier.bashTime > 0 ? Mth.sin((1F - (soldier.bashTime - partial) / 8F) * (float) Math.PI) : 0F;
        float reload = soldier.reloadTime > 0
                ? Mth.clamp((soldier.reloadTime + partial) / soldier.reloadLength(), 0F, 1F) : -1F;
        // Smoothly in and out of the reload pose
        float tuck = reload < 0 ? 0F : Mth.clamp(Math.min(reload * 6F, (1F - reload) * 6F), 0F, 1F);

        pose.pushPose();
        turnY(-bodyYaw);
        if (soldier.deathTime > 0) { // topple over backwards
            float fall = Math.min(1F, Mth.sqrt((soldier.deathTime + partial - 1F) / 20F * 1.6F));
            turnX(-90F * fall);
        }
        float scale = unit == UnitType.RIOTER ? 0.99F : 0.94F;
        pose.scale(scale, scale, scale);

        legs(unit, rank, swing);

        // Upper body bobs with the stride and leans into shots and bashes
        joint(0, 12 + Math.abs(Mth.sin(walk * 0.6662F)) * 0.8F * stride, 0);
        turnX(bash * 18F - recoil * 4F + aim * 3F);
        joint(0, -12, 0);
        torso(unit, rank, time);
        head(unit, rank, headYaw, headPitch * (1F - tuck), breathe);

        // Where the weapon points: low when idle, along the line of sight when aiming
        float angle = Mth.lerp(aim, 38F, headPitch) - recoil * 9F + tuck * 28F;
        switch (unit) {
            case SCOUT -> {
                if (rank >= 2) rifle(rank, angle, recoil, reload, tuck, breathe);
                else pistol(angle, recoil, reload, tuck, swing, aim, breathe);
            }
            case RIOTER -> riot(angle, recoil, reload, tuck, bash, breathe);
            case TROOPER -> launcher(soldier, angle, recoil, reload, tuck, aim, breathe);
            case RAIL -> railgun(angle, recoil, reload, tuck, time, breathe);
            case FLAME -> flamer(soldier, angle, reload, tuck, time, breathe);
        }
        pose.popPose();
        pose.popPose();
        pose.popPose();

        if (soldier.getHealth() < soldier.getMaxHealth() && soldier.isAlive()) healthBar(soldier);
        super.render(soldier, entityYaw, partial, stack, source, packedLight);
    }

    private void legs(UnitType unit, int rank, float swing) {
        boolean armored = unit != UnitType.SCOUT || rank >= 3;
        for (int side = -1; side <= 1; side += 2) {
            joint(side * 2F, 12, 0);
            turnX(side * swing);
            box(PANTS, -1.9F, -12, -2, 3.8F, 12, 4);
            box(DARK, -2.1F, -12, -2.2F, 4.2F, 3.5F, 4.8F); // boots
            if (armored) {
                box(unit == UnitType.FLAME ? OLIVE : PLATE, -1.6F, -7.5F, 1.8F, 3.2F, 3, 0.8F); // knee pad
                box(VEST, side * 1.6F - 0.6F, -5, -1.2F, 1.2F, 3.5F, 2.4F);
            }
            pose.popPose();
        }
    }

    private void torso(UnitType unit, int rank, float time) {
        box(CLOTH, -4, 12, -2, 8, 12, 4);
        box(DARK, -4.2F, 12, -2.2F, 8.4F, 1.6F, 4.4F); // belt
        ResourceLocation vest = switch (unit) {
            case SCOUT -> rank >= 3 ? PLATE : VEST;
            case TROOPER -> OLIVE;
            case RIOTER -> HEAVY;
            case RAIL -> PLATE;
            case FLAME -> HEAVY;
        };
        box(vest, -4.4F, 15, -2.6F, 8.8F, 8, 5.2F);
        for (int i = -1; i <= 1; i++) box(DARK, i * 2.8F - 1, 15.4F, 2.5F, 2, 3, 1); // pouches

        if (unit == UnitType.SCOUT && rank >= 3 || unit == UnitType.RIOTER || unit == UnitType.RAIL) {
            for (int side = -1; side <= 1; side += 2) {
                box(vest, side * 5F - 2.6F, 22, -2.8F, 5.2F, 2.8F, 5.6F); // shoulder plates
            }
            box(vest, -3, 23.2F, -2.8F, 6, 1.4F, 5.6F); // collar
        }
        if (unit == UnitType.SCOUT) {
            box(VEST, -3, 15, -4.8F, 6, 7, 2.2F); // backpack
            if (rank >= 3) glow(LENS, -3.2F, 20.5F, 2.7F, 1, 1, 0.3F);
        }
        if (unit == UnitType.TROOPER) { // spare rockets on the back
            box(OLIVE, -3.5F, 14, -5.4F, 7, 9, 3);
            for (int i = 0; i < 3; i++) box(WARHEAD, -2.8F + i * 2.2F, 23, -4.6F, 1.4F, 2.4F, 1.4F);
        }
        if (unit == UnitType.RAIL) {
            box(HEAVY, -3, 15, -5.2F, 6, 8, 2.6F);
            float pulse = 0.5F + Mth.sin(time * 0.2F) * 0.3F;
            glow(PLASMA, -1.5F, 17, -5.6F - pulse * 0.3F, 3, 4, 0.4F);
            glow(PLASMA, -1.2F, 17.5F, 2.7F, 2.4F, 2.4F, 0.3F);
        }
        if (unit == UnitType.FLAME) { // twin fuel tanks
            for (int side = -1; side <= 1; side += 2) {
                box(ORANGE, side * 2.2F - 1.8F, 13, -6.4F, 3.6F, 10, 3.8F);
                box(STEEL, side * 2.2F - 1, 23, -5.6F, 2, 1.6F, 2.2F);
            }
            box(DARK, -4, 17, -3.4F, 8, 1.4F, 1);
        }
    }

    private void head(UnitType unit, int rank, float yaw, float pitch, float breathe) {
        joint(0, 24 + breathe * 0.4F, 0);
        turnY(-yaw);
        turnX(pitch);
        box(SKIN, -4, 0, -4, 8, 8, 8);
        for (int side = -1; side <= 1; side += 2) box(DARK, side * 1.8F - 0.6F, 3.6F, 3.95F, 1.2F, 1, 0.15F);

        switch (unit) {
            case SCOUT -> {
                if (rank < 3) { // soft cap, or a helmet once promoted
                    ResourceLocation hat = rank == 2 ? OLIVE : VEST;
                    box(hat, -4.3F, 5.6F, -4.3F, 8.6F, 3, 8.6F);
                    box(hat, -3.5F, 5.6F, 4.2F, 7, 0.8F, 2);
                    if (rank == 2) box(hat, -4.4F, 3, -4.4F, 8.8F, 3, 4);
                } else {
                    box(PLATE, -4.6F, 5, -4.6F, 9.2F, 4, 9.2F);
                    box(PLATE, -4.7F, 1.5F, -4.7F, 9.4F, 4, 5);
                    box(DARK, -4.2F, 0, 2, 8.4F, 2.6F, 2.4F); // face wrap
                    // Night vision goggles with red lenses
                    box(DARK, -3.8F, 3, 4, 7.6F, 2.4F, 0.8F);
                    for (int side = -1; side <= 1; side += 2) {
                        box(HEAVY, side * 1.9F - 1.2F, 2.9F, 4.6F, 2.4F, 2.6F, 2);
                        glow(LENS, side * 1.9F - 0.8F, 3.4F, 6.6F, 1.6F, 1.6F, 0.3F);
                    }
                }
            }
            case TROOPER -> {
                box(OLIVE, -4.5F, 5, -4.5F, 9, 4, 9);
                box(OLIVE, -4.7F, 2, -4.7F, 9.4F, 3.5F, 5);
                box(DARK, -4.6F, 4.8F, 3.4F, 9.2F, 0.9F, 1.4F);
            }
            case RIOTER -> {
                box(HEAVY, -4.8F, 4.5F, -4.8F, 9.6F, 5, 9.6F);
                box(HEAVY, -4.9F, 0.5F, -4.9F, 9.8F, 4.5F, 6);
                box(GLASS, -4.4F, 1.6F, 4.6F, 8.8F, 3.6F, 0.5F); // visor
                box(HEAVY, -4.6F, 5.1F, 4.4F, 9.2F, 1, 1);
            }
            case RAIL -> {
                box(PLATE, -4.6F, -0.4F, -4.6F, 9.2F, 9.2F, 9.2F);
                glow(PLASMA, -3.6F, 3.2F, 4.6F, 7.2F, 1.4F, 0.3F);
                box(HEAVY, -1, 8.6F, -4, 2, 1.4F, 7);
            }
            case FLAME -> {
                box(OLIVE, -4.5F, 3.5F, -4.5F, 9, 5.5F, 9);
                box(DARK, -3.6F, 0, 3.6F, 7.2F, 3.4F, 1.4F); // gas mask
                box(STEEL, -1.4F, 0.2F, 5, 2.8F, 2.4F, 1.4F);
                for (int side = -1; side <= 1; side += 2) {
                    glow(ORANGE, side * 2F - 1.1F, 3.6F, 4.5F, 2.2F, 1.8F, 0.4F);
                }
            }
        }
        pose.popPose();
    }

    /** An arm hanging from the shoulder, swung forward by "raise" degrees and inward by "inward". */
    private void arm(int side, float raise, float inward, float breathe, ResourceLocation sleeve) {
        joint(side * 6F, 22 + breathe * 0.3F, 0);
        turnY(-side * inward);
        turnX(-raise);
        box(sleeve, -1.9F, -6, -1.9F, 3.8F, 8, 3.8F);
        box(DARK, -1.8F, -8.4F, -1.8F, 3.6F, 2.6F, 3.6F); // glove
        box(SKIN, -1.7F, -10, -1.7F, 3.4F, 1.6F, 3.4F);
        pose.popPose();
    }

    private void muzzleFlash(float z, float size, float recoil) {
        if (recoil > 0.45F) glow(STAR, -size / 2, -size / 2, z, size, size, 0);
    }

    private void pistol(float angle, float recoil, float reload, float tuck, float swing, float aim, float breathe) {
        arm(-1, 90F - angle, 14F * aim, breathe, CLOTH);
        // The off hand swings freely until it is needed for a reload
        float off = reload >= 0 ? 55F + Mth.sin(reload * (float) Math.PI * 4F) * 30F : -swing * 0.8F * (1F - aim);
        arm(1, off, reload >= 0 ? 34F : 0F, breathe, CLOTH);
        joint(-6 + 2.2F * aim, 22, 0);
        turnX(angle);
        float z = 9 - recoil * 1.6F;
        box(HEAVY, -0.8F, -0.6F, z, 1.6F, 1.8F, 5);
        box(DARK, -0.7F, -2.8F, z + 0.3F, 1.4F, 2.4F, 1.6F);
        if (reload >= 0 && reload < 0.5F) box(STEEL, -0.6F, -3 - reload * 14, z + 0.4F, 1.2F, 2.2F, 1.2F);
        muzzleFlash(z + 5.4F, 5, recoil);
        pose.popPose();
    }

    private void rifle(int rank, float angle, float recoil, float reload, float tuck, float breathe) {
        ResourceLocation sleeve = rank >= 3 ? PLATE : CLOTH;
        arm(-1, 90F - angle - 18F, 20F, breathe, sleeve);
        float pump = reload >= 0 ? Mth.sin(Math.min(1F, reload * 1.3F) * (float) Math.PI * 2F) * 35F : 0F;
        arm(1, 90F - angle - 4F - pump, 42F, breathe, sleeve);
        joint(-3, 21.5F + breathe * 0.3F, 0);
        turnX(angle);
        float z = 4 - recoil * 1.4F;
        box(rank >= 3 ? DARK : OLIVE, -1, -1.6F, z, 2, 3.2F, 4);  // stock
        box(HEAVY, -1.2F, -1, z + 4, 2.4F, 2.8F, 6);              // receiver
        box(DARK, -0.5F, 0, z + 10, 1, 1, 6);                     // barrel
        box(STEEL, -0.7F, -0.2F, z + 15, 1.4F, 1.4F, 1.4F);
        box(DARK, -0.6F, -3, z + 4.5F, 1.2F, 2, 1.4F);            // grip
        if (reload < 0 || reload > 0.55F) box(DARK, -0.8F, -4, z + 7.4F, 1.6F, 3, 2);
        else if (reload < 0.3F) box(DARK, -0.8F, -4 - reload * 25, z + 7.4F, 1.6F, 3, 2);
        box(HEAVY, -0.5F, 1.8F, z + 5, 1, 1.4F, 3.5F);            // sight
        if (rank >= 3) glow(LENS, -0.3F, 2.2F, z + 4.7F, 0.6F, 0.6F, 0.3F);
        muzzleFlash(z + 17, 7, recoil);
        pose.popPose();
    }

    private void riot(float angle, float recoil, float reload, float tuck, float bash, float breathe) {
        arm(-1, 90F - angle, 4F, breathe, CLOTH);
        joint(-6, 22, 0);
        turnX(angle);
        float z = 9 - recoil * 1.6F;
        box(HEAVY, -0.9F, -0.6F, z, 1.8F, 2, 5.4F);
        box(DARK, -0.7F, -3, z + 0.3F, 1.4F, 2.6F, 1.6F);
        muzzleFlash(z + 5.8F, 5, recoil);
        pose.popPose();

        // Shield arm: the whole shield punches forward on a bash
        arm(1, 65F + bash * 30F, 6F, breathe, HEAVY);
        joint(3.5F, 17 + breathe * 0.3F, 7 + bash * 9F - tuck * 2F);
        turnY(bash * -12F);
        turnX(-bash * 10F);
        box(SHIELD, -6, -13, 0, 12, 22, 1.4F);
        box(GLASS, -4, 4, 1.4F, 8, 3, 0.3F);
        box(STEEL, -6.4F, -13.4F, -0.2F, 0.8F, 22.8F, 1.8F);
        box(STEEL, 5.6F, -13.4F, -0.2F, 0.8F, 22.8F, 1.8F);
        box(ORANGE, -5, -1, 1.4F, 10, 2, 0.3F);
        pose.popPose();
    }

    private void launcher(Soldier soldier, float angle, float recoil, float reload, float tuck, float aim, float breathe) {
        // Carried on the right shoulder; lowered in front to reload
        float tilt = Mth.lerp(aim, -12F, angle - tuck * 28F) + tuck * 40F;
        arm(-1, 115F - tilt * 0.6F - tuck * 45F, 18F, breathe, CLOTH);
        float feed = reload >= 0 ? Mth.sin(reload * (float) Math.PI * 8F) * 35F * tuck : 0F;
        arm(1, 100F - tilt * 0.6F - tuck * 30F + feed, 50F, breathe, CLOTH);

        joint(-5 + tuck * 2, 25.5F - tuck * 5F + breathe * 0.3F, tuck * 3F);
        turnX(tilt);
        float z = -6 - recoil * 2F;
        box(OLIVE, -3.4F, -2, z, 6.8F, 6.8F, 16);
        box(DARK, -3.7F, -2.3F, z + 14.5F, 7.4F, 7.4F, 1.6F);
        box(DARK, -3.7F, -2.3F, z - 0.1F, 7.4F, 7.4F, 1.6F);
        box(ORANGE, -3.5F, -2.1F, z + 6, 7, 7, 1.2F);
        box(HEAVY, 3.4F, 1, z + 9, 1.6F, 2.4F, 3);
        glow(LENS, 3.8F, 1.8F, z + 12, 0.8F, 0.8F, 0.3F);
        // Four tubes, showing warheads for the rockets still loaded
        int loaded = reload >= 0 ? (int) (reload * 4.3F) : 4;
        for (int i = 0; i < 4; i++) {
            float x = i % 2 == 0 ? -2.7F : 0.4F, y = i < 2 ? 1.6F : -1.4F;
            box(DARK, x, y, z + 15.6F, 2.3F, 2.3F, 0.7F);
            if (i < loaded) box(WARHEAD, x + 0.5F, y + 0.5F, z + 16, 1.3F, 1.3F, 0.7F);
        }
        muzzleFlash(z + 17.5F, 11, recoil);
        muzzleFlash(z - 1.5F, 8, recoil); // backblast
        pose.popPose();
    }

    private void railgun(float angle, float recoil, float reload, float tuck, float time, float breathe) {
        arm(-1, 90F - angle - 18F, 20F, breathe, PLATE);
        float load = reload >= 0 ? Mth.sin(Math.min(1F, reload * 1.2F) * (float) Math.PI * 2F) * 35F : 0F;
        arm(1, 90F - angle - 2F - load, 42F, breathe, PLATE);
        joint(-3, 21 + breathe * 0.3F, 0);
        turnX(angle);
        float z = 3 - recoil * 3F;
        box(HEAVY, -1.4F, -1.8F, z, 2.8F, 3.6F, 10);
        box(PLATE, -1.2F, 1, z + 9, 2.4F, 0.9F, 13); // upper rail
        box(PLATE, -1.2F, -1.6F, z + 9, 2.4F, 0.9F, 13);
        // Coils light up again one by one as it reloads
        int lit = reload >= 0 ? (int) (reload * 4F) : 4;
        for (int i = 0; i < 4; i++) {
            float at = z + 10.5F + i * 3F;
            if (i < lit) glow(PLASMA, -0.8F, -0.6F, at, 1.6F, 1.5F, 1.4F);
            else box(DARK, -0.8F, -0.6F, at, 1.6F, 1.5F, 1.4F);
        }
        if (reload < 0 || reload > 0.5F) glow(PLASMA, -1.6F, -3.4F, z + 4, 3.2F, 1.8F, 3);
        if (recoil > 0.3F) {
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            draw.glowBox(out, pose.last(), 2.2F * recoil, z + 22, 5, 90, 220, 255, 170);
            draw.glowBox(out, pose.last(), 4F * recoil, z + 21, 7, 40, 140, 255, 80);
        }
        pose.popPose();
    }

    private void flamer(Soldier soldier, float angle, float reload, float tuck, float time, float breathe) {
        float shake = soldier.spraying() ? Mth.sin(time * 4F) * 1.2F : 0F;
        arm(-1, 55F - angle * 0.6F, 16F, breathe, CLOTH);
        float crank = reload >= 0 ? Mth.sin(reload * (float) Math.PI * 6F) * 28F * tuck : 0F;
        arm(1, 70F - angle * 0.6F + crank, 40F, breathe, CLOTH);
        joint(-3, 17.5F + breathe * 0.3F, 0);
        turnX(angle * (soldier.spraying() ? 1F : 0.8F) + shake);
        box(HEAVY, -1.5F, -1.5F, 4, 3, 3, 8);
        box(ORANGE, -1.8F, -3.8F, 6, 3.6F, 2.4F, 5);   // canister
        box(STEEL, -0.8F, -0.8F, 12, 1.6F, 1.6F, 6);   // nozzle pipe
        box(DARK, -1.2F, -1.2F, 17.6F, 2.4F, 2.4F, 2);
        glow(ORANGE, -0.4F, -2.2F, 18.4F, 0.8F, 0.8F, 1.2F); // pilot light
        box(DARK, -0.4F, -0.4F, -4, 0.8F, 0.8F, 8);    // hose
        if (soldier.spraying()) {
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            float flicker = 1F + Mth.sin(time * 9F) * 0.25F;
            draw.glowBox(out, pose.last(), 1.3F * flicker, 19.6F, 12, 255, 235, 150, 200);
            draw.glowBox(out, pose.last(), 2.8F * flicker, 21, 22, 255, 130, 20, 110);
            draw.glowBox(out, pose.last(), 4.8F * flicker, 30, 22, 255, 70, 10, 55);
        }
        pose.popPose();
    }

    private void healthBar(Soldier soldier) {
        pose.pushPose();
        pose.translate(0, soldier.getBbHeight() + 0.35F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        float part = Mth.clamp(soldier.getHealth() / soldier.getMaxHealth(), 0F, 1F);
        draw.cube(DARK, -6.5F, -0.3F, -0.2F, 13, 2, 0.1F, pose, buffers, FULL_BRIGHT, overlay);
        draw.cube(part > 0.35F ? GLASS : LENS, -6, 0, 0, 12 * part, 1.4F, 0.2F, pose, buffers, FULL_BRIGHT, overlay);
        pose.popPose();
    }
}
