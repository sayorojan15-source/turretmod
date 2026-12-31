package com.example.turretmod;

import net.minecraft.world.damagesource.DamageType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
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
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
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
    private static final EntityDataAccessor<Boolean> FIRING = id(EntityDataSerializers.BOOLEAN);
    private static final int LEASH = 32;
    /** The plasma beams' own damage, which armour and enchantments do not stop and witches cannot shrug off. */
    private static final ResourceKey<DamageType> PLASMA_DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "war_plasma"));

    private static <T> EntityDataAccessor<T> id(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(WarMachine.class, serializer);
    }

    private final int[] cooldowns = new int[WarSpec.COUNT];
    private BlockPos home;
    private UUID caller;
    private Mob target;
    private boolean struck, warned;
    private int shields, dancing; // a bit for each Shield Twerk danced and not yet ready again; the one under way
    private final long[] spoke = new long[WarSpec.VO_LINES + 1];
    private int held;

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<WarMachine> clientTick = machine -> {};

    // Client animation
    public final WarAnim anim = new WarAnim();
    public boolean sawFall, sawImpact, saidCoords, saidIntro, saidOnline;
    public int voiceUntil, lastStep, heardAction, heardAge;
    private static final byte SPOKE = 101, DANCING = 102;
    public int flameTicks, flameGap; // client: how long the flamethrower has been heard
    public boolean heardDeath; // client: the death recording has been started
    private int clientAge = -1, actionClock, seenAction, seenStarted = Integer.MIN_VALUE;

    public WarMachine(EntityType<? extends WarMachine> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        // It does not walk into what would cook it.
        setPathfindingMalus(PathType.LAVA, -1F);
        setPathfindingMalus(PathType.DAMAGE_FIRE, -1F);
        setPathfindingMalus(PathType.DANGER_FIRE, 16F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, WarSpec.HEALTH)
                .add(Attributes.MOVEMENT_SPEED, WarSpec.SPEED)
                .add(Attributes.FOLLOW_RANGE, 64)
                // The most the game allows: armour stops at 30, and with full toughness that takes 80% off hits.
                .add(Attributes.ARMOR, 30)
                .add(Attributes.ARMOR_TOUGHNESS, 20)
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
        builder.define(FIRING, false);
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

    /** Ticks since the beacon went off. The client counts for itself, so clock corrections cannot stutter it. */
    public int age() {
        if (level().isClientSide && clientAge >= 0) return clientAge;
        return (int) level().getGameTime() - entityData.get(LAUNCH);
    }

    public float ground() { return entityData.get(GROUND); }
    public boolean arriving() { return age() < WarSpec.READY; }
    public int action() { return entityData.get(ACTION); }
    public Vector3f aim() { return entityData.get(AIM); }
    /** Whether the flamethrower is actually alight: only while it faces something in reach. */
    public boolean firing() { return entityData.get(FIRING); }

    public float actionAge(float partial) {
        if (level().isClientSide) return actionClock + partial;
        return (int) level().getGameTime() - entityData.get(STARTED) + partial;
    }

    private void clientClocks() {
        int real = (int) level().getGameTime() - entityData.get(LAUNCH);
        clientAge = clientAge < 0 || Math.abs(real - clientAge - 1) > 30 ? Math.max(0, real) : clientAge + 1;
        int moved = entityData.get(STARTED) - seenStarted;
        if (action() == seenAction && moved >= 0 && moved <= 10) {
            // While it holds a shot the start slides along; the animation stays put instead of jumping.
            seenStarted += moved;
            actionClock = Math.max(0, actionClock + 1 - moved);
        } else {
            seenStarted = entityData.get(STARTED);
            seenAction = action();
            actionClock = Math.max(0, (int) level().getGameTime() - seenStarted);
            // Its recording starts when this client learns of it, so the dance starts there too.
            if ((seenAction == WarSpec.SHIELD || seenAction == WarSpec.PLASMA) && actionClock < 20) actionClock = 0;
        }
    }

    /** The angle up to what is being attacked, seen from the guns. */
    public float elevation() {
        Vector3f aim = aim();
        double flat = Math.max(1, Math.hypot(aim.x, aim.z));
        double from = action() == WarSpec.RAIL || action() == WarSpec.PLASMA ? WarRig.RAIL_Y / 16.0 : 3.2;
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
        if (level().isClientSide) clientClocks();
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
            double yaw = Math.toRadians(yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
            float walked = (float) Math.hypot(getX() - xo, getZ() - zo);
            if ((getZ() - zo) * cos - (getX() - xo) * sin < -0.01) walked = -walked; // backing away
            anim.tick(walked, Mth.wrapDegrees(yBodyRot - yBodyRotO),
                    Mth.wrapDegrees(yHeadRot - yBodyRot), age - WarSpec.LANDED, action(), actionClock, elevation(),
                    tickCount, (x, z) -> (float) ((floor(getX() + (x * cos - z * sin) / 16.0,
                            getZ() + (x * sin + z * cos) / 16.0, getY()) - getY()) * 16));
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

    private void voice(ServerLevel level, SoundEvent line) {
        level.playSound(null, getX(), getY() + 4, getZ(), line, SoundSource.VOICE, 4F, 1F);
        level.broadcastEntityEvent(this, SPOKE); // the theme turns itself down while it talks
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == SPOKE) voiceUntil = tickCount + 66;
        else if (id == DANCING) voiceUntil = tickCount + WarSpec.duration(WarSpec.SHIELD);
        else super.handleEntityEvent(id);
    }

    private void say(ServerLevel level, int which, SoundEvent line) {
        if (WarSpec.speak(which, level.getGameTime(), spoke)) voice(level, line);
    }

    /** The shockwave of its arrival: hurts and throws hostile mobs. Blocks, players and friends are left alone. */
    private void land(ServerLevel level) {
        struck = true;
        level.playSound(null, getX(), getY(), getZ(), TurretMod.WAR_LAND.get(), SoundSource.BLOCKS, 0.65F, 1F); // under the voiceline
        spoke[WarSpec.VO_LINES] = level.getGameTime(); // nothing talks over "War Machine online"
        for (Mob mob : around(WarSpec.LANDING_RADIUS)) {
            float near = (float) (1 - distanceTo(mob) / (WarSpec.LANDING_RADIUS * 1.5));
            strike(mob, damageSources().mobAttack(this), WarSpec.LANDING_DAMAGE * Math.max(0.3F, near));
            shove(mob, 3F * near, 0.7F * near);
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
        // Looks again often, and mid-ability too when something has got right up to it.
        if (tickCount % 5 == 0 && (action() == WarSpec.NONE || action() == WarSpec.FLAME || target == null)) {
            target = findTarget();
        }
        if (tickCount % 20 == 0) {
            drawAggro(level);
            // Repairs itself whenever it has some breathing room.
            if (getHealth() < getMaxHealth() && hurtTime == 0 && around(8F).isEmpty()) heal(WarSpec.REPAIR);
            if (warned && getHealth() > getMaxHealth() * 0.8F) warned = false;
        }
        shields = WarSpec.shieldRearm(shields, getHealth(), getMaxHealth());

        // Comes before everything else, target or none; only the flamethrower is dropped for it.
        int due = WarSpec.shieldDue(shields, getHealth(), getMaxHealth());
        if (due >= 0 && (action() == WarSpec.NONE || action() == WarSpec.FLAME)) {
            if (action() == WarSpec.FLAME) finish();
            dancing = due;
            shields |= 1 << due;
            begin(level, WarSpec.SHIELD);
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
        boolean low = getHealth() < getMaxHealth() * WarSpec.LOW_HEALTH;
        int next = sees || !close.isEmpty()
                ? WarSpec.choose(cooldowns, distance, nearest, close.size(), target.getMaxHealth()) : WarSpec.NONE;
        // Badly hurt or hemmed in, it clears the space first.
        if (cooldowns[WarSpec.STOMP] <= 0 && nearest <= WarSpec.STOMP_RADIUS - 1 && (low || close.size() >= 4)) {
            next = WarSpec.STOMP;
        }
        if (next != WarSpec.NONE) {
            // The stomp hits all round; everything else waits until the body has come round to the target.
            float within = next == WarSpec.PUNCH ? WarSpec.AIM_MELEE : WarSpec.AIM_RANGED;
            if (next == WarSpec.STOMP || face(target.position(), within)) begin(level, next);
            else keepDistance();
        } else if (!keepDistance()) {
            if (!sees || distance > WarSpec.FLAME_RANGE - 3) {
                if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
                face(target.position(), 5F);
            }
        }
    }

    /**
     * Backs away from whatever is crowding it, still facing the fight. It gives more room when badly hurt or
     * from a creeper. True while it is doing so.
     */
    private boolean keepDistance() {
        boolean low = getHealth() < getMaxHealth() * WarSpec.LOW_HEALTH;
        float space = low ? WarSpec.SPACE * 2 : WarSpec.SPACE;
        Vec3 push = Vec3.ZERO;
        for (Mob mob : around(space + 3)) {
            float wants = mob instanceof Creeper ? space + 3 : space;
            // Something it is about to punch is left where it is.
            if (distanceTo(mob) > wants || !low && !(mob instanceof Creeper) && cooldowns[WarSpec.PUNCH] <= 0) continue;
            Vec3 from = position().subtract(mob.position()).multiply(1, 0, 1);
            if (from.lengthSqr() > 0.01) push = push.add(from.normalize().scale(1.0 / Math.max(1, from.length())));
        }
        if (push.lengthSqr() < 1.0E-4 || !onGround()) return false;
        Vec3 way = push.normalize();
        // Straight back if that is safe, otherwise round to one side or the other.
        for (float turn : new float[]{0F, 50F, -50F, 95F, -95F}) {
            Vec3 step = way.yRot(turn * Mth.DEG_TO_RAD);
            if (!safe(position().add(step.scale(2.0)))) continue;
            getNavigation().stop();
            setDeltaMovement(step.x * WarSpec.BACK_SPEED, getDeltaMovement().y, step.z * WarSpec.BACK_SPEED);
            if (target != null) turnTowards(yawTo(target.position()), 9F);
            return true;
        }
        return false;
    }

    /** Room to stand there, ground within a short drop, no lava or fire, and not too far from where it was called. */
    private boolean safe(Vec3 at) {
        if (home != null && at.distanceToSqr(Vec3.atCenterOf(home)) > LEASH * LEASH) return false;
        if (!level().noCollision(this, getBoundingBox().move(at.subtract(position())).move(0, 1.2, 0))) return false;
        BlockPos pos = BlockPos.containing(at.x, at.y + 0.1, at.z);
        for (int down = 0; down <= 3; down++) {
            BlockState state = level().getBlockState(pos.below(down));
            if (state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE)) return false;
            if (!state.getCollisionShape(level(), pos.below(down)).isEmpty()) return true;
        }
        return false;
    }

    /** Turns the whole body towards a point when standing; true once near enough to start. */
    private boolean face(Vec3 at, float within) {
        float wanted = yawTo(at);
        if (Math.abs(Mth.wrapDegrees(wanted - yBodyRot)) <= within) return true;
        getNavigation().stop();
        turnTowards(wanted, 9F);
        return false;
    }

    private float yawTo(Vec3 at) {
        return (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90F;
    }

    /** Whether there is a living target in view, with the body turned to it and the guns able to reach its height. */
    private boolean onTarget(float within) {
        if (target == null || !target.isAlive() || !sees(target)) return false;
        Vec3 at = target.getBoundingBox().getCenter().subtract(position());
        double flat = Math.max(1, Math.hypot(at.x, at.z));
        double pitch = Math.toDegrees(Math.atan2(at.y - 4.5, flat));
        return pitch > -40 && pitch < 35 && Math.abs(Mth.wrapDegrees(yawTo(target.position()) - yBodyRot)) <= within;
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
        held = 0;
        if (target != null) aimAt(target);
        if (action == WarSpec.SHIELD) {
            level.broadcastEntityEvent(this, DANCING); // the theme makes room for it
            spoke[WarSpec.VO_LINES] = level.getGameTime() + 60; // and no line talks over it
        }
        SoundEvent sound = action == WarSpec.PUNCH ? TurretMod.WAR_PUNCH.get() : null;
        if (sound != null) level.playSound(null, getX(), getY() + 3, getZ(), sound, SoundSource.BLOCKS, 4F, 1F);
        if (action == WarSpec.PUNCH) say(level, WarSpec.VO_PUNCH, TurretMod.WAR_VO_PUNCH.get());
        else if (action == WarSpec.STOMP) say(level, WarSpec.VO_STOMP, TurretMod.WAR_VO_STOMP.get());
    }

    private void aimAt(Mob mob) {
        Vec3 at = mob.getBoundingBox().getCenter().subtract(position());
        entityData.set(AIM, new Vector3f((float) at.x, (float) at.y, (float) at.z));
    }

    /** One tick of whatever ability is running. Nothing else starts until it ends. */
    private void perform(ServerLevel level) {
        int action = action(), t = (int) actionAge(0F);
        if (t >= WarSpec.duration(action)) {
            if (action == WarSpec.SHIELD) heal(WarSpec.SHIELD_HEAL);
            finish();
            return;
        }
        if (action == WarSpec.SHIELD) {
            getNavigation().stop();
            yHeadRot = yBodyRot = getYRot();
            return;
        }
        if (action == WarSpec.PLASMA) {
            plasma(level, t);
            return;
        }
        // Follows the target until the blow is committed.
        boolean committed = action == WarSpec.PUNCH && t >= 17 || action == WarSpec.STOMP;
        if (!committed && target != null) {
            aimAt(target);
            turnTowards(yawTo(target.position()), action == WarSpec.RAIL ? 6F : 8F);
        } else {
            yHeadRot = yBodyRot = getYRot();
        }
        if (action == WarSpec.FLAME) {
            // Keeps the trigger down for as long as nothing better is ready: the start time slides along with it.
            if (t == WarSpec.FLAME_HOLD && firing() && stillFlaming()) {
                entityData.set(STARTED, entityData.get(STARTED) + 1);
            }
            if (!keepDistance()) {
                if (target != null && distanceTo(target) > WarSpec.FLAME_RANGE - 5) getNavigation().moveTo(target, 0.7);
                else getNavigation().stop();
            }
            boolean alight = t >= WarSpec.FLAME_FROM && t < WarSpec.duration(action) - 8
                    && onTarget(WarSpec.AIM_FLAME) && distanceTo(target) <= WarSpec.FLAME_RANGE + 1;
            boolean was = firing();
            entityData.set(FIRING, alight);
            if (alight) {
                if (!was) say(level, WarSpec.VO_BURN, TurretMod.WAR_VO_BURN.get());
                if (tickCount % WarSpec.FLAME_EVERY == 0) burn(level, t);
            }
            return;
        }
        getNavigation().stop();
        if (action == WarSpec.PUNCH && t == WarSpec.PUNCH_HIT) punch(level);
        else if (action == WarSpec.STOMP && t == WarSpec.STOMP_HIT) stomp(level);
        else if (action == WarSpec.ROCKETS) {
            for (int i = 0; i < WarSpec.ROCKET_COUNT; i++) {
                int at = WarSpec.ROCKET_FIRST + i * WarSpec.ROCKET_GAP;
                if (t == at - 3 && !onTarget(WarSpec.AIM_RANGED)) hold(level, action, i == 0);
                else if (t == at && onTarget(WarSpec.AIM_FIRE)) rocket(level, t, i);
            }
        } else if (action == WarSpec.RAIL) {
            for (int i = 0; i < 2; i++) {
                int at = WarSpec.RAIL_FIRE + i * WarSpec.RAIL_GAP;
                if (t != at) continue;
                if (!onTarget(WarSpec.AIM_RANGED)) hold(level, action, i == 0);
                else railguns(level, t);
            }
        }
    }

    /** Whether the flamethrower would still be the pick if it were choosing now. */
    private boolean stillFlaming() {
        if (target == null || !target.isAlive() || !sees(target)) return false;
        double distance = distanceTo(target);
        List<Mob> close = around(WarSpec.STOMP_RADIUS);
        double nearest = close.stream().mapToDouble(this::distanceTo).min().orElse(distance);
        boolean pressed = getHealth() < getMaxHealth() * WarSpec.LOW_HEALTH || close.size() >= 4;
        if (cooldowns[WarSpec.STOMP] <= 0 && nearest <= WarSpec.STOMP_RADIUS - 1 && pressed) return false;
        return WarSpec.choose(cooldowns, distance, nearest, close.size(), target.getMaxHealth()) == WarSpec.FLAME;
    }

    private void finish() {
        entityData.set(ACTION, WarSpec.NONE);
        entityData.set(FIRING, false);
    }

    /** Freezes the animation just short of a shot while it turns, and gives up if it cannot get a line on anything. */
    private void hold(ServerLevel level, int action, boolean nothingFired) {
        if (target == null || !target.isAlive() || !sees(target)) target = findTarget();
        if (++held <= WarSpec.HOLD_MOST && target != null) {
            entityData.set(STARTED, entityData.get(STARTED) + 1);
            return;
        }
        if (nothingFired) cooldowns[action] = 100; // not wasted
        finish();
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
            strike(mob, damageSources().indirectMagic(this, this), WarSpec.PUNCH_DAMAGE); // armour is no help
            // Sends them flying: set outright, so knockback resistance cannot shrug it off.
            Vec3 away = to.lengthSqr() < 0.01 ? ahead : to.normalize();
            mob.setDeltaMovement(away.x * WarSpec.PUNCH_KNOCKBACK, WarSpec.PUNCH_LIFT, away.z * WarSpec.PUNCH_KNOCKBACK);
            mob.setOnGround(false);
            mob.hasImpulse = true;
            mob.hurtMarked = true;
            level.sendParticles(ParticleTypes.EXPLOSION, mob.getX(), mob.getY(0.6), mob.getZ(), 1, 0, 0, 0, 0);
        }
        Vec3 at = position().add(ahead.scale(3));
        dust(level, at.x, at.y, at.z, 2.0, 30);
    }

    /** Heavy damage, Slowness and a small shove. */
    private void stomp(ServerLevel level) {
        for (Mob mob : around(WarSpec.STOMP_RADIUS)) {
            strike(mob, damageSources().indirectMagic(this, this), WarSpec.STOMP_DAMAGE);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, WarSpec.SLOW_TICKS, WarSpec.SLOW_LEVEL), this);
            shove(mob, WarSpec.STOMP_KNOCKBACK, WarSpec.STOMP_LIFT);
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

    /** One volley: a heavy slug from each gun. The burst is two volleys. */
    private void railguns(ServerLevel level, int t) {
        WarRig.Pose pose = pose(t - 1); // before the kick
        for (int side = 0; side < 2; side++) {
            Vec3 from = world(WarRig.railMuzzle(pose, side));
            Vec3 to = aimPoint();
            if (target != null) {
                to = target.getBoundingBox().getCenter();
                Vec3 motion = new Vec3(target.getX() - target.xo, 0, target.getZ() - target.zo);
                to = to.add(motion.scale(from.distanceTo(to) / WarSpec.SLUG_SPEED));
            }
            // Carries on a little past the mark, so a near miss still hits something behind.
            Vec3 end = to.add(to.subtract(from).normalize().scale(3));
            ArtilleryShell slug = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
            slug.setKind(ArtilleryShell.SLUG);
            slug.launch(from, end, 0, Math.max(2, (int) Math.ceil(from.distanceTo(end) / WarSpec.SLUG_SPEED)),
                    WarSpec.RAIL_DAMAGE, TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit());
            level.addFreshEntity(slug);
        }
        // The first shot is cut short so the second does not pile on top of it.
        SoundEvent shot = t == WarSpec.RAIL_FIRE ? TurretMod.WAR_RAIL_FIRST.get() : TurretMod.WAR_RAIL_FIRE.get();
        level.playSound(null, getX(), getY() + 5, getZ(), shot, SoundSource.BLOCKS, 6F, 1F);
    }

    /** Charges while bringing the guns to bear, then holds twin beams on the target for five seconds. */
    private void plasma(ServerLevel level, int t) {
        getNavigation().stop();
        if (target == null || !target.isAlive() || !sees(target)) target = findTarget();
        boolean firing = t >= WarSpec.PLASMA_FIRE && t < WarSpec.PLASMA_FIRE + WarSpec.PLASMA_TICKS;
        // Comes round quickly enough to keep the beams on something that is moving.
        if (target != null) turnTowards(yawTo(target.position()), 10F);
        else yHeadRot = yBodyRot = getYRot();
        // Whatever it has locked on to, once the guns are anywhere near pointing its way.
        Mob locked = target != null && Math.abs(Mth.wrapDegrees(yawTo(target.position()) - yBodyRot)) <= 50F
                ? target : null;

        Vec3 muzzles = position().add(0, WarRig.RAIL_Y / 16.0, 0);
        Vec3 end = aimPoint();
        if (target != null) {
            Vec3 to = target.getBoundingBox().getCenter().subtract(muzzles);
            double flat = Math.hypot(to.x, to.z), reach = Math.min(WarSpec.PLASMA_RANGE, to.length() + 4);
            Vec3 way = to.normalize();
            if (locked == null) { // still swinging round: along the way the guns point
                Vec3 ahead = Vec3.directionFromRotation(0, yBodyRot);
                way = new Vec3(ahead.x * flat, to.y, ahead.z * flat).normalize();
            }
            end = muzzles.add(way.scale(reach));
        }
        Vec3 from = muzzles.add(end.subtract(muzzles).normalize().scale(3));
        HitResult wall = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        Vec3 aim = end.subtract(position());
        entityData.set(AIM, new Vector3f((float) aim.x, (float) aim.y, (float) aim.z));

        if (!firing || (t - WarSpec.PLASMA_FIRE) % WarSpec.PLASMA_EVERY != 0) return;
        // The locked target always burns, and so does everything else either beam passes through.
        Vec3 start = position().add(0, 2, 0); // something right under the guns is caught by the glare too
        DamageSource burn = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(PLASMA_DAMAGE_TYPE), this, this);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(muzzles, end).inflate(5), this::isEnemy)) {
            AABB body = mob.getBoundingBox().inflate(WarSpec.PLASMA_WIDTH);
            if (mob != locked && !crosses(body, muzzles, end) && !crosses(body, start, end)) continue;
            strike(mob, burn, WarSpec.plasmaPulse());
        }
    }

    private static boolean crosses(AABB box, Vec3 from, Vec3 to) {
        return box.contains(from) || box.contains(to) || box.clip(from, to).isPresent();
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
        if (group == TargetMode.HOSTILE || mob == getLastHurtByMob()) return true;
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
                .stream().sorted(Comparator.comparingDouble(this::urgency)).limit(12)
                .filter(this::sees).findFirst().orElse(null);
    }

    /** Lower is dealt with first: near things, then more so whatever is hurting it or about to. */
    private double urgency(Mob mob) {
        double score = distanceTo(mob);
        if (mob == getLastHurtByMob()) score -= 12;
        if (mob.getTarget() == this) score -= 4;
        if (mob instanceof Creeper creeper && creeper.getSwellDir() > 0) score -= 20;
        if (mob == target) score -= 3; // does not dither between two alike
        return score;
    }

    /** Sealed: it cannot drown. */
    @Override
    protected int decreaseAirSupply(int air) {
        return air;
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
        boolean taken = super.hurt(source, amount);
        if (taken && level() instanceof ServerLevel level && isAlive()) {
            if (!warned && getHealth() <= getMaxHealth() * 0.5F) {
                warned = true;
                say(level, WarSpec.VO_HURT, TurretMod.WAR_VO_HIT.get());
            }
        }
        return taken;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (super.isInvulnerableTo(source)) return true;
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false; // /kill, the void
        // Nothing touches it while it dances, nor anything without an owner while it is still on the way down.
        return action() == WarSpec.SHIELD || age() < WarSpec.LANDED && source.getEntity() == null;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide) return;
        finish();
        getNavigation().stop();
    }

    /** Takes its time: the body stays through the whole death, explodes, and is cleared once the blast is over. */
    @Override
    protected void tickDeath() {
        deathTime++;
        if (level().isClientSide) return;
        if (deathTime >= WarSpec.DEATH_GONE && !isRemoved()) remove(Entity.RemovalReason.KILLED);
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
    protected SoundEvent getDeathSound() { return null; } // die() has its own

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
        tag.putBoolean("Warned", warned);
        tag.putInt("ShieldsDanced", action() == WarSpec.SHIELD ? shields & ~(1 << dancing) : shields); // one cut off by a reload is owed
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
        warned = tag.getBoolean("Warned");
        shields = tag.getInt("ShieldsDanced");
        int[] saved = tag.getIntArray("Cooldowns");
        System.arraycopy(saved, 0, cooldowns, 0, Math.min(saved.length, cooldowns.length));
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
        if (tag.hasUUID("Caller")) caller = tag.getUUID("Caller");
    }
}
