package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/** GDA Drop Trooper: 75 health, a heavy plasma gun, one 20 damage bolt every second and a half. */
public class DropTrooper extends PathfinderMob implements Gunner {
    private static final EntityDataAccessor<Boolean> AIMING =
            SynchedEntityData.defineId(DropTrooper.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SHOTS =
            SynchedEntityData.defineId(DropTrooper.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> EMERGING =
            SynchedEntityData.defineId(DropTrooper.class, EntityDataSerializers.BOOLEAN);

    private BlockPos home;
    private Mob target;
    private int cooldown = 10, emerged;
    private Vec3 from, to; // the walk out of the pod

    // Client animation
    public float aim, oldAim, rise = 1F, oldRise = 1F;
    public int shotAge = 100;
    private int seenShots = -1;

    public DropTrooper(EntityType<? extends DropTrooper> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, EradSpec.HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.5);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(AIMING, false);
        builder.define(SHOTS, 0);
        builder.define(EMERGING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    public boolean aiming() { return entityData.get(AIMING); }
    public boolean emerging() { return entityData.get(EMERGING); }

    /** A spot on solid ground, with head room, as close to the wanted one as can be found. */
    static Vec3 standing(ServerLevel level, Vec3 wanted, double near) {
        for (int ring = 0; ring <= 2; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    for (int dy : new int[]{0, 1, -1, 2, -2, -3}) {
                        BlockPos pos = BlockPos.containing(wanted.x + dx, near + 0.01 + dy, wanted.z + dz);
                        if (level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) continue;
                        if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                                || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) continue;
                        return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                    }
                }
            }
        }
        return new Vec3(wanted.x, near, wanted.z);
    }

    public void emerge(BlockPos post, Vec3 start, Vec3 end) {
        home = post;
        from = start;
        to = end;
        emerged = 0;
        entityData.set(EMERGING, true);
        setHealth(getMaxHealth());
        setCustomName(Component.translatable("entity.turretmod.drop_trooper"));
    }

