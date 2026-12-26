package com.example.turretmod.client;

import com.example.turretmod.Soldier;
import com.example.turretmod.UnitType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Poses the generated unit models. The soldier faces +z, so its right hand is on the -x side.
 * Units are model pixels. Weapons are placed first and both arms then reach for them (two bone IK),
 * so hands stay on grips and handles in every pose.
 */
public class SoldierRenderer extends EntityRenderer<Soldier> {
    private static final int RIGHT = -1, LEFT = 1;
    private static final float UPPER = 5F, LOWER = 5.9F;
    private static final int FULL_BRIGHT = 0xF000F0;

    private PoseStack pose;
    private MultiBufferSource buffers;
    private int light, overlay;
    private String skin;

    public SoldierRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.5F;
    }

    @Override
    public ResourceLocation getTextureLocation(Soldier soldier) {
        return UnitModels.ATLAS;
    }

    @Override
    public boolean shouldRender(Soldier soldier, Frustum frustum, double x, double y, double z) {
        // Flames reach well past the hitbox, so keep drawing them when the body is off screen.
        return super.shouldRender(soldier, frustum, x, y, z)
                || soldier.sprayTicks > 0 && soldier.distanceToSqr(x, y, z) < 32 * 32;
    }

    // ---------------- small vector helpers ----------------

    private record V(float x, float y, float z) {
        V add(V o) { return new V(x + o.x, y + o.y, z + o.z); }
        V sub(V o) { return new V(x - o.x, y - o.y, z - o.z); }
        V mul(float s) { return new V(x * s, y * s, z * s); }
        float dot(V o) { return x * o.x + y * o.y + z * o.z; }
        float length() { return Mth.sqrt(dot(this)); }
        V unit() { float l = length(); return l < 1.0E-4F ? new V(0, -1, 0) : mul(1F / l); }
        V cross(V o) { return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x); }
        V lerp(V o, float t) { return add(o.sub(this).mul(t)); }
        V rotX(float deg) {
            float c = Mth.cos(deg * Mth.DEG_TO_RAD), s = Mth.sin(deg * Mth.DEG_TO_RAD);
            return new V(x, y * c - z * s, y * s + z * c);
        }
        V rotY(float deg) {
            float c = Mth.cos(deg * Mth.DEG_TO_RAD), s = Mth.sin(deg * Mth.DEG_TO_RAD);
            return new V(x * c + z * s, y, -x * s + z * c);
        }
        V rotZ(float deg) {
            float c = Mth.cos(deg * Mth.DEG_TO_RAD), s = Mth.sin(deg * Mth.DEG_TO_RAD);
            return new V(x * c - y * s, x * s + y * c, z);
        }
    }

    /** Where a weapon sits. Positive pitch tips the muzzle down, positive yaw turns it towards the left hand. */
    private record Held(V at, float pitch, float yaw, float roll) {
        V point(float x, float y, float z) {
            return new V(x, y, z).rotZ(roll).rotX(pitch).rotY(yaw).add(at);
        }
    }

    /** Everything that decides the stance for one frame. */
    private static final class Pose {
        float hipY, hipZ, lean, twist, roll, stepF, stepB, headTurn, headNod;
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0F, 1F);
        return t * t * (3F - 2F * t);
    }

    /** 0 before a, rising to 1 at b. */
    private static float ramp(float t, float a, float b) {
        return smooth((t - a) / (b - a));
    }

    private void part(String name) {
        UnitModels.draw(name, pose, buffers, light, overlay);
    }

    /** Body parts may differ left and right. */
    private void limb(String name, int side) {
        String sided = skin + "_" + name + (side == LEFT ? "_l" : "_r");
        part(UnitModels.has(sided) ? sided : skin + "_" + name);
    }

    private void joint(V at) {
        pose.pushPose();
        pose.translate(at.x / 16F, at.y / 16F, at.z / 16F);
    }

    private void turnX(float degrees) { pose.mulPose(Axis.XP.rotationDegrees(degrees)); }
    private void turnY(float degrees) { pose.mulPose(Axis.YP.rotationDegrees(degrees)); }
    private void turnZ(float degrees) { pose.mulPose(Axis.ZP.rotationDegrees(degrees)); }

    private void hold(Held held) {
        joint(held.at);
        turnY(held.yaw);
        turnX(held.pitch);
        turnZ(held.roll);
    }

    // ---------------- the frame ----------------

    @Override
    public void render(Soldier soldier, float entityYaw, float partial, PoseStack stack, MultiBufferSource source,
                       int packedLight) {
        pose = stack;
        buffers = source;
        light = packedLight;
        overlay = LivingEntityRenderer.getOverlayCoords(soldier, 0F);

        UnitType unit = soldier.unit();
        int rank = soldier.rank();
        skin = switch (unit) {
            case SCOUT -> rank >= 3 ? "scout3" : rank == 2 ? "scout2" : "scout1";
            case TROOPER -> "trooper";
            case RIOTER -> "rioter";
            case RAIL -> "rail";
            case FLAME -> "flame";
            case JET -> "jet";
        };
        float bodyYaw = Mth.rotLerp(partial, soldier.yBodyRotO, soldier.yBodyRot);
        float headYaw = Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial, soldier.yHeadRotO, soldier.yHeadRot) - bodyYaw), -55F, 55F);
        float headPitch = Mth.clamp(Mth.lerp(partial, soldier.xRotO, soldier.getXRot()), -45F, 45F);
        float aim = smooth(Mth.lerp(partial, soldier.oldAim, soldier.aim));
        float time = soldier.tickCount + partial + (soldier.getId() % 17) * 7;
        float walk = soldier.walkAnimation.position(partial);
        float fly = smooth(Mth.lerp(partial, soldier.oldFly, soldier.fly));
        float stride = Math.min(1F, soldier.walkAnimation.speed(partial) * 1.8F) * (1F - fly); // no strides in the air
        float shot = soldier.shotAge + partial;          // ticks since the last shot
        float bashAge = soldier.bashAge + partial;
        float reload = soldier.reloadTime > 0
                ? Mth.clamp((soldier.reloadTime + partial) / soldier.reloadLength(), 0F, 1F) : -1F;
        float tuck = reload < 0 ? 0F : Math.min(1F, Math.min(ramp(reload, 0F, 0.12F), 1F - ramp(reload, 0.86F, 1F)));
        float spray = soldier.spraying() ? ramp(soldier.sprayTicks + partial, 0F, 5F) : 0F;

        // Heavier guns take longer to settle.
        float settle = switch (unit) {
            case RAIL -> 4.5F;
            case TROOPER -> 2.6F;
            default -> 1.4F;
        };
        float kick = shot < 1F ? shot : (float) Math.exp(-(shot - 1F) / settle);
        if (soldier.shotAge > 60) kick = 0F;

        // Bash: draw back, slam, hold a moment, recover.
        float windup = 0F, slam = 0F;
        if (bashAge < 16F) {
            windup = ramp(bashAge, 0F, 4F) * (1F - ramp(bashAge, 4F, 6F));
            slam = ramp(bashAge, 4F, 6F) * (1F - ramp(bashAge, 9F, 16F));
        }

        float phase = walk * 0.6662F;
        float breath = Mth.sin(time * 0.08F);
        float sway = Mth.sin(time * 0.035F);

        // Stance for each unit
        float crouch, legSwing, knee, leanIdle, leanWalk, rollWalk, stance, lift;
        switch (unit) {
            case TROOPER -> { crouch = 16; legSwing = 26; knee = 34; leanIdle = 24; leanWalk = 28; rollWalk = 4; stance = 4; lift = .5F; }
            case RIOTER -> { crouch = 14; legSwing = 46; knee = 68; leanIdle = 9; leanWalk = 22; rollWalk = 2.5F; stance = 3.5F; lift = 1.1F; }
            case RAIL -> { crouch = 9; legSwing = 28; knee = 40; leanIdle = 2; leanWalk = 6; rollWalk = 3.5F; stance = 3.5F; lift = .9F; }
            case FLAME -> { crouch = 12; legSwing = 23; knee = 28; leanIdle = 9; leanWalk = 13; rollWalk = 6; stance = 4.5F; lift = .6F; }
            case JET -> { crouch = 8; legSwing = 34; knee = 50; leanIdle = 6; leanWalk = 12; rollWalk = 2; stance = 3; lift = .8F; }
            default -> { crouch = 4; legSwing = 40; knee = 58; leanIdle = 2; leanWalk = 8; rollWalk = 1.5F; stance = 1F; lift = .7F; }
        }

        Pose p = new Pose();
        p.lean = Mth.lerp(stride, leanIdle, leanWalk) + breath * 0.8F;
        p.roll = Mth.cos(phase) * rollWalk * stride + sway * 0.6F * (1F - stride);
        p.twist = Mth.sin(phase) * 5F * stride * (1F - aim);

        // Braced feet when fighting
        float brace = Math.max(aim, spray) * (1F - stride);
        p.stepF = brace * (unit == UnitType.SCOUT ? 9F : 16F) + slam * 30F - windup * 6F;
        p.stepB = brace * (unit == UnitType.SCOUT ? 9F : 14F) + slam * 24F - windup * 4F;

        // Long guns are fired with the left shoulder forward.
        switch (unit) {
            case JET -> { p.twist += Mth.lerp(aim, -12F, -26F); p.lean += fly * 9F - kick * 3F; p.roll += sway * 2.5F * fly; }
            case SCOUT -> p.twist += rank >= 2 ? Mth.lerp(aim, -10F, -28F) : -4F * aim;
            case TROOPER -> p.twist += -20F;
            case RAIL -> { p.twist += Mth.lerp(aim, -12F, -26F) + kick * 9F; p.lean -= kick * 13F; p.hipZ -= kick * 1.6F; }
            case FLAME -> { p.twist += -28F + Mth.sin(time * 0.17F) * 7F * spray; p.lean += spray * 6F; crouch += spray * 8F; }
            case RIOTER -> { p.twist += windup * 24F - slam * 22F; p.lean += slam * 18F - windup * 10F; p.hipZ += slam * 4.5F - windup * 2F; }
        }
        if (unit == UnitType.TROOPER) { p.lean += tuck * 7F - kick * 9F; p.hipZ -= kick; }
        if (unit == UnitType.SCOUT) p.lean -= kick * 3F;

        // Legs: work out the angles, then drop the hips so the lower foot rests on the ground.
        float[] thigh = new float[2], shin = new float[2];
        float lowest = 0F;
        for (int i = 0; i < 2; i++) {
            float cycle = phase + i * (float) Math.PI;
            float forward = crouch * 0.8F + Mth.sin(cycle) * legSwing * stride + (i == 1 ? p.stepF : -p.stepB);
            float bend = crouch * 1.6F + Math.max(0F, Mth.cos(cycle)) * knee * stride + 6F * stride
                    + (i == 1 ? p.stepF * 0.8F : p.stepB * 0.2F);
            forward = Mth.lerp(fly, forward, i == 1 ? 30F : 4F); // legs trail loose in flight
            bend = Mth.lerp(fly, bend, i == 1 ? 58F : 28F);
            thigh[i] = forward;
            shin[i] = bend;
            float height = 6F * Mth.cos(forward * Mth.DEG_TO_RAD) + 6F * Mth.cos((forward - bend) * Mth.DEG_TO_RAD);
            lowest = Math.max(lowest, height);
        }
        p.hipY = Mth.lerp(fly, lowest + Math.abs(Mth.sin(phase)) * lift * stride, 11.6F + Mth.sin(time * 0.15F) * 0.4F);

        pose.pushPose();
        turnY(-bodyYaw);
        if (soldier.deathTime > 0) {
            float fall = Math.min(1F, Mth.sqrt((soldier.deathTime + partial - 1F) / 20F * 1.6F));
            turnX(-90F * fall);
        }
        float scale = unit == UnitType.RIOTER || unit == UnitType.RAIL ? 0.99F : unit == UnitType.FLAME ? 0.97F : 0.94F;
        pose.scale(scale, scale, scale);

        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? RIGHT : LEFT;
            joint(new V(side * 2.15F, p.hipY, p.hipZ * 0.5F));
            turnZ(side * stance);
            turnY(side * stance);
            turnX(-thigh[i]);
            limb("thigh", side);
            joint(new V(0, -6, 0));
            turnX(shin[i]);
            limb("shin", side);
            pose.popPose();
            pose.popPose();
        }

        // From here on the origin is the hips.
        joint(new V(0, p.hipY, p.hipZ));

        pose.pushPose();
        turnY(p.twist);
        turnZ(p.roll);
        turnX(p.lean);
        part(skin + "_torso");
        joint(new V(0, 12 + breath * 0.15F, 0));
        float look = 1F - tuck;
        float idleLook = (1F - aim) * (1F - stride) * Mth.sin(time * 0.023F) * 12F;
        turnY(-headYaw * look - p.twist + idleLook);
        turnZ(-p.roll * 0.6F);
        turnX(headPitch * look + tuck * 14F - p.lean * 0.85F);
        part(skin + "_head");
        if (unit == UnitType.JET && aim > 0.5F) laser("laser_green", 5.2F, 7F, 4.4F, 1.6F);
        pose.popPose();
        pose.popPose();

        V[] shoulder = new V[2];
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? RIGHT : LEFT;
            float wide = unit == UnitType.RAIL || unit == UnitType.FLAME || unit == UnitType.JET ? 6.2F : 5.6F;
            shoulder[i] = new V(side * wide, 10.2F + breath * 0.25F, 0).rotX(p.lean).rotZ(p.roll).rotY(p.twist);
        }

        float bounce = Mth.sin(phase * 2F) * 0.45F * stride + breath * 0.18F;
        Frame c = new Frame(soldier, shoulder, aim, headPitch, kick, shot, reload, tuck, time, bounce, stride, partial);
        switch (unit) {
            case SCOUT -> {
                if (rank >= 2) rifle(c, rank);
                else pistol(c);
            }
            case RIOTER -> riot(c, windup, slam);
            case TROOPER -> launcher(c);
            case RAIL -> railgun(c);
            case FLAME -> flamer(c, spray);
            case JET -> jetRifle(c);
        }
        if (fly > 0.05F) thrusters(p, time, fly);
        pose.popPose(); // hips
        pose.popPose();

        if (soldier.getHealth() < soldier.getMaxHealth() && soldier.isAlive()) healthBar(soldier);
        super.render(soldier, entityYaw, partial, stack, source, packedLight);
    }

    private record Frame(Soldier soldier, V[] shoulder, float aim, float headPitch, float kick, float shot,
                        float reload, float tuck, float time, float bounce, float stride, float partial) {}

    // ---------------- arms ----------------

    /** Draws an arm from its shoulder so the fist lands on the target. */
    private void reach(Frame c, int side, V target) {
        V from = c.shoulder[side == RIGHT ? 0 : 1];
        V to = target.sub(from);
        float length = Mth.clamp(to.length(), Math.abs(UPPER - LOWER) + 0.3F, UPPER + LOWER - 0.02F);
        V n = to.unit();
        float cos = Mth.clamp((UPPER * UPPER + length * length - LOWER * LOWER) / (2F * UPPER * length), -1F, 1F);
        V pole = new V(side * 0.75F, -0.7F, -0.45F);
        V out = pole.sub(n.mul(pole.dot(n))).unit();
        V elbow = from.add(n.mul(UPPER * cos)).add(out.mul(UPPER * Mth.sqrt(1F - cos * cos)));
        V hand = from.add(n.mul(length));
        bone(from, elbow.sub(from).unit(), "uparm", side);
        bone(elbow, hand.sub(elbow).unit(), "forearm", side);
    }

    private void bone(V at, V direction, String name, int side) {
        V y = direction.mul(-1F);
        V x = new V(1, 0, 0);
        x = x.sub(y.mul(x.dot(y))).unit();
        V z = x.cross(y);
        joint(at);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z)));
        limb(name, side);
        pose.popPose();
    }

    // ---------------- weapons ----------------

    private void flash(float x, float y, float z, float size, float shot, int kind, int seed) {
        if (shot >= 2.6F) return;
        float fade = 1F - shot / 3.2F;
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        float roll = Effects.hash(seed) * 360F;
        Effects.tongue(pose, buffers, x, y, z, size * 1.5F * fade, size * 0.7F * fade, roll, kind);
        Effects.sprite(pose, buffers, camera, x, y, z + 1.2F, size * 2F * fade, 0, 4 + kind, 2, 210);
        Effects.sprite(pose, buffers, camera, x, y, z + 1F, size * fade, roll, kind * 2 + (seed & 1), 2, 255);
    }

    private void pistol(Frame c) {
        Held idle = new Held(new V(-1F, 4.4F + c.bounce, 6.2F), 30F, 6F, 0F);
        Held aimed = new Held(new V(-0.9F, 9.6F + c.bounce * 0.4F, 8F - c.kick * 1.6F), c.headPitch - c.kick * 22F, 0F, 0F);
        Held gun = blend(idle, aimed, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-2F, 7F, 6.5F), -28F, 14F, 22F), c.tuck);

        V support = gun.point(0.8F, -1.8F, 0.2F);
        boolean magazine = false;
        if (c.reload >= 0) { // fetch a fresh magazine from the belt and slap it in
            V belt = new V(4.5F, 0.5F, 3.5F);
            V well = gun.point(0, -4.2F, 0);
            if (c.reload < 0.35F) support = support.lerp(belt, ramp(c.reload, 0.08F, 0.35F));
            else if (c.reload < 0.68F) {
                support = belt.lerp(well, ramp(c.reload, 0.35F, 0.66F));
                magazine = true;
            } else support = well.lerp(support, ramp(c.reload, 0.72F, 0.88F));
        }
        reach(c, RIGHT, gun.point(0, -1.2F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_pistol");
        flash(0, 1.7F, 5.6F, 6F, c.shot, 0, c.soldier.recoilSeed());
        pose.popPose();
        if (magazine) {
            joint(support.add(new V(0, 0.8F, 0.6F)));
            part("w_cell");
            pose.popPose();
        }
    }

    private void rifle(Frame c, int rank) {
        Held idle = new Held(new V(-3.6F, 5.8F + c.bounce, 4.8F), 20F, 42F, 0F);
        Held aimed = new Held(new V(-1.8F, 8.3F + c.bounce * 0.4F, 5.4F - c.kick * 1.3F), c.headPitch - c.kick * 7F, 0F, 0F);
        Held gun = blend(idle, aimed, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-2.6F, 6.4F, 5F), -18F, 28F, -20F), c.tuck);

        V support = gun.point(0.3F, -0.4F, 5.6F);
        if (c.reload >= 0) {
            V belt = new V(4.5F, 0.5F, 3.5F);
            V well = gun.point(0, -4.5F, 3.6F);
            if (c.reload < 0.3F) support = support.lerp(well, ramp(c.reload, 0.1F, 0.28F));
            else if (c.reload < 0.5F) support = well.lerp(belt, ramp(c.reload, 0.3F, 0.48F));
            else if (c.reload < 0.72F) support = belt.lerp(well, ramp(c.reload, 0.52F, 0.7F));
            else support = well.lerp(support, ramp(c.reload, 0.74F, 0.9F));
        }
        reach(c, RIGHT, gun.point(0, -1.3F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_rifle");
        if (rank >= 3) part("w_scope");
        flash(0, 1.45F, 16.2F, 8F, c.shot, 0, c.soldier.recoilSeed());
        pose.popPose();
    }

    /** A thin beam of light; length is in multiples of the 16 pixel part. */
    private void laser(String name, float x, float y, float z, float length) {
        joint(new V(x, y, z));
        pose.scale(1F, 1F, length);
        part(name);
        pose.popPose();
    }

    /** Fire out of both nozzles of the pack. The origin is at the hips. */
    private void thrusters(Pose p, float time, float fly) {
        pose.pushPose();
        turnY(p.twist);
        turnZ(p.roll);
        turnX(p.lean);
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        for (int side = -1; side <= 1; side += 2) {
            joint(new V(side * 3.4F, -0.4F, -6.6F));
            float flicker = 0.85F + Mth.sin(time * 4.7F + side) * 0.15F;
            Effects.sprite(pose, buffers, camera, 0, -1F, 0, 4.5F * fly * flicker, time * 40F * side, 4, 2, 220);
            turnX(90F); // the tongue runs along +z, which now points down
            Effects.tongue(pose, buffers, 0, 0, 0, 13F * fly * flicker, 3.6F * fly, time * 53F, 0);
            pose.popPose();
        }
        pose.popPose();
    }

    private void jetRifle(Frame c) {
        Held idle = new Held(new V(-3.6F, 6F + c.bounce, 5F), 18F, 40F, 0F);
        Held aimed = new Held(new V(-2F, 7.8F + c.bounce * 0.4F, 6F - c.kick * 1.4F), c.headPitch - c.kick * 6F, 0F, 0F);
        Held gun = blend(idle, aimed, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-2.8F, 6.4F, 5.2F), -18F, 28F, -20F), c.tuck);

        V support = gun.point(0.3F, -0.4F, 7.6F);
        if (c.reload >= 0) {
            V belt = new V(4.5F, 0.5F, 3.5F);
            V well = gun.point(0, -4.5F, 3.9F);
            if (c.reload < 0.3F) support = support.lerp(well, ramp(c.reload, 0.1F, 0.28F));
            else if (c.reload < 0.5F) support = well.lerp(belt, ramp(c.reload, 0.3F, 0.48F));
            else if (c.reload < 0.72F) support = belt.lerp(well, ramp(c.reload, 0.52F, 0.7F));
            else support = well.lerp(support, ramp(c.reload, 0.74F, 0.9F));
        }
        reach(c, RIGHT, gun.point(0, -1.3F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_jetrifle");
        if (c.aim > 0.5F) laser("laser_yellow", 0F, -0.9F, 12F, 1.5F);
        flash(0, 1.3F, 21F, 8F, c.shot, 0, c.soldier.recoilSeed());
        pose.popPose();
    }

    private void riot(Frame c, float windup, float slam) {
        // Shield: planted in front, tucked closer on the run, drawn back and then driven forward.
        V at = new V(1.8F, 1.6F + c.bounce * 1.5F + slam * 2.5F - windup, 9F + c.aim * 0.3F - c.stride * 0.3F
                - windup * 2.8F + slam * 6.5F);
        Held shield = new Held(at, c.stride * 7F - slam * 13F + windup * 6F, -7F + c.aim * 5F + windup * 18F - slam * 12F,
                c.stride * Mth.sin(c.time * 0.5F) * 1.5F);

        Held idle = new Held(new V(-7.4F, 3.4F + c.bounce, 3.8F - c.stride * Mth.sin(c.time * 0.55F) * 1.5F), 48F, -4F, 0F);
        Held aimed = new Held(new V(-7.2F, 8.8F, 8.2F - c.kick * 1.6F), c.headPitch - c.kick * 20F, 2F, 0F);
        Held gun = blend(idle, aimed, c.aim);
        V belt = new V(-5F, 0.5F, 4F);
        V hand = gun.point(0, -1.2F, 0);
        if (c.tuck > 0) hand = hand.lerp(belt, c.tuck);

        reach(c, RIGHT, hand);
        reach(c, LEFT, shield.point(0, 1.5F, -3F));
        hold(c.tuck > 0.5F ? new Held(hand.add(new V(0, 1.2F, 0)), 70F, 0F, 0F) : gun);
        part("w_pistol");
        flash(0, 1.7F, 5.6F, 6F, c.shot, 0, c.soldier.recoilSeed());
        pose.popPose();
        hold(shield);
        part("w_shield");
        // A burst of sparks as the plate connects
        float age = c.soldier.bashAge + c.partial;
        if (age >= 5F && age < 9F) {
            float grow = (age - 5F) / 4F;
            Quaternionf camera = entityRenderDispatcher.cameraOrientation();
            Effects.sprite(pose, buffers, camera, 0, 1, 2.5F, 10F + grow * 18F, grow * 40F, 1, 2, (int) (230 * (1F - grow)));
        }
        pose.popPose();
    }

    private void launcher(Frame c) {
        Held idle = new Held(new V(-3.7F, 1.8F + c.bounce * 1.3F, 8F), 10F, 3F, -3F);
        Held aimed = new Held(new V(-3.6F, 3.2F + c.bounce * 0.5F, 8F - c.kick * 2.8F), c.headPitch - c.kick * 13F, 0F, 0F);
        Held gun = blend(idle, aimed, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-3.6F, 2F, 8F), -24F, 12F, -14F), c.tuck);

        V support = gun.point(4.8F, 3.9F, 4.8F);
        V rocket = null;
        int loaded = 4;
        if (c.reload >= 0) { // four rockets, one at a time, pushed in from the rear
            float each = Mth.clamp((c.reload - 0.1F) / 0.78F, 0F, 0.999F) * 4F;
            float t = each - (int) each;
            loaded = c.reload < 0.1F ? 0 : (int) each;
            V pack = new V(8F, 5F, 0F);
            V breech = gun.point(3.2F, 4F, -6F);
            V feed = t < 0.45F ? breech.lerp(pack, ramp(t, 0F, 0.45F)) : pack.lerp(breech, ramp(t, 0.5F, 0.95F));
            boolean loading = c.reload > 0.1F && c.reload < 0.88F;
            support = support.lerp(feed, c.tuck);
            if (loading && t > 0.45F) rocket = feed;
            if (c.reload >= 0.88F) loaded = 4;
        }
        reach(c, RIGHT, gun.point(0, -1F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_launcher");
        // Only the tubes that still hold a rocket show a red nose.
        for (int i = 0; i < loaded && c.reload >= 0; i++) warhead(i);
        if (c.reload < 0) part("w_warheads");
        if (c.shot < 5F && c.soldier.shotAge < 60) {
            int seed = c.soldier.recoilSeed();
            float x = seed % 2 == 0 ? -1.7F : 1.7F, y = (seed / 2) % 2 == 0 ? 2.7F : 6.1F;
            flash(x, y, 10.5F, 12F, c.shot, 0, seed);
            if (c.shot < 2.6F) { // backblast out of the rear
                Effects.tongue(pose, buffers, x, y, -5.8F, -13F * (1F - c.shot / 3F), 6F, Effects.hash(seed) * 90F, 0);
            }
            Quaternionf camera = entityRenderDispatcher.cameraOrientation();
            for (int i = 0; i < 4; i++) { // smoke rolling off both ends
                float grow = c.shot / 5F;
                float back = i < 2 ? -8F - grow * 12F - i * 4F : 11F + grow * 5F + (i - 2) * 3F;
                Effects.sprite(pose, buffers, camera, x + (Effects.hash(seed + i) - .5F) * 7F, y + grow * 4F, back,
                        5F + grow * 10F, i * 90F, 1 + (int) (grow * 5F), 1, (int) (220 * (1F - grow)));
            }
        }
        pose.popPose();
        if (rocket != null) {
            joint(rocket.add(new V(-1F, 0.5F, 1.5F)));
            turnX(gun.pitch);
            turnY(gun.yaw);
            part("w_rocket");
            pose.popPose();
        }
    }

    private void warhead(int tube) {
        part("w_warhead" + tube);
    }

    private void railgun(Frame c) {
        Held idle = new Held(new V(-3.6F, 5.8F + c.bounce * 1.4F, 4.6F), 15F, 38F, 0F);
        Held aimed = new Held(new V(-1.4F, 8F + c.bounce * 0.4F, 5F - c.kick * 3.2F), c.headPitch - c.kick * 24F, 0F, -c.kick * 5F);
        Held gun = blend(idle, aimed, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-2.6F, 6F, 4.8F), -20F, 26F, 30F), c.tuck);

        V support = gun.point(0.2F, -0.6F, 5.4F);
        boolean cell = c.reload < 0 || c.reload > 0.68F;
        V carried = null;
        if (c.reload >= 0) { // swap the power cell
            V belt = new V(4.5F, 0.5F, 3.5F);
            V socket = gun.point(0, -3.5F, 3F);
            if (c.reload < 0.25F) support = support.lerp(socket, ramp(c.reload, 0.08F, 0.23F));
            else if (c.reload < 0.45F) { support = socket.lerp(belt, ramp(c.reload, 0.25F, 0.43F)); carried = support; }
            else if (c.reload < 0.68F) { support = belt.lerp(socket, ramp(c.reload, 0.48F, 0.66F)); carried = support; }
            else support = socket.lerp(support, ramp(c.reload, 0.72F, 0.86F));
        }
        reach(c, RIGHT, gun.point(0, -1.4F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_rail");
        if (cell) part("w_cell");
        // The coils go dark on firing and light up again one by one.
        float charge = c.reload >= 0 ? ramp(c.reload, 0.68F, 1F) * 4F : Math.min(4F, c.soldier.shotAge > 60 ? 4F : c.shot / 7F);
        for (int i = 0; i < 4; i++) {
            joint(new V(0, 0, 8F + i * 2.7F));
            part("w_coil");
            if (i < charge) part("w_coilglow");
            pose.popPose();
        }
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        if (c.aim > 0.8F && c.reload < 0 && charge >= 4F) { // humming with charge
            Effects.sprite(pose, buffers, camera, 0, 1.6F, 21.5F, 3.5F + Mth.sin(c.time * 1.4F), c.time * 25F, 5, 2, 220);
        }
        int seed = c.soldier.recoilSeed();
        flash(0, 1.6F, 21F, 15F, c.shot, 1, seed);
        if (c.shot < 3.5F && c.soldier.shotAge < 60) {
            float grow = c.shot / 3.5F;
            for (int i = 0; i < 5; i++) { // arcs crawling back along the rails
                float z = 20F - i * 3F - grow * 4F;
                Effects.sprite(pose, buffers, camera, (Effects.hash(seed * 7 + i) - .5F) * 5F, 1.6F
                        + (Effects.hash(seed * 13 + i) - .5F) * 6F, z, 4F * (1F - grow), i * 70F, 2 + (i & 1), 2, 230);
            }
        }
        pose.popPose();
        if (carried != null) {
            joint(carried.add(new V(0, 1.8F, -3F)));
            part("w_cell");
            pose.popPose();
        }
    }

    private void flamer(Frame c, float spray) {
        float shake = spray * Mth.sin(c.time * 3.7F) * 0.35F;
        Held idle = new Held(new V(-3.6F, 4.8F + c.bounce * 1.5F, 3.4F), 17F, 25F, 0F);
        Held fire = new Held(new V(-2.8F + shake, 5.2F + c.bounce * 0.4F - shake, 3.4F - spray * 0.6F),
                c.headPitch * 0.9F - spray * 2F, 14F + Mth.sin(c.time * 0.17F) * 6F * spray, shake * 4F);
        Held gun = blend(idle, fire, c.aim);
        if (c.tuck > 0) gun = blend(gun, new Held(new V(-3F, 5.4F, 3.6F), -22F, 26F, 24F), c.tuck);

        V support = gun.point(0.2F, -1.6F, 7.4F);
        if (c.reload >= 0) { // twist in a fresh canister
            V valve = gun.point(1.2F + Mth.sin(c.reload * 40F) * 0.8F, -1.6F + Mth.cos(c.reload * 40F) * 0.8F, 3.5F);
            support = support.lerp(valve, c.tuck);
        }
        reach(c, RIGHT, gun.point(0, -1.4F, 0));
        reach(c, LEFT, support);
        hold(gun);
        part("w_flamer");
        flames(c, spray);
        pose.popPose();
    }

    /**
     * The jet: a bright core at the nozzle, then puffs that swell, cool from white-yellow to deep red,
     * lift, and end as smoke. When the trigger is released the last of the fuel flies on and burns out.
     */
    private void flames(Frame c, float spray) {
        Soldier soldier = c.soldier;
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        float nozzle = 18F;
        float burning = soldier.sprayTicks + c.partial;       // how long the trigger has been held
        float released = soldier.spraying() ? 0F : soldier.sprayStop + c.partial;
        float life = 10F;
        if (soldier.sprayTicks <= 0 || released > life) { // only the pilot light
            Effects.sprite(pose, buffers, camera, 0, -0.4F, 17.4F, 2.6F + Mth.sin(c.time * 1.3F) * 0.5F, 0, 4, 2, 255);
            return;
        }
        if (released <= 0F) {
            float flicker = 0.85F + Mth.sin(c.time * 5.3F) * 0.15F;
            Effects.tongue(pose, buffers, 0, 1.4F, nozzle - 0.4F, 22F * flicker * spray, 7F * flicker, c.time * 47F, 0);
            Effects.tongue(pose, buffers, 0, 1.4F, nozzle - 0.4F, 12F * flicker * spray, 4F, c.time * -63F, 0);
            Effects.sprite(pose, buffers, camera, 0, 1.4F, nozzle + 2F, 16F * flicker, 0, 4, 2, 220);
        }
        int puffs = 34;
        for (int i = puffs - 1; i >= 0; i--) {
            float clock = c.time / life + i / (float) puffs;
            float age = Mth.frac(clock);                      // 0 at the nozzle, 1 burnt out
            if (age * life > burning || age * life < released) continue;
            int seed = i * 31 + (int) clock * 17;
            float spread = age * 11F;
            float x = (Effects.hash(seed) - 0.5F) * spread + Mth.sin(c.time * 0.6F + i) * age * 2F;
            float y = 1.4F + (Effects.hash(seed + 1) - 0.5F) * spread * 0.7F + age * age * 9F;
            float z = nozzle + (float) Math.pow(age, 0.8F) * 78F;
            float size = 4F + age * 19F + Effects.hash(seed + 2) * 4F;
            float spin = Effects.hash(seed + 3) * 360F + age * 140F * (seed % 2 == 0 ? 1 : -1);
            if (age > 0.82F) {
                Effects.sprite(pose, buffers, camera, x, y + 3F, z, size, spin, (int) ((age - 0.82F) * 38F), 1, 200);
            } else {
                Effects.sprite(pose, buffers, camera, x, y, z, size, spin, Math.min(7, (int) (age * 9.4F)), 0, 255);
            }
        }
    }

    private static Held blend(Held a, Held b, float t) {
        return new Held(a.at.lerp(b.at, t), Mth.lerp(t, a.pitch, b.pitch), Mth.lerp(t, a.yaw, b.yaw),
                Mth.lerp(t, a.roll, b.roll));
    }

    private void healthBar(Soldier soldier) {
        pose.pushPose();
        pose.translate(0, soldier.getBbHeight() + 0.4F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        float part = Mth.clamp(soldier.getHealth() / soldier.getMaxHealth(), 0F, 1F);
        UnitModels.draw("bar_back", pose, buffers, FULL_BRIGHT, overlay);
        pose.translate(-6F / 16F, 0, 0.02F);
        pose.scale(part, 1F, 1F);
        UnitModels.draw(part > 0.35F ? "bar_good" : "bar_low", pose, buffers, FULL_BRIGHT, overlay);
        pose.popPose();
    }
}
