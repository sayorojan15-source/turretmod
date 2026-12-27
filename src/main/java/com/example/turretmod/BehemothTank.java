package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * A Behemoth: tracked heavy tank with a turret that turns on its own. The server drives, aims and applies
 * damage; each client works out the suspension, tracks and recoil from the synced values.
 */
public class BehemothTank extends PathfinderMob {
    private static final EntityDataAccessor<Integer> RANK = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LASER = id(EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> TURRET = id(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = id(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> SHOTS = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROCKETS = id(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CHARGING = id(EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> MG_FIRING = id(EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> MG_YAW = id(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> BEAM = id(EntityDataSerializers.VECTOR3);
    private static final int LEASH = 56;

    private static <T> EntityDataAccessor<T> id(net.minecraft.network.syncher.EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(BehemothTank.class, serializer);
    }

    private BlockPos home;
    private int slot; // 0 or 1: which of the factory's two tanks
    private Mob target;
    private int reload, charge, burst, rockets, rocketWait, marching;
    private Vec3 marchTo, aim;
    private int routeVersion = -1, routeIndex;
    private boolean ordered; // new orders: drive there before stopping to fight

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<BehemothTank> clientTick = tank -> {};

    // Client animation
    public final TankMotion motion = new TankMotion();
    public float turretYaw, oldTurretYaw, pitch, oldPitch;
    public int shotAge = 1000, rocketAge = 1000, chargeAge, barrel;
    private int seenShots = -1, seenRockets = -1;

    public BehemothTank(EntityType<? extends BehemothTank> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        moveControl = new Tracks(this);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, BehemothSpec.health(false, 1))
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.ARMOR, 10)
                .add(Attributes.STEP_HEIGHT, 1.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    /** Steering for a tracked vehicle: turns at a limited rate, pivots when the way is well off to one side. */
    private static final class Tracks extends MoveControl {
        Tracks(Mob mob) {
            super(mob);
        }

        @Override
        public void tick() {
            if (operation != Operation.MOVE_TO) {
                mob.setZza(0F);
                mob.setSpeed(0F);
                return;
            }
            operation = Operation.WAIT;
            double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
            if (dx * dx + dz * dz < 0.25) {
                mob.setZza(0F);
                return;
            }
            float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
            mob.setYRot(Mth.approachDegrees(mob.getYRot(), wanted, 3.5F));
            float off = Math.abs(Mth.wrapDegrees(wanted - mob.getYRot()));
            float drive = off > 55F ? 0F : Mth.cos(off * Mth.DEG_TO_RAD);
            mob.setSpeed((float) (speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED)) * drive);
            mob.yBodyRot = mob.yHeadRot = mob.getYRot();
        }
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = yHeadRot = getYRot();
            }
        };
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(RANK, 1);
        builder.define(LASER, false);
        builder.define(TURRET, 0F);
        builder.define(PITCH, 0F);
        builder.define(SHOTS, 0);
        builder.define(ROCKETS, 0);
        builder.define(CHARGING, false);
        builder.define(MG_FIRING, false);
        builder.define(MG_YAW, 0F);
        builder.define(BEAM, new Vector3f());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    public int rank() { return entityData.get(RANK); }
    public boolean laser() { return entityData.get(LASER); }
    public int slot() { return slot; }
    public BlockPos home() { return home; }
    public boolean charging() { return entityData.get(CHARGING); }
    public boolean mgFiring() { return entityData.get(MG_FIRING); }
    public float mgYaw() { return entityData.get(MG_YAW); }
    public Vector3f beam() { return entityData.get(BEAM); }

    public void setRank(int rank) {
        rank = BehemothSpec.clamp(laser(), rank);
        double health = BehemothSpec.health(laser(), rank);
        if (rank == rank() && getMaxHealth() == health) return;
        entityData.set(RANK, rank);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        setHealth(getMaxHealth());
    }

    /** Called by the factory: join up and drive out of the door. */
    public void deploy(BlockPos factory, boolean laser, int rank, int slot, Direction front) {
        home = factory;
        this.slot = slot;
        entityData.set(LASER, laser);
        setRank(rank);
        setHealth(getMaxHealth());
        entityData.set(TURRET, front.toYRot());
        // The two park side by side in front of the door.
        Direction side = front.getClockWise();
        int across = slot == 0 ? -3 : 3;
        marchTo = Vec3.atBottomCenterOf(factory)
                .add(front.getStepX() * 10 + side.getStepX() * across, 0, front.getStepZ() * 10 + side.getStepZ() * across);
        marching = 160;
    }

    // ---------------- thinking ----------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        if (reload > 0) reload--;
        if (tickCount % 100 == 1) checkFactory(level);
        if (isRemoved()) return;

        if (marching > 0) { // out of the bay in a straight line, no path finding between the walls
            marching--;
            getMoveControl().setWantedPosition(marchTo.x, marchTo.y, marchTo.z, marching > 110 ? 0.6 : 0.9);
            if (position().multiply(1, 0, 1).distanceToSqr(marchTo.multiply(1, 0, 1)) < 3) marching = 0;
            turnTurret(getYRot(), 0F);
            return;
        }

        if (tickCount % 10 == 0 || (target != null && !target.isAlive())) target = findTarget();
        if (tickCount % 20 == 0) {
            drawAggro(level);
            if (target == null && getHealth() < getMaxHealth() && hurtTime == 0) heal(3F);
        }
        drive(level);
        fight(level);
        secondaries(level);
    }

    private boolean isEnemy(Mob mob) {
        if (mob == this || mob instanceof BehemothTank || mob instanceof Soldier || mob instanceof WarStrider || mob instanceof WarMachine
                || !mob.isAlive() || mob.isInvulnerable()) return false;
        TargetMode group = TargetMode.of(mob);
        if (group == TargetMode.HOSTILE) return true;
        return group == TargetMode.NEUTRAL && (mob.getTarget() instanceof Player || mob.getTarget() == this
                || mob.getTarget() instanceof Soldier);
    }

    private int range() {
        return BehemothSpec.range(laser(), rank());
    }

    private Vec3 muzzle(float x) {
        double[] p = BehemothSpec.turretPoint(x, BehemothSpec.BARREL_Y, BehemothSpec.muzzle(laser(), rank()),
                getYRot(), entityData.get(TURRET));
        return position().add(p[0], p[1], p[2]);
    }

    private boolean sees(Entity other) {
        Vec3 from = position().add(0, 2.2, 0);
        return level().clip(new ClipContext(from, other.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS
                || level().clip(new ClipContext(from, other.getEyePosition(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private Mob findTarget() {
        int range = range();
        Comparator<Mob> order = Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob));
        // The laser saves itself for whatever is toughest.
        if (laser()) order = Comparator.comparingDouble((Mob mob) -> (double) -mob.getHealth()).thenComparing(order);
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(range, 16, range), mob -> isEnemy(mob)
                        && distanceTo(mob) <= range
                        && (home == null || mob.distanceToSqr(Vec3.atCenterOf(home)) < (LEASH + range) * (LEASH + range)))
                .stream().sorted(order).limit(16).filter(this::sees).findFirst().orElse(null);
    }

    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(16))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    /** Where to go: the factory's rally route first, otherwise close with the enemy or idle by home. */
    private void drive(ServerLevel level) {
        if (home == null || !level.isLoaded(home)
                || !(level.getBlockEntity(home) instanceof BehemothFactoryBlockEntity factory)) return;
        List<BlockPos> route = factory.points();
        if (factory.routeVersion() != routeVersion) {
            ordered = routeVersion != -1 || !route.isEmpty();
            routeVersion = factory.routeVersion();
            routeIndex = 0;
            getNavigation().stop();
        }
        boolean engaging = charge > 0 || (target != null && distanceTo(target) <= range() - 4);
        if (!route.isEmpty()) {
            if (engaging && !ordered) {
                getNavigation().stop();
                return;
            }
            routeIndex %= route.size();
            // Two tanks sharing a point stand a little apart.
            Vec3 goal = Vec3.atBottomCenterOf(route.get(routeIndex)).add(slot == 0 ? -2 : 2, 0, 0);
            double dx = goal.x - getX(), dz = goal.z - getZ();
            if (dx * dx + dz * dz < 9) {
                ordered = false;
                if (route.size() > 1) routeIndex = (routeIndex + 1) % route.size();
                getNavigation().stop();
            } else if (tickCount % 10 == 0) {
                if (!getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0)) {
                    getNavigation().moveTo(route.get(routeIndex).getX() + 0.5, goal.y, route.get(routeIndex).getZ() + 0.5, 1.0);
                }
            }
            return;
        }
        ordered = false;
        if (engaging) {
            getNavigation().stop();
        } else if (target != null && target.distanceToSqr(Vec3.atCenterOf(home)) < LEASH * LEASH) {
            if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
        } else if (tickCount % 20 == 0 && distanceToSqr(Vec3.atCenterOf(home)) > 20 * 20) {
            getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
        }
    }

    /** Turns the turret towards a heading and elevation; true once on target. */
    private boolean turnTurret(float yaw, float up) {
        float now = entityData.get(TURRET), speed = laser() ? 3.5F : 5F;
        float next = Mth.approachDegrees(now, yaw, speed);
        if (Math.abs(Mth.wrapDegrees(next - now)) > 0.01F) entityData.set(TURRET, next);
        float tilt = Mth.approach(entityData.get(PITCH), Mth.clamp(up, -10F, 30F), 2.5F);
        if (Math.abs(tilt - entityData.get(PITCH)) > 0.01F) entityData.set(PITCH, tilt);
        return Math.abs(Mth.wrapDegrees(yaw - next)) < 4F;
    }

    private boolean aimAt(Vec3 point) {
        double dx = point.x - getX(), dz = point.z - getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
        double up = Math.toDegrees(Math.atan2(point.y - (getY() + 1.75), Math.max(0.1, Math.hypot(dx, dz))));
        return turnTurret(yaw, (float) up);
    }

    private void fight(ServerLevel level) {
        if (charge > 0) { // the laser is committed: track until just before the end, then hold
            if (target != null && charge > 8) aim = target.getBoundingBox().getCenter();
            aimAt(aim);
            if (--charge == 0) fireLaser(level);
            return;
        }
        if (burst > 0) {
            if (target != null) aim = lead(target);
            aimAt(aim);
            if (--burst == 0) shell(level, 1);
            return;
        }
        if (target == null) {
            turnTurret(getYRot(), 0F);
            return;
        }
        aim = laser() ? target.getBoundingBox().getCenter() : lead(target);
        boolean onTarget = aimAt(aim);
        if (!onTarget || reload > 0 || distanceTo(target) < 3.5F || !sees(target)) return;
        if (laser()) {
            charge = BehemothSpec.CHARGE_TICKS;
            entityData.set(CHARGING, true);
            level.playSound(null, getX(), getY() + 2, getZ(), TurretMod.BEHEMOTH_CHARGE.get(), SoundSource.BLOCKS, 2.5F, 1F);
            return;
        }
        if (shell(level, 0) && BehemothSpec.barrels(false, rank()) == 2) burst = BehemothSpec.BURST_GAP;
    }

    /** Where the target will be when a shell gets there. */
    private Vec3 lead(Mob mob) {
        Vec3 at = mob.getBoundingBox().getCenter();
        Vec3 motion = new Vec3(mob.getX() - mob.xo, 0, mob.getZ() - mob.zo);
        if (motion.length() > 0.4) motion = motion.normalize().scale(0.4);
        return at.add(motion.scale(flight(position().distanceTo(at))));
    }

    private static int flight(double distance) {
        return 2 + (int) (distance * 0.35);
    }

    private boolean shell(ServerLevel level, int index) {
        Vec3 from = muzzle(BehemothSpec.barrelX(false, rank(), index));
        double distance = Math.hypot(aim.x - from.x, aim.z - from.z);
        double apex = distance * 0.04;
        if (!ArtilleryBlockEntity.clear(level, from, aim, apex, 1.5)) return false;
        ArtilleryShell shell = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        shell.setKind(ArtilleryShell.CANNON);
        shell.launch(from, aim, apex, flight(distance), BehemothSpec.damage(false, rank()),
                TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit());
        level.addFreshEntity(shell);
        entityData.set(SHOTS, entityData.get(SHOTS) + 1);
        level.playSound(null, getX(), getY() + 2, getZ(), TurretMod.BEHEMOTH_CANNON.get(), SoundSource.BLOCKS,
                3F, 0.92F + random.nextFloat() * 0.16F);
        reload = BehemothSpec.reload(false, rank());
        return true;
    }

    /** One beam, straight through everything hostile in its path until it meets a block. */
    private void fireLaser(ServerLevel level) {
        entityData.set(CHARGING, false);
        reload = BehemothSpec.reload(true, rank());
        Vec3 from = muzzle(0F);
        Vec3 way = aim.subtract(from).normalize();
        Vec3 end = from.add(way.scale(range() + 4));
        HitResult wall = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        // It stops in the first thing it cannot burn through: the main target or a wall.
        if (target != null) {
            var hit = target.getBoundingBox().inflate(0.6).clip(from, end);
            if (hit.isPresent()) end = hit.get().add(way.scale(0.8));
        }
        int modes = TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit();
        float damage = BehemothSpec.damage(true, rank());
        DamageSource source = damageSources().mobAttack(this);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(from, end).inflate(3.5),
                mob -> ArtilleryBlockEntity.canHarm(mob, modes))) {
            float amount = 0F;
            if (mob == target && mob.getBoundingBox().inflate(0.9).clip(from, end.add(way)).isPresent()) amount = damage;
            else if (mob.getBoundingBox().inflate(0.6).clip(from, end).isPresent()) amount = damage * 0.6F;
            else if (mob.getBoundingBox().getCenter().distanceTo(end) <= 3) amount = damage * 0.35F;
            if (amount <= 0) continue;
            mob.invulnerableTime = 0;
            mob.hurt(source, amount);
            mob.setRemainingFireTicks(80);
        }
        entityData.set(BEAM, new Vector3f((float) (end.x - getX()), (float) (end.y - getY()), (float) (end.z - getZ())));
        entityData.set(SHOTS, entityData.get(SHOTS) + 1);
        level.playSound(null, getX(), getY() + 2, getZ(), TurretMod.BEHEMOTH_LASER.get(), SoundSource.BLOCKS, 4F, 1F);
    }

    /** Level 5: the roof machine gun picks its own target; the pods salvo at the main one. */
    private void secondaries(ServerLevel level) {
        if (laser() || rank() < 5) return;
        boolean firing = false;
        if (tickCount % 4 == 0) {
            Mob near = level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(22, 10, 22), this::isEnemy).stream()
                    .sorted(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))).limit(6)
                    .filter(this::sees).findFirst().orElse(null);
            if (near != null) {
                firing = true;
                entityData.set(MG_YAW, (float) (Mth.atan2(near.getZ() - getZ(), near.getX() - getX()) * Mth.RAD_TO_DEG) - 90F);
                Vec3 motion = near.getDeltaMovement();
                near.invulnerableTime = 0;
                near.hurt(damageSources().mobAttack(this), 3F);
                near.setDeltaMovement(motion);
                if (tickCount % 8 == 0) {
                    level.playSound(null, getX(), getY() + 3, getZ(), TurretMod.STRIDER_MG.get(), SoundSource.BLOCKS,
                            1.2F, 1F);
                }
            }
            entityData.set(MG_FIRING, firing);
        }
        if (rocketWait > 0) rocketWait--;
        if (rockets == 0) {
            if (rocketWait == 0 && target != null && distanceTo(target) > 8) {
                rockets = BehemothSpec.ROCKETS;
                rocketWait = BehemothSpec.ROCKET_RELOAD;
            }
        } else if (tickCount % 3 == 0) {
            rockets--;
            if (target != null) rocket(level, rockets % 2 == 0 ? 19F : -19F);
        }
    }