    // ---------------- thinking ----------------

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide || !emerging() || from == null) return;
        // Walked down the ramp by hand: path finding would not know the hatch is there.
        float t = Math.min(1F, ++emerged / (float) EradSpec.EMERGE);
        float drop = Mth.clamp((t - 0.25F) / 0.55F, 0F, 1F);
        setPos(Mth.lerp(t, from.x, to.x), Mth.lerp(drop, from.y, to.y), Mth.lerp(t, from.z, to.z));
        setDeltaMovement(Vec3.ZERO);
        resetFallDistance();
        if (t >= 1F) entityData.set(EMERGING, false);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (emerging()) {
            if (from == null) entityData.set(EMERGING, false); // saved half way out
            else coverFire((ServerLevel) level()); // it shoots from the doorway if something is in front of it
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (cooldown > 0) cooldown--;
        if (tickCount % 8 == 0 || (target != null && !target.isAlive())) target = findTarget();
        if (tickCount % 20 == 0) {
            drawAggro(level);
            if (target == null && getHealth() < getMaxHealth() && hurtTime == 0) heal(1F);
            if (isInWall()) { // never stay buried
                Vec3 free = standing(level, position(), getY());
                teleportTo(free.x, free.y, free.z);
            }
        }

        if (target != null) {
            boolean sees = hasLineOfSight(target);
            double distance = distanceTo(target);
            if (!sees || distance > EradSpec.RANGE - 2) {
                if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
                face(target);
                if (distance < 5 && cooldown > 10) getMoveControl().strafe(-0.6F, 0F);
                else { setZza(0F); setXxa(0F); }
            }
            if (sees && distance <= EradSpec.RANGE && cooldown == 0) fire(level);
        } else {
            patrol();
        }
        entityData.set(AIMING, target != null);
    }

    /** A shot on the way out of the pod: only at something ahead, so it does not spin round in the doorway. */
    private void coverFire(ServerLevel level) {
        if (cooldown > 0) cooldown--;
        if (tickCount % 8 == 0 || (target != null && !target.isAlive())) target = findTarget();
        if (target == null) return;
        float yaw = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90F;
        boolean ahead = Math.abs(Mth.wrapDegrees(yaw - getYRot())) < 40F;
        entityData.set(AIMING, ahead);
        if (ahead && cooldown == 0 && distanceTo(target) <= EradSpec.RANGE && hasLineOfSight(target)) fire(level);
    }

    private void face(LivingEntity entity) {
        getLookControl().setLookAt(entity, 40F, 40F);
        float yaw = (float) (Mth.atan2(entity.getZ() - getZ(), entity.getX() - getX()) * Mth.RAD_TO_DEG) - 90F;
        setYRot(yaw);
        yBodyRot = yaw;
    }

    private void fire(ServerLevel level) {
        face(target);
        cooldown = EradSpec.FIRE_INTERVAL;
        Vec3 muzzle = new Vec3(getX(), getY() + 1.35, getZ());
        Vec3 dir = target.getBoundingBox().getCenter().subtract(muzzle).normalize();
        Shot shot = new Shot(TurretMod.SHOT_ENTITY.get(), level);
        shot.launch(this, this, Shot.HEAVY, EradSpec.DAMAGE, muzzle.add(dir.scale(0.4)), dir.scale(2.0));
        level.addFreshEntity(shot);
        entityData.set(SHOTS, entityData.get(SHOTS) + 1);
        playSound(TurretMod.ERAD_PLASMA.get(), 1.2F, 0.95F + random.nextFloat() * 0.1F);
    }

    private boolean isEnemy(Mob mob) {
        if (mob == this || mob instanceof Soldier || mob instanceof DropTrooper || !mob.isAlive() || mob.isInvulnerable()) return false;
        TargetMode group = TargetMode.of(mob);
        if (group == TargetMode.HOSTILE) return true;
        return group == TargetMode.NEUTRAL && (mob.getTarget() instanceof Player || mob.getTarget() instanceof Soldier
                || mob.getTarget() instanceof DropTrooper);
    }

    @Override
    public boolean canHarm(LivingEntity entity) {
        return entity instanceof Mob mob && isEnemy(mob);
    }

    private Mob findTarget() {
        double reach = EradSpec.RANGE + 6;
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(reach, 10, reach), mob -> isEnemy(mob))
                .stream().sorted(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))).limit(12)
                .filter(mob -> hasLineOfSight(mob)).findFirst().orElse(null);
    }

    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(14))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    /** Guards the ground around the landing site. */
    private void patrol() {
        if (home == null || tickCount % 10 != 0) return;
        if (distanceToSqr(Vec3.atBottomCenterOf(home)) > 100) {
            getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
        } else if (getNavigation().isDone() && random.nextInt(16) == 0) {
            getNavigation().moveTo(home.getX() + random.nextInt(9) - 4, home.getY(),
                    home.getZ() + random.nextInt(9) - 4, 0.6);
        }
    }

    // ---------------- damage and upkeep ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && !player.isCreative()) return false;
        if (emerging() && source.getEntity() != null) return false;
        return super.hurt(source, amount);
    }

    @Override
    public boolean isPushable() { return !emerging(); }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.PLAYER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean shouldShowName() { return false; }

    @Override
    public boolean isCustomNameVisible() { return false; }

    /** Collapses and stays lying there for a moment before he is cleared away. */
    @Override
    protected void tickDeath() {
        deathTime++;
        if (deathTime >= TrooperAnim.DIE_TICKS && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60); // the usual puff of smoke
            remove(RemovalReason.KILLED);
        }
    }

    // ---------------- client animation ----------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        oldAim = aim;
        aim = Mth.clamp(aim + (aiming() ? 0.2F : -0.12F), 0F, 1F);
        oldRise = rise;
        if (emerging() && tickCount <= 1) rise = oldRise = 0F; // steps out crouched
        rise = Math.min(1F, rise + 1F / EradSpec.EMERGE);
        if (shotAge < 100) shotAge++;
        if (seenShots != entityData.get(SHOTS)) {
            if (seenShots >= 0) shotAge = 0;
            seenShots = entityData.get(SHOTS);
        }
    }

    public int recoilSeed() { return seenShots; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home != null) tag.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
    }
}
