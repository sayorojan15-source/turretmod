package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The whole life of a drop pod, measured in ticks since the beacon went off:
 * fall, impact, turret rises, turret builds itself, 25 seconds of fighting, pack up.
 */
public class DropPodBlockEntity extends BlockEntity {
    public static final int FALL_START = 14, IMPACT = 46;           // the pod is in the air between these
    public static final int RISE_START = 80, BUILD_START = 120;
    public static final int ACTIVE_START = 160, ACTIVE_TICKS = 500; // 25 seconds
    public static final int CLOSE_TICKS = 64;
    public static final int DIE_TICKS = 40, BOOM_AT = 14;
    public static final double DROP_HEIGHT = 48, PIVOT_HEIGHT = 1.375;
    public static final int MAX_HEALTH = 100;
    private static final int CHARGE_TICKS = 21; // matches the charge-up sound
    private static final int FIRE_INTERVAL = 3;
    private static final double RANGE = 16;
    private static final float DAMAGE = 3F, BOOM_DAMAGE = 12F;
    private static final double BOOM_RADIUS = 4.0;

    /** A spent casing, relative to the gun's pivot. Client only. */
    public static class Casing {
        public Vec3 pos, oldPos, velocity;
        public int age;
    }

    /** A visible bullet. Client only. */
    public static class Tracer {
        public final Vec3 direction;
        public final double length;
        public double travelled = 1.2, oldTravelled = 1.2;

        Tracer(Vec3 direction, double length) {
            this.direction = direction;
            this.length = length;
        }
    }

    public static Consumer<DropPodBlockEntity> clientSounds = pod -> { };
    public static Consumer<DropPodBlockEntity> clientImpact = pod -> { };
    public Object soundState;

    public final List<Casing> casings = new ArrayList<>();
    public final List<Tracer> tracers = new ArrayList<>();

    private int age;
    private int closing = -1; // ticks spent packing up
    private int dying = -1;   // ticks since it was destroyed
    private int health = MAX_HEALTH;
    private int rounds = 200;
    private int targetId = -1;
    private int chargeTicks, idleTicks;
    private boolean charging, firing;
    private float facing;
    private boolean impactShown;
    private final Set<UUID> provoked = new HashSet<>();

    public float yaw, oldYaw, pitch, oldPitch, spin, oldSpin;