    private void rocket(ServerLevel level, float x) {
        double[] p = BehemothSpec.turretPoint(x, 8F, 10F, getYRot(), entityData.get(TURRET));
        Vec3 from = position().add(p[0], p[1], p[2]);
        Vec3 to = target.position().add(random.nextGaussian() * 0.8, 0.3, random.nextGaussian() * 0.8);
        double distance = Math.hypot(to.x - from.x, to.z - from.z), apex = Math.max(1.5, distance * 0.18);
        if (!ArtilleryBlockEntity.clear(level, from, to, apex, 1.5)) return;
        ArtilleryShell rocket = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        rocket.setKind(ArtilleryShell.ROCKET);
        rocket.launch(from, to, apex, 6 + (int) (distance * 0.45), 10F, TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit());
        level.addFreshEntity(rocket);
        entityData.set(ROCKETS, entityData.get(ROCKETS) + 1);
        level.playSound(null, getX(), getY() + 3, getZ(), TurretMod.ROCKET_LAUNCH.get(), SoundSource.BLOCKS, 1.5F, 1.2F);
    }

    /** A tank whose factory is gone, or has written it off, leaves. */
    private void checkFactory(ServerLevel level) {
        if (home == null || !level.isLoaded(home)) return;
        if (level.getBlockEntity(home) instanceof BehemothFactoryBlockEntity factory && factory.owns(getUUID())) {
            setRank(factory.rank(laser()));
        } else {
            discard();
        }
    }

