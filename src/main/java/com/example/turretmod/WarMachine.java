package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * War Machine X. One entity does everything: it waits out the countdown, falls from the sky, lands and
 * fights. The server picks one ability at a time and applies its damage; each client animates it from the
 * synced ability and the tick it began.
 */
public class WarMachine extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LAUNCH = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> GROUND = id(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ACTION = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STARTED = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> AIM = id(EntityDataSerializers.VECTOR3);
    private static final int LEASH = 32;

    private static <T> EntityDataAccessor<T> id(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(WarMachine.class, serializer);
    }

    private final int[] cooldowns = new int[WarSpec.COUNT];
    private BlockPos home;
    private UUID caller;
    private Mob target;
    private boolean struck;

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<WarMachine> clientTick = machine -> {};

    // Client animation
    public final WarGait gait = new WarGait();
    public boolean sawFall, sawImpact;

    public WarMachine(EntityType<? extends WarMachine> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, WarSpec.HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.ARMOR, 12)
                .add(Attributes.STEP_HEIGHT, 1.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LAUNCH, 0);
        builder.define(GROUND, 0F);
        builder.define(ACTION, WarSpec.NONE);
        builder.define(STARTED, 0);
        builder.define(AIM, new Vector3f(0, 2, 8));
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    /** Called where the beacon lands: the countdown starts now. */
    public void call(Vec3 ground, float yaw, Player player) {
        entityData.set(LAUNCH, (int) level().getGameTime());
        entityData.set(GROUND, (float) ground.y);
        home = BlockPos.containing(ground);
        caller = player == null ? null : player.getUUID();
        moveTo(ground.x, ground.y + WarSpec.DROP, ground.z, yaw, 0F);
        yBodyRot = yHeadRot = yaw;
        setNoGravity(true);
        noPhysics = true;
    }

    /** Ticks since the beacon went off. */
    public int age() {
        return (int) level().getGameTime() - entityData.get(LAUNCH);
    }

    public float ground() { return entityData.get(GROUND); }
    public boolean arriving() { return age() < WarSpec.READY; }
    public int action() { return entityData.get(ACTION); }
    public Vector3f aim() { return entityData.get(AIM); }

    public float actionAge(float partial) {
        return (int) level().getGameTime() - entityData.get(STARTED) + partial;
    }

    /** The angle up to what is being attacked, seen from the guns. */
    public float elevation() {
        Vector3f aim = aim();
        double flat = Math.max(1, Math.hypot(aim.x, aim.z));
        double from = action() == WarSpec.RAIL ? WarRig.RAIL_Y / 16.0 : 3.2;
        return Mth.clamp((float) Math.toDegrees(Math.atan2(aim.y - from, flat)), -35F, 30F);
    }

    @Override
    public int getMaxHeadYRot() { return 60; }

    @Override
    public int getHeadRotSpeed() { return 8; }

    // ---------------- arrival ----------------

    @Override
    public void tick() {
        super.tick();
        int age = age();
        boolean coming = age < WarSpec.LANDED;
        if (coming) {
            noPhysics = true;
            setNoGravity(true);
            setDeltaMovement(Vec3.ZERO);
            setPos(getX(), ground() + WarSpec.height(age), getZ());
        } else if (noPhysics || isNoGravity()) {
            noPhysics = false;
            setNoGravity(false);
            setPos(getX(), ground(), getZ());
        }
        if (level().isClientSide) {
            gait.update(getX(), getY(), getZ(), yBodyRot, getX() - xo, getZ() - zo, this::floor);
            clientTick.accept(this);
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (age < WarSpec.COUNTDOWN && age % 20 == 0 && caller != null
                && level.getPlayerByUUID(caller) instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("message.turretmod.war_countdown",
                    (WarSpec.COUNTDOWN - age + 19) / 20), true);
        }
        if (!struck && !coming) land(level);
    }

    /** The shockwave of its arrival: hurts and throws hostile mobs. Blocks, players and friends are left alone. */
    private void land(ServerLevel level) {
        struck = true;
        level.playSound(null, getX(), getY(), getZ(), TurretMod.WAR_LAND.get(), SoundSource.BLOCKS, 8F, 1F);
        for (Mob mob : around(WarSpec.LANDING_RADIUS)) {
            float near = (float) (1 - distanceTo(mob) / (WarSpec.LANDING_RADIUS * 1.5));
            strike(mob, damageSources().mobAttack(this), WarSpec.LANDING_DAMAGE * Math.max(0.3F, near));
            shove(mob, 2.4F * near, 0.45F * near);
        }
        dust(level, getX(), getY(), getZ(), 4.0, 140);
    }

    private void dust(ServerLevel level, double x, double y, double z, double spread, int count) {
        BlockState below = level.getBlockState(BlockPos.containing(x, y - 0.5, z));
        if (!below.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), x, y + 0.2, z, count,
                    spread / 2, 0.2, spread / 2, 0.2);
        }
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.3, z, count / 5, spread / 2, 0.2, spread / 2, 0.02);
    }

    // ---------------- thinking ----------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        if (arriving()) return;
        for (int i = 1; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;

        if (target != null && (!target.isAlive() || !isEnemy(target))) target = null;
        if (tickCount % 10 == 0 && action() == WarSpec.NONE) target = findTarget();
        if (target == null && tickCount % 10 == 0) target = findTarget();
        if (tickCount % 20 == 0) {
            drawAggro(level);
            if (target == null && getHealth() < getMaxHealth() && hurtTime == 0) heal(4F);
        }

        if (action() != WarSpec.NONE) {
            perform(level);
            return;
        }
        if (target == null) {
            patrol();
            return;
        }
        double distance = distanceTo(target);
        boolean sees = sees(target);
        getLookControl().setLookAt(target, 10F, 30F);
        List<Mob> close = around(WarSpec.STOMP_RADIUS);
        double nearest = close.stream().mapToDouble(this::distanceTo).min().orElse(distance);
        int next = sees || !close.isEmpty()
                ? WarSpec.choose(cooldowns, distance, nearest, close.size(), target.getMaxHealth()) : WarSpec.NONE;
        if (next != WarSpec.NONE) {
            if (face(target.position())) begin(level, next);
        } else if (!sees || distance > WarSpec.FLAME_RANGE - 3) {
            if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
        } else {
            getNavigation().stop();
        }
    }

    /** Turns the whole body towards a point when standing; true once near enough to start. */
    private boolean face(Vec3 at) {
        float wanted = (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90F;
        if (Math.abs(Mth.wrapDegrees(wanted - yBodyRot)) <= 20F) return true;
        getNavigation().stop();
        turnTowards(wanted, 9F);
        return false;
    }

    private void turnTowards(float yaw, float step) {
        setYRot(Mth.approachDegrees(yBodyRot, yaw, step));
        yBodyRot = yHeadRot = getYRot();
    }

    private void begin(ServerLevel level, int action) {
        getNavigation().stop();
        cooldowns[action] = WarSpec.cooldown(action); // counted from the start of the ability
        entityData.set(ACTION, action);
        entityData.set(STARTED, (int) level.getGameTime());
        aimAt(target);
        SoundEvent sound = action == WarSpec.RAIL ? TurretMod.WAR_RAIL_CHARGE.get()
                : action == WarSpec.PUNCH ? TurretMod.WAR_PUNCH.get() : null;
        if (sound != null) level.playSound(null, getX(), getY() + 3, getZ(), sound, SoundSource.BLOCKS, 3F, 1F);
    }

    private void aimAt(Mob mob) {
        Vec3 at = mob.getBoundingBox().getCenter().subtract(position());
        entityData.set(AIM, new Vector3f((float) at.x, (float) at.y, (float) at.z));
    }

    /** One tick of whatever ability is running. Nothing else starts until it ends. */
    private void perform(ServerLevel level) {
        int action = action(), t = (int) actionAge(0F);
        if (t >= WarSpec.duration(action)) {
            entityData.set(ACTION, WarSpec.NONE);
            return;
        }
        // Follows the target until the blow is committed.
        boolean committed = action == WarSpec.PUNCH && t >= 17 || action == WarSpec.STOMP
                || action == WarSpec.RAIL && t > WarSpec.RAIL_FIRE;
        if (!committed && target != null) {
            aimAt(target);
            turnTowards((float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90F,
                    action == WarSpec.RAIL ? 5F : 8F);
        } else {
            yHeadRot = yBodyRot = getYRot();
        }
        if (action == WarSpec.FLAME) {
            if (target != null && distanceTo(target) > 6) getNavigation().moveTo(target, 0.6);
            else getNavigation().stop();
            if (t >= WarSpec.FLAME_FROM && t < WarSpec.duration(action) - 8) {
                if (t % 16 == WarSpec.FLAME_FROM % 16) {
                    level.playSound(null, getX(), getY() + 3, getZ(), TurretMod.WAR_FLAME.get(), SoundSource.BLOCKS, 2.5F, 1F);
                }
                if (t % WarSpec.FLAME_EVERY == 0) burn(level, t);
            }
            return;
        }
        getNavigation().stop();
        if (action == WarSpec.PUNCH && t == WarSpec.PUNCH_HIT) punch(level);
        else if (action == WarSpec.STOMP && t == WarSpec.STOMP_HIT) stomp(level);
        else if (action == WarSpec.ROCKETS) {
            int i = t - WarSpec.ROCKET_FIRST;
            if (i >= 0 && i % WarSpec.ROCKET_GAP == 0 && i / WarSpec.ROCKET_GAP < WarSpec.ROCKET_COUNT) {
                rocket(level, t, i / WarSpec.ROCKET_GAP);
            }
        } else if (action == WarSpec.RAIL && t == WarSpec.RAIL_FIRE) {
            railguns(level, t);
        }
    }

    // ---------------- the five abilities ----------------

    /** Where the ability's pose puts a point of the model, in the world. */
    private Vec3 world(float[] model) {
        double yaw = Math.toRadians(yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
        return position().add((model[0] * cos - model[2] * sin) / 16.0, model[1] / 16.0,
                (model[0] * sin + model[2] * cos) / 16.0);
    }

    private WarRig.Pose pose(int t) {
        WarRig.Pose pose = new WarRig.Pose();
        WarRig.act(pose, action(), t, elevation());
        return pose;
    }

    private Vec3 aimPoint() {
        Vector3f aim = aim();
        return position().add(aim.x, aim.y, aim.z);
    }

    private void burn(ServerLevel level, int t) {
        Vec3 from = world(WarRig.nozzle(pose(t)));
        Vec3 way = aimPoint().subtract(from).normalize();
        for (Mob mob : around(WarSpec.FLAME_RANGE + 2)) {
            Vec3 to = mob.getBoundingBox().getCenter().subtract(from);
            double length = to.length();
            if (length > WarSpec.FLAME_RANGE || length > 2.5 && to.scale(1 / length).dot(way) < WarSpec.FLAME_CONE) continue;
            if (level.clip(new ClipContext(from, from.add(to), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                    .getType() != HitResult.Type.MISS) continue;
            strike(mob, damageSources().mobAttack(this), WarSpec.FLAME_DAMAGE);
            mob.setRemainingFireTicks(80);
        }
    }

    private void punch(ServerLevel level) {
        Vec3 ahead = Vec3.directionFromRotation(0, yBodyRot);
        for (Mob mob : around(WarSpec.PUNCH_REACH)) {
            Vec3 to = mob.position().subtract(position()).multiply(1, 0, 1);
            if (to.length() > 2 && to.normalize().dot(ahead) < 0.2) continue;
            strike(mob, damageSources().mobAttack(this), WarSpec.PUNCH_DAMAGE);
            shove(mob, WarSpec.PUNCH_KNOCKBACK, 0.55F);
            level.sendParticles(ParticleTypes.EXPLOSION, mob.getX(), mob.getY(0.6), mob.getZ(), 1, 0, 0, 0, 0);
        }
        Vec3 at = position().add(ahead.scale(3));
        dust(level, at.x, at.y, at.z, 2.0, 30);
    }

    /** Slowness only: no damage and no knockback. */
    private void stomp(ServerLevel level) {
        for (Mob mob : around(WarSpec.STOMP_RADIUS)) {
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, WarSpec.SLOW_TICKS, WarSpec.SLOW_LEVEL), this);
        }
        level.playSound(null, getX(), getY(), getZ(), TurretMod.WAR_LAND.get(), SoundSource.BLOCKS, 3F, 1.35F);
        BlockState below = level.getBlockState(BlockPos.containing(getX(), getY() - 0.5, getZ()));
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI / 20;
            for (double r : new double[]{3, WarSpec.STOMP_RADIUS - 1}) {
                double x = getX() + Math.cos(a) * r, z = getZ() + Math.sin(a) * r;
                if (!below.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), x, getY() + 0.15, z, 3, 0.2, 0.05, 0.2, 0.1);
                if (i % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, x, getY() + 0.25, z, 1, 0.1, 0, 0.1, 0.02);
            }
        }
    }

    private void rocket(ServerLevel level, int t, int index) {
        if (target == null) target = findTarget();
        Vec3 from = world(WarRig.podMouth(pose(t), index % 2, index / 2));
        Vec3 to = target != null ? target.position().add(0, 0.4, 0) : aimPoint();
        if (target != null) {
            Vec3 motion = new Vec3(target.getX() - target.xo, 0, target.getZ() - target.zo);
            to = to.add(motion.scale(Math.min(20, 5 + position().distanceTo(to) * 0.4)));
        }
        double distance = Math.hypot(to.x - from.x, to.z - from.z), apex = Math.max(1, distance * 0.12);
        if (!ArtilleryBlockEntity.clear(level, from, to, apex, 1.5)) apex = distance * 0.02;
        ArtilleryShell rocket = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        rocket.setKind(ArtilleryShell.ROCKET);
        rocket.launch(from, to, apex, 5 + (int) (distance * 0.4), WarSpec.ROCKET_DAMAGE,
                TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit());
        level.addFreshEntity(rocket);
        level.playSound(null, from.x, from.y, from.z, TurretMod.ROCKET_LAUNCH.get(), SoundSource.BLOCKS, 2F, 0.85F);
    }

    /** Both guns at once, one shot each, meeting on the target. A wall stops them. */
    private void railguns(ServerLevel level, int t) {
        WarRig.Pose pose = pose(t - 1); // before the kick
        Vec3 aim = aimPoint();
        Vec3 end = aim;
        for (int side = 0; side < 2; side++) {
            Vec3 from = world(WarRig.railMuzzle(pose, side));
            HitResult wall = level.clip(new ClipContext(from, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (wall.getType() != HitResult.Type.MISS) {
                end = wall.getLocation();
                continue;
            }
            if (target != null && target.isAlive()) {
                strike(target, damageSources().mobAttack(this), WarSpec.RAIL_DAMAGE);
                target.setRemainingFireTicks(60);
            }
        }
        Vec3 offset = end.subtract(position());
        entityData.set(AIM, new Vector3f((float) offset.x, (float) offset.y, (float) offset.z));
        level.playSound(null, getX(), getY() + 5, getZ(), TurretMod.WAR_RAIL_FIRE.get(), SoundSource.BLOCKS, 6F, 1F);
    }

    // ---------------- shared ----------------

    private void strike(Mob mob, DamageSource source, float amount) {
        Vec3 motion = mob.getDeltaMovement();
        mob.invulnerableTime = 0;
        mob.hurt(source, amount);
        mob.setDeltaMovement(motion); // knockback is only ever what shove() gives
    }

    private void shove(Mob mob, float force, float lift) {
        mob.knockback(force, getX() - mob.getX(), getZ() - mob.getZ());
        mob.setDeltaMovement(mob.getDeltaMovement().add(0, lift, 0));
        mob.hurtMarked = true;
    }

    private boolean isEnemy(Mob mob) {
        if (mob == this || mob instanceof Soldier || mob instanceof DropTrooper || mob instanceof WarStrider
                || mob instanceof BehemothTank || mob instanceof WarMachine || mob instanceof TurretHull
                || !mob.isAlive() || mob.isInvulnerable()) return false;
        TargetMode group = TargetMode.of(mob);
        if (group == TargetMode.HOSTILE) return true;
        return group == TargetMode.NEUTRAL && (mob.getTarget() instanceof Player || mob.getTarget() == this
                || mob.getTarget() instanceof Soldier);
    }

    private List<Mob> around(float radius) {
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(radius, 4, radius),
                mob -> isEnemy(mob) && distanceTo(mob) <= radius);
    }

    private boolean sees(Entity other) {
        return level().clip(new ClipContext(position().add(0, 4.5, 0), other.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private Mob findTarget() {
        float range = WarSpec.RAIL_RANGE;
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(range, 16, range), mob -> isEnemy(mob)
                        && distanceTo(mob) <= range
                        && (home == null || mob.distanceToSqr(Vec3.atCenterOf(home)) < (LEASH + range) * (LEASH + range)))
                .stream().sorted(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))).limit(12)
                .filter(this::sees).findFirst().orElse(null);
    }

    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(16))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    private void patrol() {
        if (home == null || tickCount % 20 != 0) return;
        if (distanceToSqr(Vec3.atCenterOf(home)) > 12 * 12) {
            getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
        } else if (getNavigation().isDone() && random.nextInt(10) == 0) {
            getNavigation().moveTo(home.getX() + random.nextInt(17) - 8, home.getY(),
                    home.getZ() + random.nextInt(17) - 8, 0.6);
        }
    }

    // ---------------- damage and death ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && !player.isCreative()) return false;
        if (source.getEntity() == this || age() < WarSpec.LANDED && source.getEntity() != null) return false;
        return super.hurt(source, amount);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source) || age() < WarSpec.LANDED && source.getEntity() == null
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        playSound(TurretMod.ROCKET_EXPLODE.get(), 4F, 0.5F);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(Entity entity) {
        if (!arriving() && !(entity instanceof WarMachine)) entity.push(this);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.IRON_GOLEM_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.IRON_GOLEM_DEATH; }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3, 2, 3);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192 * 192;
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    /** The top of whatever a foot would land on in this column, searched around the given height. */
    private double floor(double x, double z, double near) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(near + 1.5); y >= Mth.floor(near - 3); y--) {
            pos.set(Mth.floor(x), y, Mth.floor(z));
            var shape = level().getBlockState(pos).getCollisionShape(level(), pos);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top <= near + 1.6) return top;
        }
        return near;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Launch", entityData.get(LAUNCH));
        tag.putFloat("Ground", ground());
        tag.putBoolean("Struck", struck);
        tag.putIntArray("Cooldowns", cooldowns);
        if (home != null) tag.putLong("Home", home.asLong());
        if (caller != null) tag.putUUID("Caller", caller);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(LAUNCH, tag.getInt("Launch"));
        entityData.set(GROUND, tag.getFloat("Ground"));
        struck = tag.getBoolean("Struck");
        int[] saved = tag.getIntArray("Cooldowns");
        System.arraycopy(saved, 0, cooldowns, 0, Math.min(saved.length, cooldowns.length));
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
        if (tag.hasUUID("Caller")) caller = tag.getUUID("Caller");
    }
}
