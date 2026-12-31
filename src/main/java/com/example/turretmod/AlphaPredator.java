package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Alpha Predator, the boss SOS ALPHA calls in. The server runs one ability at a time and applies its damage;
 * each client animates it from the synced ability and the tick it began.
 *
 * Called normally it is on the players' side: it fights hostile mobs and never hurts a player, their units or
 * turrets. Called while sneaking it is an enemy, and fights players, their units and turrets instead.
 */
public class AlphaPredator extends PathfinderMob {
    private static final EntityDataAccessor<Integer> SPAWNED = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STARTED = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> AIM = id(EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> CRUSHED = id(EntityDataSerializers.BOOLEAN);

    private static <T> EntityDataAccessor<T> id(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(AlphaPredator.class, serializer);
    }

    private static ResourceKey<DamageType> damage(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, name));
    }

    public static final ResourceKey<DamageType> ATTACK = damage("alpha"), NUKE_DAMAGE = damage("alpha_nuke");

    private final int[] cooldowns = new int[AlphaSpec.COUNT];
    private final Set<Integer> swept = new HashSet<>();
    private LivingEntity target, grudge;
    private boolean enemy; // only the server needs to know
    private Vec3 leapFrom, leapTo;
    private double leapHeight;
    /** The marks of the rocket volley in the air. */
    private List<LivingEntity> volley = new ArrayList<>();
    private int gap, stuck, pending, waiting, last, blind, orbit = 1;
    private LivingEntity ignored;
    private int ignoredFor;
    private float facing;
    private Vec3 lastSpot = Vec3.ZERO;
    /** False until the constructor is done, so that setting the starting health does not count as damage. */
    private final boolean ready;
    private boolean crushDue, forced;

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<AlphaPredator> clientTick = alpha -> {};

    // Client animation
    public final AlphaAnim anim = new AlphaAnim();
    private int clientAge = -1, actionClock, seenAction = -1, seenStarted;

    public AlphaPredator(EntityType<? extends AlphaPredator> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 500;
        // Wades and walks through brush rather than hunting for a way round it.
        setPathfindingMalus(PathType.WATER, 0F);
        setPathfindingMalus(PathType.LEAVES, 0F);
        setPathfindingMalus(PathType.DANGER_FIRE, 0F);
        ready = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, AlphaSpec.HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.15)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.ARMOR, 20)
                .add(Attributes.ARMOR_TOUGHNESS, 8)
                .add(Attributes.STEP_HEIGHT, 1.6)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SPAWNED, 0);
        builder.define(ACTION, AlphaSpec.NONE);
        builder.define(STARTED, 0);
        builder.define(AIM, new Vector3f(0, 2, 10));
        builder.define(CRUSHED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    /** Starts the warp at a spot on the ground. */
    public void call(Vec3 ground, float yaw, boolean asEnemy) {
        enemy = asEnemy;
        entityData.set(SPAWNED, (int) level().getGameTime());
        moveTo(ground.x, ground.y, ground.z, yaw, 0F);
        yBodyRot = yHeadRot = yaw;
        setHealth(AlphaSpec.HEALTH);
        // A first breath before the heaviest attacks.
        cooldowns[AlphaSpec.SLAM] = 240;
        cooldowns[AlphaSpec.BEAM] = 160;
    }

    /** Ticks since the warp began. The client counts for itself, so clock corrections cannot stutter it. */
    public int age() {
        if (level().isClientSide && clientAge >= 0) return clientAge;
        return (int) level().getGameTime() - entityData.get(SPAWNED);
    }

    public boolean warping() { return age() < AlphaSpec.APPEAR; }
    public boolean arriving() { return age() < AlphaSpec.READY; }
    public boolean enemy() { return enemy; }
    public int action() { return entityData.get(ACTION); }
    public Vector3f aim() { return entityData.get(AIM); }
    public boolean crushed() { return entityData.get(CRUSHED); }

    public float actionAge(float partial) {
        if (level().isClientSide) return actionClock + partial;
        return (int) level().getGameTime() - entityData.get(STARTED) + partial;
    }

    private void clientClocks() {
        int real = (int) level().getGameTime() - entityData.get(SPAWNED);
        clientAge = clientAge < 0 || Math.abs(real - clientAge - 1) > 30 ? Math.max(0, real) : clientAge + 1;
        if (action() == seenAction && entityData.get(STARTED) == seenStarted) {
            actionClock++;
        } else {
            seenAction = action();
            seenStarted = entityData.get(STARTED);
            actionClock = Math.max(0, (int) level().getGameTime() - seenStarted);
        }
    }

    @Override
    public int getMaxHeadYRot() { return 50; }

    @Override
    public int getHeadRotSpeed() { return 6; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientClocks();
            double yaw = yBodyRot;
            anim.tick((float) Math.hypot(getX() - xo, getZ() - zo), Mth.wrapDegrees((float) yaw - yBodyRotO),
                    Mth.wrapDegrees(yHeadRot - yBodyRot), age() - AlphaSpec.APPEAR, action(), actionClock,
                    deathTime > 0 ? deathTime : -1, tickCount);
            clientTick.accept(this);
            return;
        }
    }

    // ---------------- thinking ----------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        if (arriving()) {
            getNavigation().stop();
            if (age() == AlphaSpec.APPEAR) burstIn(level);
            if (age() == AlphaSpec.WARP + AlphaSpec.ENTRANCE_STAMP) dust(level, position().add(heading(0).scale(2)), 4, 140);
            return;
        }
        if (crushDue) {
            crushDue = false;
            startCrush(level);
        }
        for (int i = 1; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;

        if (action() != AlphaSpec.NONE) {
            perform(level);
            return;
        }
        if (gap > 0) gap--;
        if (ignoredFor > 0 && --ignoredFor == 0) ignored = null;
        if (target != null && !valid(target)) target = null;
        if (tickCount % 20 == 0 && !enemy) drawAggro(level);
        if (target == null || tickCount % 20 == 0) target = findTarget();
        if (target == null) {
            pending = AlphaSpec.NONE;
            getNavigation().stop();
            return;
        }
        double distance = flat(target);
        boolean sees = sees(target);
        blind = sees ? 0 : blind + 1;
        if (blind > 120) { // cannot be got at: fight something else for a while
            ignored = target;
            ignoredFor = 200;
            blind = 0;
            target = findTarget();
            return;
        }
        getLookControl().setLookAt(target, 10F, 30F);

        if (pending == AlphaSpec.NONE && gap <= 0 && tickCount % 4 == 0) {
            int next = AlphaSpec.choose(cooldowns, distance, around(position(), 9).size(),
                    around(position(), AlphaSpec.SWEEP_RANGE).size(), crushed(), last, random.nextFloat());
            if (next != AlphaSpec.NONE && (sees || !AlphaSpec.aimed(next))) {
                pending = next;
                waiting = 0;
            }
        }
        if (pending != AlphaSpec.NONE) {
            // The blasts that go all round start at once; everything aimed waits until it has turned to it.
            if (!AlphaSpec.aimed(pending) || sees && face(target.position(), 14F)) {
                int action = pending;
                pending = AlphaSpec.NONE;
                begin(level, action);
            } else if (++waiting > 30 || !sees) {
                pending = AlphaSpec.NONE; // lost the shot: think again
            }
            return;
        }
        move(distance, sees);
        watchForStuck(level);
    }

    /** Between attacks it never just stands: it closes in, gives ground when crowded, or circles. */
    private void move(double distance, boolean sees) {
        if (!sees || distance > 10) {
            if (stuck == 0 && (tickCount % 10 == 0 || getNavigation().isDone())) getNavigation().moveTo(target, 1.0);
            return;
        }
        if (tickCount % 10 != 0 && !getNavigation().isDone()) return;
        double a = Math.atan2(getZ() - target.getZ(), getX() - target.getX());
        double radius = distance < 4.5 ? 8 : 7;
        double turn = distance < 4.5 ? 0.2 : 0.7;
        for (int i = 0; i < 2; i++) {
            Vec3 spot = floor(new Vec3(target.getX() + Math.cos(a + turn * orbit) * radius, getY(),
                    target.getZ() + Math.sin(a + turn * orbit) * radius));
            if (spot != null && getNavigation().moveTo(spot.x, spot.y, spot.z, 0.85)) return;
            orbit = -orbit; // something is in the way on that side
        }
        face(target.position(), 5F);
    }

    /** Wants to walk but is getting nowhere: step aside, then hop, then jump clear on the thrusters. */
    private void watchForStuck(ServerLevel level) {
        if (tickCount % 15 != 0) return;
        boolean trying = !getNavigation().isDone() && position().distanceToSqr(lastSpot) < 0.5
                || getNavigation().isDone() && flat(target) > 12;
        lastSpot = position();
        stuck = trying ? stuck + 1 : 0;
        if (stuck == 1) {
            orbit = -orbit;
            double a = Math.atan2(target.getZ() - getZ(), target.getX() - getX()) + orbit * Math.PI / 2;
            Vec3 aside = floor(position().add(Math.cos(a) * 6, 0, Math.sin(a) * 6));
            if (aside != null) getNavigation().moveTo(aside.x, aside.y, aside.z, 1.0);
        } else if (stuck == 2) {
            getJumpControl().jump();
            getNavigation().moveTo(target, 1.0);
        } else if (stuck >= 3) {
            // Boxed in: the thrusters go off even if they are still recharging, but not over and over.
            if (cooldowns[AlphaSpec.THRUST] <= AlphaSpec.cooldown(AlphaSpec.THRUST) - 160) {
                begin(level, AlphaSpec.THRUST);
            }
            stuck = 0;
        }
    }

    private void burstIn(ServerLevel level) {
        for (LivingEntity victim : around(position(), 12)) shove(victim, 2.2, 0.6);
        dust(level, position(), 4, 160);
    }

    private double flat(Entity other) {
        return Math.hypot(other.getX() - getX(), other.getZ() - getZ());
    }

    private float yawTo(Vec3 at) {
        return (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90F;
    }

    /** Turns the whole body towards a point; true once near enough. */
    private boolean face(Vec3 at, float within) {
        float wanted = yawTo(at);
        if (Math.abs(Mth.wrapDegrees(wanted - yBodyRot)) <= within) return true;
        getNavigation().stop();
        turnTowards(wanted, 7F);
        return false;
    }

    private void turnTowards(float yaw, float step) {
        setYRot(Mth.approachDegrees(yBodyRot, yaw, step));
        yBodyRot = yHeadRot = getYRot();
    }

    private void begin(ServerLevel level, int action) {
        getNavigation().stop();
        if (action == AlphaSpec.THRUST && !planLeap()) {
            cooldowns[action] = 100; // nowhere to go just now
            return;
        }
        cooldowns[action] = AlphaSpec.cooldown(action); // counted from the start of the ability
        last = action;
        entityData.set(ACTION, action);
        entityData.set(STARTED, (int) level.getGameTime());
        facing = yBodyRot;
        swept.clear();
        if (target != null) aimAt(target);
    }

    private void aimAt(LivingEntity victim) {
        Vec3 at = victim.getBoundingBox().getCenter().subtract(position());
        entityData.set(AIM, new Vector3f((float) at.x, (float) at.y, (float) at.z));
    }

    private Vec3 aimPoint() {
        Vector3f aim = aim();
        return position().add(aim.x, aim.y, aim.z);
    }

    private void finish() {
        entityData.set(ACTION, AlphaSpec.NONE);
        gap = AlphaSpec.GAP;
    }

    /** One tick of the running ability. Nothing else starts until it ends. */
    private void perform(ServerLevel level) {
        int action = action(), t = (int) actionAge(0F);
        if (t >= AlphaSpec.duration(action)) {
            if (action == AlphaSpec.CRUSH) setHealth(AlphaSpec.HEALTH);
            if (action == AlphaSpec.THRUST) land(level);
            finish();
            return;
        }
        getNavigation().stop();
        // Aimed attacks follow the target until they are committed.
        boolean tracks = action == AlphaSpec.ROCKETS || action == AlphaSpec.BEAM
                || action == AlphaSpec.NUKE && t < AlphaSpec.NUKE_THROW
                || action == AlphaSpec.FLAME && t < AlphaSpec.FLAME_FROM
                || action == AlphaSpec.SWEEP && t < AlphaSpec.SWEEP_FROM;
        if (tracks && target != null && target.isAlive()) {
            aimAt(target);
            turnTowards(yawTo(target.position()), 6F);
            facing = yBodyRot;
        } else {
            yBodyRot = yHeadRot = facing;
            setYRot(facing);
        }
        switch (action) {
            case AlphaSpec.ROCKETS -> {
                int since = t - AlphaSpec.ROCKET_FIRST;
                if (since >= 0 && since % AlphaSpec.ROCKET_GAP == 0 && since / AlphaSpec.ROCKET_GAP < AlphaSpec.ROCKET_COUNT) {
                    rocket(level, t, since / AlphaSpec.ROCKET_GAP);
                }
            }
            case AlphaSpec.BEAM -> {
                int since = t - AlphaSpec.BEAM_FROM;
                if (since >= 0 && since % AlphaSpec.BEAM_EVERY == 0 && since / AlphaSpec.BEAM_EVERY < AlphaSpec.BEAM_PULSES) {
                    beam(level);
                }
            }
            case AlphaSpec.SWEEP -> {
                if (t > AlphaSpec.SWEEP_FROM && t <= AlphaSpec.SWEEP_TO) sweep(level, t);
            }
            case AlphaSpec.SLAM -> {
                if (t == AlphaSpec.SLAM_PLANT) dust(level, drum(t), 2, 60);
                if (t == AlphaSpec.SLAM_BOOM) slam(level, drum(AlphaSpec.SLAM_PLANT + 4));
            }
            case AlphaSpec.CHEST -> {
                if (t == AlphaSpec.CHEST_BOOM) chest(level);
            }
            case AlphaSpec.FLAME -> {
                if (t >= AlphaSpec.FLAME_FROM && t < AlphaSpec.FLAME_TO && (t - AlphaSpec.FLAME_FROM) % AlphaSpec.FLAME_EVERY == 0) {
                    flame(level, t);
                }
            }
            case AlphaSpec.THRUST -> leap(level, t);
            case AlphaSpec.CRUSH -> {
                if (t == AlphaSpec.CRUSH_BOOM) crush(level);
            }
            case AlphaSpec.NUKE -> {
                if (t == AlphaSpec.NUKE_THROW) nuke(level, t);
            }
            default -> {}
        }
    }

    // ---------------- the abilities ----------------

    /** Where a point of the posed model is in the world. */
    private Vec3 world(float[] model) {
        double yaw = Math.toRadians(yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
        return position().add((model[0] * cos - model[2] * sin) / 16.0, model[1] / 16.0,
                (model[0] * sin + model[2] * cos) / 16.0);
    }

    private AlphaRig.Pose pose(int t) {
        AlphaRig.Pose pose = new AlphaRig.Pose();
        AlphaRig.act(pose, action(), t);
        return pose;
    }

    private Vec3 drum(int t) {
        return world(AlphaRig.drum(pose(t)));
    }

    /** A flat direction, so many degrees to its left of where the body faces. */
    private Vec3 heading(float left) {
        return Vec3.directionFromRotation(0F, yBodyRot - left);
    }

    private DamageSource source(ResourceKey<DamageType> type, Entity direct) {
        return new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                direct, this);
    }

    /** Full damage whatever hit it a moment ago; knockback is only ever what shove() gives. */
    private void strike(LivingEntity victim, float amount) {
        Vec3 motion = victim.getDeltaMovement();
        victim.invulnerableTime = 0;
        victim.hurt(source(ATTACK, this), amount);
        victim.setDeltaMovement(motion);
        victim.hurtMarked = true;
    }

    private void shove(LivingEntity victim, double force, double lift) {
        Vec3 away = victim.position().subtract(position()).multiply(1, 0, 1);
        away = away.lengthSqr() < 0.01 ? heading(0) : away.normalize();
        // Set outright, so knockback resistance cannot shrug it off.
        victim.setDeltaMovement(away.x * force, lift, away.z * force);
        victim.setOnGround(false);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
    }

    /** Who the eight rockets are for: what it is fighting, then whatever else is crowded near that or near itself. */
    private List<LivingEntity> marks() {
        List<LivingEntity> marks = new ArrayList<>();
        if (target == null || !target.isAlive()) return marks;
        marks.add(target);
        List<LivingEntity> near = new ArrayList<>(around(target.position(), AlphaSpec.ROCKET_SPREAD));
        for (LivingEntity other : around(position(), AlphaSpec.ROCKET_SPREAD)) {
            if (!near.contains(other)) near.add(other);
        }
        near.removeIf(e -> e == target || !e.isAlive() || distanceTo(e) > AlphaSpec.ROCKET_RANGE || !sees(e));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(target)));
        for (LivingEntity other : near) {
            if (marks.size() >= AlphaSpec.ROCKET_COUNT) break;
            marks.add(other);
        }
        return marks;
    }

    private void rocket(ServerLevel level, int t, int index) {
        if (index == 0) volley = marks();
        // Dealt out in turn, so two enemies get four each and eight get one each.
        LivingEntity mark = volley.isEmpty() ? null : volley.get(index % volley.size());
        if (mark == null || !mark.isAlive()) mark = target != null && target.isAlive() ? target : null;
        Vec3 from = world(AlphaRig.tube(pose(t), index));
        Vec3 to = mark != null ? mark.position().add(0, 0.6, 0) : aimPoint();
        // Rockets that share a target land in a tight cluster round it.
        if (volley.size() < AlphaSpec.ROCKET_COUNT) {
            double a = index * Math.PI / 4;
            to = to.add(Math.cos(a) * 0.8, 0, Math.sin(a) * 0.8);
        }
        if (mark != null) {
            Vec3 motion = new Vec3(mark.getX() - mark.xo, 0, mark.getZ() - mark.zo);
            to = to.add(motion.scale(Math.min(16, from.distanceTo(to) * 0.45)));
        }
        double distance = from.distanceTo(to);
        AlphaMissile missile = new AlphaMissile(TurretMod.ALPHA_MISSILE.get(), level);
        missile.launch(this, from, to, Math.max(0.5, distance * 0.08), 8 + (int) (distance * 0.45), false);
        level.addFreshEntity(missile);
    }

    private void nuke(ServerLevel level, int t) {
        Vec3 from = world(AlphaRig.leftHand(pose(t), 16F));
        Vec3 to = target != null && target.isAlive() ? target.position() : aimPoint();
        double distance = from.distanceTo(to);
        AlphaMissile missile = new AlphaMissile(TurretMod.ALPHA_MISSILE.get(), level);
        missile.launch(this, from, to, 3 + distance * 0.2, Mth.clamp(14 + (int) (distance * 0.4), 18, 36), true);
        level.addFreshEntity(missile);
    }

    /** Where a ray from the eyes stops: at a block, or at its full length. */
    private Vec3 ray(Vec3 from, Vec3 to) {
        HitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
    }

    private Vec3 eyes() {
        return position().add(heading(0).scale(1.2)).add(0, 90.6 * AlphaSpec.SCALE / 16.0, 0);
    }

    /** One pulse of the locked beam. */
    private void beam(ServerLevel level) {
        if (target == null || !target.isAlive()) return;
        Vec3 from = eyes(), at = target.getBoundingBox().getCenter();
        if (from.distanceTo(at) > AlphaSpec.BEAM_RANGE + 2 || ray(from, at).distanceToSqr(at) > 0.5) return;
        strike(target, AlphaSpec.BEAM_DAMAGE / AlphaSpec.BEAM_PULSES);
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 3, 0.2, 0.2, 0.2, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.08);
    }

    /** Everything the sweeping eyes passed over since last tick. */
    private void sweep(ServerLevel level, int t) {
        float to = AlphaSpec.sweepAngle(t), was = AlphaSpec.sweepAngle(t - 1);
        for (LivingEntity victim : around(position(), AlphaSpec.SWEEP_RANGE)) {
            if (swept.contains(victim.getId())) continue;
            float left = Mth.wrapDegrees(yBodyRot - yawTo(victim.position()));
            double spread = Math.toDegrees(Math.atan2(AlphaSpec.SWEEP_WIDTH * 0.5 + victim.getBbWidth() * 0.5, Math.max(1, flat(victim))));
            if (left > was + spread || left < to - spread || !sees(victim)) continue;
            swept.add(victim.getId());
            strike(victim, AlphaSpec.SWEEP_DAMAGE);
            victim.setRemainingFireTicks(60);
        }
        Vec3 way = heading(to);
        for (double r = 8; r <= 24; r += 4) {
            level.sendParticles(ParticleTypes.FLAME, getX() + way.x * r, getY() + 0.3, getZ() + way.z * r, 4, 0.4, 0.1, 0.4, 0.03);
        }
    }

    private void slam(ServerLevel level, Vec3 at) {
        Vec3 ground = new Vec3(at.x, getY(), at.z);
        for (LivingEntity victim : around(ground, AlphaSpec.SLAM_RADIUS)) {
            strike(victim, AlphaSpec.SLAM_DAMAGE);
            shove(victim, 2.6, 0.9);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, ground.y + 1, at.z, 3, 1.5, 0.3, 1.5, 0);
        level.sendParticles(ParticleTypes.LAVA, at.x, ground.y + 0.5, at.z, 60, 3, 0.3, 3, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, ground.y + 0.5, at.z, 160, 1, 0.3, 1, 0.4);
        dust(level, ground, 7, 240);
    }

    private void chest(ServerLevel level) {
        for (LivingEntity victim : around(position(), AlphaSpec.CHEST_RADIUS)) {
            strike(victim, AlphaSpec.CHEST_DAMAGE);
            shove(victim, 3.8, 0.9);
        }
        dust(level, position(), 5, 160);
    }

    private void flame(ServerLevel level, int t) {
        Vec3 from = world(AlphaRig.leftHand(pose(t), 22F));
        Vec3 way = heading(AlphaSpec.flameAngle(t));
        double cone = Math.cos(Math.toRadians(AlphaSpec.FLAME_CONE));
        for (LivingEntity victim : around(position(), AlphaSpec.FLAME_RANGE)) {
            Vec3 flat = victim.position().subtract(position()).multiply(1, 0, 1);
            if (flat.length() > 3 && flat.normalize().dot(way) < cone) continue;
            if (ray(from, victim.getBoundingBox().getCenter()).distanceToSqr(victim.getBoundingBox().getCenter()) > 0.5) continue;
            strike(victim, AlphaSpec.FLAME_DAMAGE);
            victim.setRemainingFireTicks(80);
        }
    }

    // ---------------- thrusters ----------------

    /** Picks somewhere to jump to, with a clear arc to it. */
    private boolean planLeap() {
        LivingEntity at = target;
        Vec3 from = position();
        for (int i = 0; i < 16; i++) {
            Vec3 wanted;
            if (at != null) { // right up to the target, on the near side of it
                double a = Math.atan2(from.z - at.getZ(), from.x - at.getX()) + (random.nextDouble() - 0.5) * (1 + i * 0.3);
                double r = 5 + random.nextDouble() * 3 + i * 0.4;
                wanted = new Vec3(at.getX() + Math.cos(a) * r, at.getY(), at.getZ() + Math.sin(a) * r);
            } else {
                double a = random.nextDouble() * Math.PI * 2;
                wanted = from.add(Math.cos(a) * 10, 0, Math.sin(a) * 10);
            }
            Vec3 flat = wanted.subtract(from);
            if (flat.horizontalDistance() > 40) wanted = from.add(flat.scale(40 / flat.horizontalDistance()));
            Vec3 floor = floor(wanted);
            if (floor == null || floor.distanceToSqr(from) < 36) continue;
            for (double height : new double[]{5, 9, 14, 20}) {
                if (clearArc(from, floor, height)) {
                    leapFrom = from;
                    leapTo = floor;
                    leapHeight = height;
                    facing = yawTo(floor);
                    setYRot(facing);
                    yBodyRot = yHeadRot = facing;
                    return true;
                }
            }
        }
        return false;
    }

    /** Solid ground near a spot with room for the whole body, or null. */
    private Vec3 floor(Vec3 near) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 8; dy >= -12; dy--) {
            pos.set(Mth.floor(near.x), Mth.floor(near.y) + dy, Mth.floor(near.z));
            if (!level().isLoaded(pos)) return null;
            if (level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()) continue;
            for (int up = 1; up <= 3; up++) { // it is wide: stand on whatever is highest under it
                Vec3 spot = new Vec3(near.x, pos.getY() + up, near.z);
                if (level().noCollision(this, getDimensions(getPose()).makeBoundingBox(spot))) return spot;
            }
            return null;
        }
        return null;
    }

    private static Vec3 arc(Vec3 from, Vec3 to, double height, double k) {
        return from.lerp(to, k).add(0, height * 4 * k * (1 - k), 0);
    }

    private boolean clearArc(Vec3 from, Vec3 to, double height) {
        // The ends are left out: brushing the ground it takes off from or lands on must not forbid the jump.
        for (int i = 4; i <= 20; i++) {
            AABB box = getDimensions(getPose()).makeBoundingBox(arc(from, to, height, i / 24.0).add(0, 0.05, 0));
            if (!level().noCollision(this, box)) return false;
        }
        return true;
    }

    private void leap(ServerLevel level, int t) {
        if (leapTo == null) {
            finish();
            return;
        }
        if (t < AlphaSpec.THRUST_LIFT || t > AlphaSpec.THRUST_LAND) return;
        setNoGravity(true);
        double k = (t - AlphaSpec.THRUST_LIFT) / (double) (AlphaSpec.THRUST_LAND - AlphaSpec.THRUST_LIFT);
        Vec3 next = arc(leapFrom, leapTo, leapHeight, WarRig.ramp((float) k, 0F, 1F) * 0.4 + k * 0.6);
        setPos(next.x, next.y, next.z);
        setDeltaMovement(Vec3.ZERO);
        fallDistance = 0;
        if (t == AlphaSpec.THRUST_LAND) land(level);
    }

    private void land(ServerLevel level) {
        if (leapTo == null) return;
        setPos(leapTo.x, leapTo.y, leapTo.z);
        setNoGravity(false);
        leapTo = null;
        // The touchdown half of the thruster recording, played here so it cannot be cut off with the ability.
        level.playSound(null, getX(), getY(), getZ(), TurretMod.ALPHA_LAND.get(), SoundSource.HOSTILE, 5F, 1F);
        for (LivingEntity victim : around(position(), 6)) shove(victim, 1.6, 0.5);
        dust(level, position(), 4, 180);
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 6, 2, 0.2, 2, 0);
    }

    // ---------------- Core Crush ----------------

    private void startCrush(ServerLevel level) {
        setNoGravity(false); // caught mid-jump, it drops where it is
        leapTo = null;
        getNavigation().stop();
        entityData.set(CRUSHED, true);
        entityData.set(ACTION, AlphaSpec.CRUSH);
        entityData.set(STARTED, (int) level.getGameTime());
        facing = yBodyRot;
        setRemainingFireTicks(0);
        removeAllEffects();
    }

    private void crush(ServerLevel level) {
        Vec3 at = position().add(heading(0).scale(2)).add(0, 4.5, 0);
        for (LivingEntity victim : around(position(), AlphaSpec.CRUSH_RADIUS)) {
            strike(victim, AlphaSpec.CRUSH_DAMAGE);
            shove(victim, 3.4, 1.0);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 2, 0.5, 0.5, 0.5, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 200, 0.3, 0.3, 0.3, 0.55);
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 40, 1, 1, 1, 0);
        dust(level, position(), 6, 200);
    }

    // ---------------- who is who ----------------

    /**
     * As a friend: hostile mobs, and anything else that has turned on a player or on it, never a player or
     * their own. As an enemy: players, their units, turrets and golems, and whatever has attacked it.
     */
    public boolean isEnemy(LivingEntity other) {
        if (other == this || !other.isAlive() || other.isInvulnerable()) return false;
        if (other instanceof Player player) return enemy && !player.isCreative() && !player.isSpectator();
        if (!(other instanceof Mob mob) || mob instanceof AlphaPredator) return false;
        if (enemy) {
            return mob instanceof Soldier || mob instanceof DropTrooper || mob instanceof WarStrider
                    || mob instanceof BehemothTank || mob instanceof WarMachine || mob instanceof TurretHull
                    || mob instanceof IronGolem || mob == grudge || mob.getTarget() == this;
        }
        TargetMode group = TargetMode.of(mob);
        return group == TargetMode.HOSTILE || group == TargetMode.NEUTRAL && mob.getTarget() != null
                && (mob.getTarget() instanceof Player || mob.getTarget() == this);
    }

    /** Monsters with nothing better to do come for it, so that it can stand between them and the players. */
    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(16))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    private List<LivingEntity> around(Vec3 at, float radius) {
        return level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius, 8, radius),
                e -> isEnemy(e) && Math.hypot(e.getX() - at.x, e.getZ() - at.z) <= radius);
    }

    private boolean valid(LivingEntity other) {
        return isEnemy(other) && other.level() == level() && distanceTo(other) <= 72;
    }

    private boolean sees(Entity other) {
        Vec3 from = position().add(0, 5.5, 0), at = other.getBoundingBox().getCenter();
        return level().clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                .getType() == HitResult.Type.MISS;
    }

    /** Whatever is nearest that it can see. */
    private LivingEntity findTarget() {
        LivingEntity best = null;
        double score = Double.MAX_VALUE;
        for (LivingEntity other : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(64, 24, 64), this::valid)) {
            if (other == ignored) continue;
            // Stays on what it is fighting unless something else is clearly the better choice.
            double value = distanceTo(other) + (sees(other) ? 0 : 100) - (other == target ? 9 : 0);
            if (value < score) {
                score = value;
                best = other;
            }
        }
        return best;
    }

    // ---------------- damage and death ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() == this) return false;
        boolean force = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY); // the kill command still works
        if (!force && (arriving() && !level().isClientSide || action() == AlphaSpec.CRUSH || crushDue)) return false;
        if (!enemy && source.getEntity() instanceof Player player && !player.isCreative()) return false;
        forced = force;
        boolean taken = super.hurt(source, amount);
        forced = false;
        if (taken && source.getEntity() instanceof LivingEntity attacker) grudge = attacker;
        return taken;
    }

    /** The first time it would fall to 1 health it stops there instead, and Core Crush begins. */
    @Override
    public void setHealth(float value) {
        if (ready && !level().isClientSide && !forced && !crushed() && value <= 1F) {
            value = 1F;
            crushDue = true;
        }
        super.setHealth(value);
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide && !dead) {
            entityData.set(ACTION, AlphaSpec.NONE);
            setNoGravity(false);
            level().playSound(null, getX(), getY() + 3, getZ(), TurretMod.ALPHA_DEATH.get(), SoundSource.HOSTILE, 5F, 1F);
        }
        super.die(source);
    }

    /** The whole collapse plays before the wreck is cleared away. */
    @Override
    protected void tickDeath() {
        deathTime++;
        if (!(level() instanceof ServerLevel level)) return;
        if (deathTime == (int) AlphaRig.COLLAPSE) {
            dust(level, position(), 4, 160);
            level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 2, getZ(), 8, 1.5, 1, 1.5, 0);
        }
        if (deathTime >= AlphaSpec.DEATH && !isRemoved()) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 80, 2.5, 0.5, 2.5, 0.02);
            remove(RemovalReason.KILLED);
        }
    }

    private void dust(ServerLevel level, Vec3 at, double spread, int count) {
        BlockState below = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (!below.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), at.x, at.y + 0.2, at.z, count,
                    spread / 2, 0.2, spread / 2, 0.2);
        }
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.3, at.z, count / 6, spread / 2, 0.2, spread / 2, 0.02);
    }

    public SoundEvent abilitySound(int action) {
        return switch (action) {
            case AlphaSpec.ROCKETS -> TurretMod.ALPHA_ROCKET.get();
            case AlphaSpec.BEAM -> TurretMod.ALPHA_BEAM.get();
            case AlphaSpec.SWEEP -> TurretMod.ALPHA_SWEEP.get();
            case AlphaSpec.SLAM -> TurretMod.ALPHA_SLAM.get();
            case AlphaSpec.CHEST -> TurretMod.ALPHA_CHEST.get();
            case AlphaSpec.FLAME -> TurretMod.ALPHA_FLAME.get();
            case AlphaSpec.THRUST -> TurretMod.ALPHA_THRUSTERS.get();
            case AlphaSpec.CRUSH -> TurretMod.ALPHA_CORE.get();
            case AlphaSpec.NUKE -> TurretMod.ALPHA_NUKE_THROW.get();
            default -> null;
        };
    }

    // ---------------- housekeeping ----------------

    // Its death is the recording played in die(); the game's own grunts would talk over it.
    @Override
    protected SoundEvent getDeathSound() { return null; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return net.minecraft.sounds.SoundEvents.IRON_GOLEM_HURT; }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public int getMaxFallDistance() { return 8; }

    @Override
    protected void doPush(Entity entity) {
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) { return distance < 160 * 160; }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(6, 5, 6); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Enemy", enemy);
        tag.putBoolean("Crushed", crushed() && action() != AlphaSpec.CRUSH);
        tag.putInt("Spawned", entityData.get(SPAWNED));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        // Read before the health is, so a saved Core Crush is not triggered a second time.
        enemy = tag.getBoolean("Enemy");
        entityData.set(CRUSHED, tag.getBoolean("Crushed"));
        entityData.set(SPAWNED, tag.getInt("Spawned"));
        super.readAdditionalSaveData(tag);
    }
}