    // ---------------- damage and death ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && !player.isCreative()) return false;
        if (source.getEntity() == this) return false;
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && home != null
                && level().getBlockEntity(home) instanceof BehemothFactoryBlockEntity factory) {
            factory.lost(getUUID());
        }
        playSound(TurretMod.ROCKET_EXPLODE.get(), 3F, 0.6F);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(Entity entity) {
        // Shoves others out of the way, but is never shoved.
        if (!(entity instanceof BehemothTank)) entity.push(this);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.IRON_GOLEM_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.IRON_GOLEM_DEATH; }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(2.5, 1.5, 2.5); // the hull and barrels reach well past the hitbox
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    // ---------------- client animation ----------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        yBodyRot = getYRot();
        oldTurretYaw = turretYaw;
        oldPitch = pitch;
        turretYaw = tickCount <= 1 ? entityData.get(TURRET) : Mth.rotLerp(0.5F, turretYaw, entityData.get(TURRET));
        pitch = Mth.lerp(0.5F, pitch, entityData.get(PITCH));
        if (shotAge < 1000) shotAge++;
        if (rocketAge < 1000) rocketAge++;
        chargeAge = charging() ? chargeAge + 1 : 0;

        float crouch = charging() ? 3F * Math.min(1F, chargeAge / (float) BehemothSpec.CHARGE_TICKS) : 0F;
        motion.update(getX(), getY(), getZ(), getYRot(), getX() - xo, getZ() - zo, crouch, this::ground);

        int shots = entityData.get(SHOTS);
        if (seenShots != shots) {
            if (seenShots >= 0) {
                shotAge = 0;
                barrel = BehemothSpec.barrels(laser(), rank()) == 2 ? (shots + 1) % 2 : 0;
                motion.fire(Mth.wrapDegrees(turretYaw - getYRot()), laser() ? 4.6F : rank() >= 4 ? 2.1F : 2.6F);
            }
            seenShots = shots;
        }
        if (seenRockets != entityData.get(ROCKETS)) {
            if (seenRockets >= 0) {
                rocketAge = 0;
                motion.fire(Mth.wrapDegrees(turretYaw - getYRot()), 0.35F);
            }
            seenRockets = entityData.get(ROCKETS);
        }
        clientTick.accept(this);
    }

    /** The top of whatever a wheel would rest on in this column, searched around the given height. */
    private double ground(double x, double z, double near) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(near + 1.3); y >= Mth.floor(near - 2); y--) {
            pos.set(Mth.floor(x), y, Mth.floor(z));
            var shape = level().getBlockState(pos).getCollisionShape(level(), pos);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(Direction.Axis.Y);
            if (top <= near + 1.3) return top;
        }
        return near - 1;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Rank", rank());
        tag.putBoolean("Laser", laser());
        tag.putInt("Slot", slot);
        tag.putInt("Reload", reload);
        if (home != null) tag.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        float health = tag.contains("Health") ? tag.getFloat("Health") : -1;
        entityData.set(LASER, tag.getBoolean("Laser"));
        setRank(Math.max(1, tag.getInt("Rank")));
        if (health >= 0) setHealth(health);
        slot = tag.getInt("Slot");
        reload = tag.getInt("Reload");
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
    }
}
