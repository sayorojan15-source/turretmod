package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.function.Consumer;

/**
 * The walking gun platform. The server picks targets, moves and applies damage; three synced values
 * are enough for each client to animate the guns. The walk is worked out on the client.
 */
public class WarStrider extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LEVEL =
            SynchedEntityData.defineId(WarStrider.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FIRING =
            SynchedEntityData.defineId(WarStrider.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> LOBS =
            SynchedEntityData.defineId(WarStrider.class, EntityDataSerializers.INT);
    private static final int LEASH = 40;

    private BlockPos home;
    private Mob target;
    private int lobCooldown, marching;
    private Vec3 marchTo;

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<WarStrider> clientTick = strider -> {};

    // Client animation
    public final StriderGait gait = new StriderGait();
    public float spin, spinAngle, oldSpinAngle;
    public int lobAge = 100;
    private int seenLobs = -1;

    public WarStrider(EntityType<? extends WarStrider> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, StriderSpec.health(1))
                .add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.ARMOR, 8)
                .add(Attributes.STEP_HEIGHT, 1.1)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LEVEL, 1);
        builder.define(FIRING, false);
        builder.define(LOBS, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    public int rank() { return entityData.get(LEVEL); }
    public boolean firing() { return entityData.get(FIRING); }
    public BlockPos home() { return home; }

    public void setRank(int rank) {
        if (rank == rank() && getMaxHealth() == StriderSpec.health(rank)) return;
        entityData.set(LEVEL, StriderSpec.clamp(rank));
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(StriderSpec.health(rank));
        setHealth(getMaxHealth());
    }

    /** Called by the factory: join up and walk out of the door. */
    public void deploy(BlockPos factory, int rank, Vec3 out) {
        home = factory;
        setRank(rank);
        setHealth(getMaxHealth());
        marchTo = out;
        marching = 80;
    }

    @Override
    public int getMaxHeadYRot() { return 70; }

    @Override
    public int getMaxHeadXRot() { return 30; }

    @Override
    public int getHeadRotSpeed() { return 8; }

    // ---------------- thinking ----------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        if (lobCooldown > 0) lobCooldown--;
        if (tickCount % 100 == 1) checkFactory(level);
        if (isRemoved()) return;

        if (marching > 0) { // straight out of the bay, no path finding between the walls
            marching--;
            getMoveControl().setWantedPosition(marchTo.x, marchTo.y, marchTo.z, 0.8);
            if (position().multiply(1, 0, 1).distanceToSqr(marchTo.multiply(1, 0, 1)) < 2) marching = 0;
            entityData.set(FIRING, false);
            return;
        }

        if (tickCount % 10 == 0 || (target != null && !target.isAlive())) target = findTarget();
        if (tickCount % 20 == 0) {
            drawAggro(level);
            if (target == null && getHealth() < getMaxHealth() && hurtTime == 0) heal(2F);
        }

        boolean firing = false;
        if (target != null) {
            boolean sees = hasLineOfSight(target);
            if (!sees || distanceTo(target) > StriderSpec.range(rank()) - 4) {
                if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
            }
            getLookControl().setLookAt(target, 12F, 30F);
            float wanted = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90F;
            // Standing still, swing the whole body round to anything behind.
            if (getNavigation().isDone() && Math.abs(Mth.wrapDegrees(wanted - yBodyRot)) > 45F) {
                setYRot(Mth.approachDegrees(getYRot(), wanted, 6F));
                yBodyRot = getYRot();
            }
            if (sees && distanceTo(target) <= StriderSpec.range(rank())
                    && Math.abs(Mth.wrapDegrees(wanted - yHeadRot)) < 14F) {
                firing = true;
                if (tickCount % 5 == 0) shoot();
                if (rank() >= 2 && lobCooldown == 0 && distanceTo(target) > 6) lob(level);
            }
        } else {
            patrol();
        }
        entityData.set(FIRING, firing);
    }

    private boolean isEnemy(Mob mob) {
        if (mob == this || mob instanceof Soldier || mob instanceof WarStrider || mob instanceof WarMachine || !mob.isAlive() || mob.isInvulnerable()) return false;
        TargetMode group = TargetMode.of(mob);
        if (group == TargetMode.HOSTILE) return true;
        return group == TargetMode.NEUTRAL && (mob.getTarget() instanceof Player || mob.getTarget() == this
                || mob.getTarget() instanceof Soldier);
    }

    private Mob findTarget() {
        int range = StriderSpec.range(rank());
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(range, 12, range), mob -> isEnemy(mob)
                        && (home == null || mob.distanceToSqr(Vec3.atCenterOf(home)) < (LEASH + range) * (LEASH + range)))
                .stream().sorted(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))).limit(12)
                .filter(this::hasLineOfSight).findFirst().orElse(null);
    }

    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(14))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    /** All the guns together, as one hit every quarter second. Nothing but the target can be hurt. */
    private void shoot() {
        Vec3 motion = target.getDeltaMovement();
        target.invulnerableTime = 0;
        target.hurt(damageSources().mobAttack(this), StriderSpec.gunDamage(rank()) / 4F);
        target.setDeltaMovement(motion); // no knockback, or the guns would juggle it out of range
    }

    private void lob(ServerLevel level) {
        for (StriderSpec.Weapon w : StriderSpec.weapons(rank())) {
            if (w.type() != StriderSpec.GRENADE) continue;
            double[] m = StriderSpec.muzzle(w, yHeadRot, getXRot());
            Vec3 from = position().add(m[0], m[1], m[2]);
            Vec3 to = target.position().add(0, 0.3, 0);
            double distance = Math.hypot(to.x - from.x, to.z - from.z);
            double apex = Math.max(1, distance * 0.14);
            if (!ArtilleryBlockEntity.clear(level, from, to, apex, 1.5)) return;
            ArtilleryShell grenade = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
            grenade.setKind(ArtilleryShell.GRENADE);
            grenade.launch(from, to, apex, 6 + (int) (distance * 0.5), 12F, TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit());
            level.addFreshEntity(grenade);
            entityData.set(LOBS, entityData.get(LOBS) + 1);
            lobCooldown = 40;
        }
    }

    private void patrol() {
        if (home == null || tickCount % 20 != 0) return;
        if (distanceToSqr(Vec3.atCenterOf(home)) > 18 * 18) {
            getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
        } else if (getNavigation().isDone() && random.nextInt(8) == 0) {
            getNavigation().moveTo(home.getX() + random.nextInt(25) - 12, home.getY(),
                    home.getZ() + random.nextInt(25) - 12, 0.6);
        }
    }

    /** A strider whose factory is gone, or has written it off, leaves. */
    private void checkFactory(ServerLevel level) {
        if (home == null || !level.isLoaded(home)) return;
        if (level.getBlockEntity(home) instanceof StriderFactoryBlockEntity factory && factory.owns(getUUID())) {
            setRank(factory.rank());
        } else {
            discard();
        }
    }

    // ---------------- damage and death ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && !player.isCreative()) return false;
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && home != null
                && level().getBlockEntity(home) instanceof StriderFactoryBlockEntity factory) {
            factory.lost(getUUID());
        }
        playSound(TurretMod.ROCKET_EXPLODE.get(), 2F, 0.7F);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.IRON_GOLEM_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.IRON_GOLEM_DEATH; }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5, 1, 1.5); // the guns and long stride reach past the hitbox
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    // ---------------- client animation ----------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        oldSpinAngle = spinAngle;
        spin = Mth.clamp(spin + (firing() ? 0.12F : -0.03F), 0F, 1F);
        spinAngle += spin * 47F;
        if (lobAge < 100) lobAge++;
        if (seenLobs != entityData.get(LOBS)) {
            if (seenLobs >= 0) lobAge = 0;
            seenLobs = entityData.get(LOBS);
        }
        gait.update(getX(), getY(), getZ(), yBodyRot, getX() - xo, getZ() - zo, this::ground);
        clientTick.accept(this);
    }

    /** The top of whatever a foot would land on in this column, searched around the given height. */
    private double ground(double x, double z, double near) {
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
        tag.putInt("Rank", rank());
        if (home != null) tag.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        float health = tag.contains("Health") ? tag.getFloat("Health") : -1;
        setRank(Math.max(1, tag.getInt("Rank")));
        if (health >= 0) setHealth(health);
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
    }
}