    public DropPodBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.DROP_POD_BE.get(), pos, state);
    }

    public void launch(float yawDegrees) {
        facing = yaw = oldYaw = yawDegrees;
        sync();
    }

    public int age() { return age; }
    public int closing() { return closing; }
    public int dying() { return dying; }
    public int rounds() { return rounds; }
    public int health() { return health; }
    public float facing() { return facing; }
    public boolean isCharging() { return charging; }
    public boolean isFiring() { return firing; }
    public boolean landed() { return age >= IMPACT; }

    public boolean turretUp() {
        return age >= BUILD_START && closing < CLOSE_TICKS / 3;
    }

    public int secondsLeft() {
        return Math.max(0, (Math.min(ACTIVE_TICKS, ACTIVE_START + ACTIVE_TICKS - age) + 19) / 20);
    }

    public Vec3 pivot() {
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, PIVOT_HEIGHT, 0.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, DropPodBlockEntity pod) {
        if (level.isClientSide) pod.animate(level);
        else pod.run((ServerLevel) level);
    }

    // ---------------- server ----------------

    private void run(ServerLevel level) {
        age++;
        setChanged();
        if (dying >= 0) {
            die(level);
            return;
        }
        if (age == IMPACT) impact(level);
        if (age == RISE_START) play(level, TurretMod.POD_RISE.get(), 1.6F);
        if (age == BUILD_START) play(level, TurretMod.POD_BUILD.get(), 1.4F);
        if (landed()) takeAttacks(level);
        if (dying >= 0) return;

        if (closing >= 0) {
            if (++closing >= CLOSE_TICKS) {
                Vec3 c = Vec3.atCenterOf(worldPosition);
                level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.2, c.z, 30, 0.4, 0.4, 0.4, 0.08);
                level.removeBlock(worldPosition, false);
            }
            return;
        }
        if (age >= ACTIVE_START + ACTIVE_TICKS) {
            closing = 0;
            stopShooting();
            targetId = -1;
            play(level, SoundEvents.PISTON_CONTRACT, 1.5F);
            sync();
            return;
        }
        if (age >= ACTIVE_START) fight(level);
    }

    private void fight(ServerLevel level) {
        Mob target = rounds > 0 ? level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(RANGE),
                        mob -> isValid(level, mob))
                .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(pivot()))).orElse(null) : null;
        boolean wasCharging = charging, wasFiring = firing;
        if (target != null) {
            idleTicks = 0;
            charging = true;
            firing = ++chargeTicks > CHARGE_TICKS;
            if (firing && chargeTicks % FIRE_INTERVAL == 0) shoot(level, target);
        } else if (charging && (++idleTicks >= 10 || rounds <= 0)) {
            stopShooting();
        }
        int id = target == null ? -1 : target.getId();
        if (id != targetId || charging != wasCharging || firing != wasFiring) {
            targetId = id;
            sync();
        }
    }

    private void stopShooting() {
        charging = firing = false;
        chargeTicks = 0;
    }

    /** Hostile mobs, plus neutral ones that are attacking someone or have been shot. Closest first. */
    private boolean isValid(Level level, Mob mob) {
        TargetMode group = TargetMode.of(mob);
        if (!mob.isAlive() || mob.isInvulnerable() || group == null) return false;
        boolean enemy = group == TargetMode.HOSTILE || (group == TargetMode.NEUTRAL
                && (provoked.contains(mob.getUUID()) || mob.getTarget() instanceof Player));
        if (!enemy) return false;
        Vec3 start = pivot();
        Vec3 end = mob.getBoundingBox().getCenter();
        if (start.distanceToSqr(end) > RANGE * RANGE) return false;
        Vec3 step = end.subtract(start).normalize().scale(0.35);
        Vec3 from = start;
        for (int i = 0; i < 16; i++) {
            BlockHitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) return true;
            if (!hit.getBlockPos().equals(worldPosition)) return false;
            from = hit.getLocation().add(step);
            if (from.distanceToSqr(start) >= start.distanceToSqr(end)) return true;
        }
        return false;
    }

    private void shoot(ServerLevel level, Mob target) {
        rounds--;
        Vec3 dir = target.getBoundingBox().getCenter().subtract(pivot()).normalize();
        provoked.add(target.getUUID());
        target.invulnerableTime = 0;
        if (target.hurt(level.damageSources().generic(), DAMAGE)) {
            target.knockback(0.1, -dir.x, -dir.z);
            target.hurtMarked = true;
        }
    }

    /** The pod lands hard: dust, and anything nearby is thrown back. */
    private void impact(ServerLevel level) {
        play(level, TurretMod.POD_IMPACT.get(), 3.0F);
        Vec3 c = Vec3.atBottomCenterOf(worldPosition);
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.4, c.z, 4, 0.6, 0.2, 0.6, 0);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y + 0.2, c.z, 24, 0.7, 0.1, 0.7, 0.03);
        level.sendParticles(ParticleTypes.LAVA, c.x, c.y + 0.3, c.z, 14, 0.5, 0.1, 0.5, 0);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(3))) {
            TargetMode group = TargetMode.of(mob);
            if (group != TargetMode.HOSTILE) continue;
            mob.hurt(level.damageSources().generic(), 6F);
            mob.knockback(1.0, c.x - mob.getX(), c.z - mob.getZ());
            mob.hurtMarked = true;
        }
        sync();
    }

    private void takeAttacks(ServerLevel level) {
        if (level.getGameTime() % 10 != 0) return;
        boolean hitTick = level.getGameTime() % 20 == 0;
        Vec3 center = Vec3.atCenterOf(worldPosition);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(10))) {
            TargetMode group = TargetMode.of(mob);
            boolean angry = group == TargetMode.HOSTILE
                    || (group == TargetMode.NEUTRAL && provoked.contains(mob.getUUID()));
            if (!angry || !mob.isAlive() || mob.getTarget() != null) continue;
            double reach = 1.5 + mob.getBbWidth() / 2;
            if (mob.position().distanceToSqr(center.x, mob.getY(), center.z) <= reach * reach
                    && Math.abs(mob.getY() - worldPosition.getY()) < 2) {
                if (!hitTick) continue;
                mob.getLookControl().setLookAt(center.x, center.y, center.z);
                mob.swing(InteractionHand.MAIN_HAND);
                double power = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                        ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0;
                health -= Math.max(1, Mth.ceil(power));
                play(level, SoundEvents.IRON_GOLEM_HURT, 1.0F);
                if (health <= 0) {
                    health = 0;
                    dying = 0;
                    stopShooting();
                    targetId = -1;
                    play(level, SoundEvents.ANVIL_DESTROY, 1.0F);
                    sync();
                    return;
                }
                sync();
            } else {
                mob.getNavigation().moveTo(center.x, worldPosition.getY(), center.z, 1.0);
            }
        }
    }

    /** Sparks for a moment, then a small blast that hurts enemies and leaves blocks alone. */
    private void die(ServerLevel level) {
        Vec3 c = Vec3.atBottomCenterOf(worldPosition).add(0, 0.8, 0);
        dying++;
        if (dying < BOOM_AT) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 4, 0.3, 0.4, 0.3, 0.1);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 2, 0.2, 0.3, 0.2, 0.01);
        } else if (dying == BOOM_AT) {
            play(level, TurretMod.ROCKET_EXPLODE.get(), 2.0F);
            level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, 0.4, 0.3, 0.4, 0);
            for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(c, c).inflate(BOOM_RADIUS))) {
                TargetMode group = TargetMode.of(mob);
                double distance = mob.getBoundingBox().getCenter().distanceTo(c);
                if (group == null || group == TargetMode.PEACEFUL || distance > BOOM_RADIUS) continue;
                mob.invulnerableTime = 0;
                mob.hurt(level.damageSources().generic(), BOOM_DAMAGE * (float) (1 - distance / (BOOM_RADIUS * 2)));
                mob.knockback(0.8, c.x - mob.getX(), c.z - mob.getZ());
                mob.hurtMarked = true;
            }
        } else if (dying >= DIE_TICKS) {
            level.removeBlock(worldPosition, false);
        }
    }

    private void play(ServerLevel level, SoundEvent sound, float volume) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, 1.0F);
    }

    // ---------------- client ----------------

    private void animate(Level level) {
        age++;
        if (closing >= 0) closing++;
        if (dying >= 0) dying++;
        // A flag, because a sync from the server can jump the age straight past the impact tick.
        if (!impactShown && age >= IMPACT) {
            impactShown = true;
            if (age < IMPACT + 10) clientImpact.accept(this); // no shake for pods loaded later
        }

        oldYaw = yaw;
        oldPitch = pitch;
        oldSpin = spin;
        Entity target = targetId == -1 ? null : level.getEntity(targetId);
        if (target != null) {
            Vec3 d = target.getBoundingBox().getCenter().subtract(pivot());
            float wantYaw = (float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG);
            float wantPitch = (float) (Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
            yaw += Mth.wrapDegrees(wantYaw - yaw) * 0.4F;
            pitch += (wantPitch - pitch) * 0.4F;
        } else {
            pitch *= 0.85F;
        }
        if (charging) spin += firing ? 40F : 18F;
        effects(level, target);
        clientSounds.accept(this);
    }

    private void effects(Level level, Entity target) {
        RandomSource random = level.random;
        if (firing && target != null && age % FIRE_INTERVAL == 0) {
            Vec3 path = target.getBoundingBox().getCenter().subtract(pivot());
            tracers.add(new Tracer(path.normalize(), path.length()));
            double rad = yaw * Mth.DEG_TO_RAD;
            Vec3 right = new Vec3(-Math.cos(rad), 0, Math.sin(rad));
            for (int i = 0; i < 2; i++) {
                Casing c = new Casing();
                c.pos = c.oldPos = right.scale(0.25);
                c.velocity = right.scale(0.08 + random.nextDouble() * 0.06)
                        .add(0, 0.08 + random.nextDouble() * 0.06, (random.nextDouble() - 0.5) * 0.04);
                casings.add(c);
            }
        }
        for (Iterator<Tracer> it = tracers.iterator(); it.hasNext(); ) {
            Tracer t = it.next();
            t.oldTravelled = t.travelled;
            t.travelled += 2.2;
            if (t.oldTravelled >= t.length) it.remove();
        }
        double floor = -PIVOT_HEIGHT + 0.05;
        for (Iterator<Casing> it = casings.iterator(); it.hasNext(); ) {
            Casing c = it.next();
            c.oldPos = c.pos;
            if (++c.age > 60) {
                it.remove();
            } else if (c.pos.y > floor) {
                c.velocity = c.velocity.add(0, -0.03, 0);
                Vec3 next = c.pos.add(c.velocity);
                c.pos = next.y < floor ? new Vec3(next.x, floor, next.z) : next;
            }
        }

        // Rocket exhaust on the way down
        if (age > FALL_START && age < IMPACT) {
            double height = fallHeight(age);
            Vec3 base = Vec3.atBottomCenterOf(worldPosition).add(0, height, 0);
            for (int i = 0; i < 4; i++) {
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                        base.x + (random.nextDouble() - 0.5) * 0.8, base.y + 1.6 + i * 0.4,
                        base.z + (random.nextDouble() - 0.5) * 0.8, 0, 0.02, 0);
            }
        }
    }

    /** How high above the block the bottom of the pod is. It speeds up as it falls. */
    public static double fallHeight(float time) {
        float t = Mth.clamp((time - FALL_START) / (IMPACT - FALL_START), 0F, 1F);
        return DROP_HEIGHT * (1 - t * t * (0.4F + 0.6F * t));
    }

    // ---------------- saving and syncing ----------------

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void writeState(CompoundTag tag) {
        tag.putInt("Age", age);
        tag.putInt("Closing", closing);
        tag.putInt("Dying", dying);
        tag.putFloat("Facing", facing);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeState(tag);
        tag.putInt("Health", health);
        tag.putInt("Rounds", rounds);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean first = age == 0;
        age = tag.getInt("Age");
        closing = tag.contains("Closing") ? tag.getInt("Closing") : -1;
        dying = tag.contains("Dying") ? tag.getInt("Dying") : -1;
        facing = tag.getFloat("Facing");
        if (first) yaw = oldYaw = facing;
        if (tag.contains("Health")) health = tag.getInt("Health");
        if (tag.contains("Rounds")) rounds = tag.getInt("Rounds");
        targetId = tag.contains("Target") ? tag.getInt("Target") : -1;
        charging = tag.getBoolean("Charging");
        firing = tag.getBoolean("Firing");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeState(tag);
        tag.putInt("Target", targetId);
        tag.putBoolean("Charging", charging);
        tag.putBoolean("Firing", firing);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
