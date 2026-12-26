package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** One class for all the units; the unit type and rank decide how it fights. */
public class Soldier extends PathfinderMob implements Gunner {
    public static final int IDLE = 0, AIM = 1, RELOAD = 2;
    private static final double JET_FIRING_SPEED = 0.18;

    private static final EntityDataAccessor<Integer> UNIT =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RANK =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHOTS =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BASHES =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SPRAYING =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> FLYING =
            SynchedEntityData.defineId(Soldier.class, EntityDataSerializers.BOOLEAN);

    private BlockPos home;
    private Mob target;
    private int ammo = -1;       // -1 until first filled
    private int reloading;       // ticks left
    private int cooldown;        // ticks until the next volley
    private int burst, burstTimer;
    private int still;           // ticks it must stand its ground
    private int bashCooldown;
    private int patrolIndex, patrolWait, patrolStuck;
    private int routeSeen;
    private int reloadSoundIn, bashSoundCooldown;
    private boolean synced; // client: has read the counters once
    private Vec3 flyGoal;   // jet troopers: where a long patrol leg is taking them
    private boolean landing; // jet troopers: easing down on the thrusters

    /** Set by the client so this class never touches client code. */
    public static Consumer<Soldier> clientShot = soldier -> {};
    public static Consumer<Soldier> clientSpray = soldier -> {};
    public static Consumer<Soldier> clientJet = soldier -> {};

    // Client-side animation
    public float aim, oldAim;
    public int shotAge = 100, bashAge = 100, reloadTime;
    public float fly, oldFly; // 0 on the ground, 1 in full flight
    public int sprayTicks, sprayStop; // how long the flamer has sprayed, and since it stopped
    private int seenShots, seenBashes;
    private int bashWindup; // server: ticks until a bash lands

    public Soldier(EntityType<? extends Soldier> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(UNIT, 0);
        builder.define(RANK, 1);
        builder.define(ACTION, IDLE);
        builder.define(SHOTS, 0);
        builder.define(BASHES, 0);
        builder.define(SPRAYING, false);
        builder.define(FLYING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    public UnitType unit() { return UnitType.byId(entityData.get(UNIT)); }
    public int rank() { return entityData.get(RANK); }
    public int action() { return entityData.get(ACTION); }
    public boolean spraying() { return entityData.get(SPRAYING); }
    public boolean flying() { return entityData.get(FLYING); }
    public BlockPos home() { return home; }

    /** Called when the barracks deploys this soldier. */
    public void enlist(UnitType type, int rank, BlockPos barracks) {
        entityData.set(UNIT, type.ordinal());
        home = barracks;
        setRank(rank);
        setHealth(getMaxHealth());
        setCustomName(Component.translatable("unit.turretmod." + type.name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** Upgrading the barracks upgrades the soldiers already in the field. */
    public void setRank(int rank) {
        entityData.set(RANK, rank);
        int health = unit().health;
        if (unit() == UnitType.SCOUT) health = rank >= 3 ? 36 : rank == 2 ? 28 : 20;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(switch (unit()) {
            case FLAME -> 0.19;
            case TROOPER -> 0.24;
            case RAIL -> 0.26;
            case RIOTER -> 0.36;
            default -> 0.3;
        });
        setHealth(Math.min(getHealth(), getMaxHealth()));
    }

    public int magazine() {
        return switch (unit()) {
            case SCOUT -> rank() >= 2 ? 24 : 8;
            case TROOPER -> 4;
            case RIOTER -> 12;
            case RAIL -> 5;
            case FLAME -> 60;
            case JET -> 30;
        };
    }

    private int reloadTicks() {
        return switch (unit()) {
            case SCOUT -> rank() >= 2 ? 50 : 40;
            case TROOPER -> 130; // six and a half seconds
            case RIOTER -> 45;
            case RAIL -> 70;
            case FLAME -> 60;
            case JET -> 55;
        };
    }

    // ---------------- thinking ----------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        if (ammo < 0) ammo = magazine();
        if (cooldown > 0) cooldown--;
        if (still > 0) still--;
        if (bashCooldown > 0) bashCooldown--;
        if (bashWindup > 0 && --bashWindup == 0) strikeBash(level);
        if (bashSoundCooldown > 0) bashSoundCooldown--;
        if (reloadSoundIn > 0 && --reloadSoundIn == 0) {
            // Between fights the top-up is kept quiet.
            playSound(TurretMod.GUN_RELOAD.get(), target != null ? 0.6F : 0.3F, unit() == UnitType.TROOPER ? 0.7F : 1F);
        }

        if (tickCount % 8 == 0 || (target != null && !target.isAlive())) target = findTarget();
        if (tickCount % 20 == 0) {
            drawAggro(level);
            if (target == null && getHealth() < getMaxHealth() && hurtTime == 0) heal(1F);
        }

        if (reloading > 0 && --reloading == 0) {
            ammo = magazine();
        }
        if (ammo <= 0 && reloading == 0 && burst == 0) reload();
        // Top up between fights.
        if (target == null && reloading == 0 && ammo < magazine() && tickCount % 40 == 0) reload();

        boolean spraying = false;
        if (target != null) {
            double distance = distanceTo(target);
            boolean sees = hasLineOfSight(target);
            move(distance, sees);
            if (sees && distance <= unit().range) spraying = fight(level, distance);
        } else {
            burst = 0;
            patrol(level);
        }
        if (unit() == UnitType.JET) jet(level);
        entityData.set(SPRAYING, spraying);
        entityData.set(ACTION, reloading > 0 ? RELOAD : target != null ? AIM : IDLE);
    }

    private void reload() {
        reloading = reloadTicks();
        // Wait for the last shot to ring out before the magazine clatters.
        reloadSoundIn = unit() == UnitType.TROOPER ? 24 : unit() == UnitType.FLAME ? 14 : 10;
    }

    private boolean isEnemy(Mob mob) {
        if (mob == this || mob instanceof Soldier || mob instanceof DropTrooper || !mob.isAlive() || mob.isInvulnerable()) return false;
        TargetMode group = TargetMode.of(mob);
        if (group == TargetMode.HOSTILE) return true;
        // Neutral mobs only once they start a fight with our side.
        return group == TargetMode.NEUTRAL && (mob.getTarget() instanceof Player || mob.getTarget() instanceof Soldier
                || mob.getTarget() instanceof DropTrooper);
    }

    /** Also used by bullets, rockets and flames, so nothing friendly ever gets hurt. */
    @Override
    public boolean canHarm(LivingEntity entity) {
        return entity instanceof Mob mob && isEnemy(mob);
    }

    private Mob findTarget() {
        double reach = unit().range + 6;
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(reach, 10, reach),
                        mob -> isEnemy(mob) && hasLineOfSight(mob))
                .stream().min(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))).orElse(null);
    }

    /** Monsters near a soldier that have nothing else to do come after it. */
    private void drawAggro(ServerLevel level) {
        for (Monster monster : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(14))) {
            if (monster.getTarget() == null && !(monster instanceof Creeper) && !(monster instanceof EnderMan)
                    && TargetMode.of(monster) == TargetMode.HOSTILE && monster.hasLineOfSight(this)) {
                monster.setTarget(this);
            }
        }
    }

    private void face(LivingEntity entity) {
        getLookControl().setLookAt(entity, 40F, 40F);
        float yaw = (float) (Mth.atan2(entity.getZ() - getZ(), entity.getX() - getX()) * Mth.RAD_TO_DEG) - 90F;
        setYRot(yaw);
        yBodyRot = yaw;
    }

    private void move(double distance, boolean sees) {
        if (unit() == UnitType.JET) { // flight is steered every tick in jet()
            getNavigation().stop();
            if (sees) face(target);
            return;
        }
        // Riot troopers always close in, even while shooting.
        if (unit() == UnitType.RIOTER) {
            if (distance > 2.0 || !sees) {
                if (tickCount % 5 == 0) getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
                face(target);
            }
            return;
        }
        if (!sees || distance > unit().range - 1) {
            if (reloading == 0 && tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
            return;
        }
        getNavigation().stop();
        face(target);
        double tooClose = unit() == UnitType.FLAME ? 3.0 : 6.0;
        // Stand still while shooting or reloading, otherwise walk backwards from anything close.
        if (reloading == 0 && still == 0 && burst == 0 && distance < tooClose) {
            getMoveControl().strafe(-0.8F, 0F);
        } else {
            setZza(0F);
            setXxa(0F);
        }
    }

    /** Returns true while the flamethrower is spraying. */
    private boolean fight(ServerLevel level, double distance) {
        if (unit() == UnitType.RIOTER && distance < 2.6 && bashCooldown == 0) bash();
        if (bashWindup > 0) return false;
        if (reloading > 0) return false;

        if (unit() == UnitType.FLAME) {
            if (ammo <= 0) return false;
            face(target);
            still = 2;
            ammo--;
            if (tickCount % 4 == 0) flame(level);
            return true;
        }

        if (burst > 0) {
            face(target);
            still = 4;
            if (--burstTimer <= 0) {
                fire();
                burst--;
                burstTimer = unit() == UnitType.TROOPER ? 10 : 3; // rockets leave half a second apart, as in the recording
            }
        } else if (cooldown == 0 && ammo > 0) {
            face(target);
            switch (unit()) {
                case SCOUT -> {
                    burst = rank() >= 2 ? 3 : 1;
                    cooldown = rank() >= 2 ? 22 : 16;
                }
                case TROOPER -> {
                    burst = 4;
                    cooldown = 30;
                }
                case JET -> {
                    burst = 4;
                    cooldown = 20;
                }
                case RAIL -> {
                    burst = 1;
                    cooldown = 40;
                }
                default -> {
                    burst = 1;
                    cooldown = 18;
                }
            }
            burstTimer = 4; // brings the weapon up first
            still = 8;
        }
        return false;
    }

    private void fire() {
        if (ammo <= 0 || target == null) return;
        ammo--;
        Vec3 from = new Vec3(getX(), getY() + 1.3, getZ());
        Vec3 to = target.getBoundingBox().getCenter();
        Vec3 dir = to.subtract(from).normalize();

        int kind = Shot.BULLET;
        float damage = 3F;
        if (unit() == UnitType.SCOUT) {
            // Pistol 1, first rifle 0.5 a bullet, second rifle 1 a bullet.
            damage = rank() == 2 ? 0.5F : 1F;
        }
        double speed = 3.0;
        switch (unit()) {
            case TROOPER -> {
                kind = Shot.ROCKET;
                damage = 7F;
                speed = 1.1;
            }
            case RAIL -> {
                kind = Shot.PLASMA;
                damage = 14F;
                speed = 2.0;
            }
            default -> {
            }
        }
        Shot shot = new Shot(TurretMod.SHOT_ENTITY.get(), level());
        shot.launch(this, kind, damage, from.add(dir.scale(0.3)), dir.scale(speed));
        level().addFreshEntity(shot);
        // The client plays the sound off this counter, in step with the muzzle flash.
        // The low bit marks the last shot of a burst, which gets the long tail.
        boolean last = burst <= 1 || ammo == 0;
        entityData.set(SHOTS, ((entityData.get(SHOTS) >> 1) + 1) << 1 | (last ? 1 : 0));
    }

    /** Starts the swing; the hit lands when the shield comes forward a quarter second later. */
    private void bash() {
        bashCooldown = 30;
        bashWindup = 5;
        face(target);
        entityData.set(BASHES, entityData.get(BASHES) + 1);
    }

    private void strikeBash(ServerLevel level) {
        if (target == null || !target.isAlive() || distanceTo(target) > 3.2) return;
        target.invulnerableTime = 0;
        if (target.hurt(damageSources().mobAttack(this), 4F)) {
            target.knockback(1.3, getX() - target.getX(), getZ() - target.getZ());
            target.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 12, 0.2, 0.3, 0.2, 0.3);
        playSound(TurretMod.SHIELD_BASH.get(), 1.0F, 0.85F + random.nextFloat() * 0.15F);
    }

    /** Burns every enemy in a cone in front of the nozzle. */
    private void flame(ServerLevel level) {
        Vec3 from = new Vec3(getX(), getY() + 1.1, getZ());
        Vec3 dir = target.getBoundingBox().getCenter().subtract(from).normalize();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(6.5), mob -> isEnemy(mob))) {
            Vec3 to = mob.getBoundingBox().getCenter().subtract(from);
            double length = to.length();
            if (length > 6.5 || (length > 1.2 && to.normalize().dot(dir) < 0.85) || !hasLineOfSight(mob)) continue;
            mob.invulnerableTime = 0;
            Vec3 motion = mob.getDeltaMovement();
            mob.hurt(damageSources().mobAttack(this), 1.5F);
            mob.setDeltaMovement(motion); // fire does not push: undo the knockback that came with the hit
            mob.igniteForSeconds(3F);
        }
    }

    /** Walks the patrol points in order, or guards the barracks if there are none. */
    private void patrol(ServerLevel level) {
        if (home == null || tickCount % 10 != 0) return;
        List<BlockPos> points = List.of();
        if (level.getBlockEntity(home) instanceof BarracksBlockEntity barracks) {
            points = barracks.points();
            if (routeSeen != barracks.routeVersion()) { // new orders: head for point one
                routeSeen = barracks.routeVersion();
                patrolIndex = 0;
                patrolWait = 0;
                patrolStuck = 0;
                getNavigation().stop();
            }
        }
        if (!points.isEmpty()) {
            BlockPos point = points.get(patrolIndex % points.size());
            // Spread out a little so the squad does not stand in one spot.
            double x = point.getX() + 0.5 + (getId() % 3 - 1) * 0.9;
            double z = point.getZ() + 0.5 + (getId() / 3 % 3 - 1) * 0.9;
            if (unit() == UnitType.JET && jetTravel(level, x, point.getY(), z)) {
                patrolStuck += 10;
                if (patrolStuck > 900 && points.size() > 1) {
                    patrolStuck = 0;
                    patrolIndex++;
                }
            } else if (distanceToSqr(x, point.getY(), z) < 6) {
                getNavigation().stop();
                patrolWait += 10;
                patrolStuck = 0;
                if (patrolWait >= 60 && points.size() > 1) {
                    patrolWait = 0;
                    patrolIndex++;
                }
            } else if ((patrolStuck += 10) > 900 && points.size() > 1) {
                patrolStuck = 0; // 45 seconds without arriving: skip a point that cannot be reached
                patrolIndex++;
            } else if (!marchTo(level, x, point.getY(), z)) {
                marchTo(level, point.getX() + 0.5, point.getY(), point.getZ() + 0.5);
            }
        } else if (unit() == UnitType.JET
                && jetTravel(level, home.getX() + 0.5, home.getY(), home.getZ() + 0.5)) {
            return;
        } else if (distanceToSqr(Vec3.atCenterOf(home)) > 64) {
            getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
        } else if (getNavigation().isDone() && random.nextInt(12) == 0) {
            getNavigation().moveTo(home.getX() + random.nextInt(9) - 4, home.getY(),
                    home.getZ() + random.nextInt(9) - 4, 0.6);
        }
    }

    /** Long legs are walked in shorter hops, which the path finder handles far better. */
    private boolean marchTo(ServerLevel level, double x, double y, double z) {
        double dx = x - getX(), dz = z - getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length > 24 && home != null) {
            BlockPos hop = PatrolSpots.find(level, home,
                    Mth.floor(getX() + dx / length * 16), Mth.floor(getZ() + dz / length * 16));
            if (hop != null && getNavigation().moveTo(hop.getX() + 0.5, hop.getY(), hop.getZ() + 0.5, 0.8)) return true;
        }
        return getNavigation().moveTo(x, y, z, 0.8);
    }

    // ---------------- jet pack ----------------

    /** Decides whether a patrol leg is long enough to fly. Under a roof the trooper walks. */
    private boolean jetTravel(ServerLevel level, double x, double y, double z) {
        double dx = x - getX(), dz = z - getZ();
        double flat = dx * dx + dz * dz;
        // Takes off beyond 14 blocks and stays up until 5 from the goal.
        boolean go = level.canSeeSky(blockPosition().above()) && flat > (flyGoal == null ? 14 * 14 : 5 * 5);
        flyGoal = go ? new Vec3(x, y, z) : null;
        if (go) getNavigation().stop();
        return go;
    }

    private void jet(ServerLevel level) {
        Vec3 goal = null;
        if (target != null) {
            flyGoal = null;
            // Hover about nine blocks out and five up, climbing higher to see over cover.
            boolean sees = hasLineOfSight(target);
            double dx = getX() - target.getX(), dz = getZ() - target.getZ();
            double flat = Math.sqrt(dx * dx + dz * dz);
            double x = getX(), z = getZ();
            double wanted = sees ? 9 : 5;
            if (flat > wanted + 1.5 || flat < 5) {
                double nx = flat < 0.01 ? 1 : dx / flat, nz = flat < 0.01 ? 0 : dz / flat;
                x = target.getX() + nx * wanted;
                z = target.getZ() + nz * wanted;
            }
            goal = new Vec3(x, target.getY() + (sees ? 5 : 9), z);
        } else if (flyGoal != null) {
            Vec3 ahead = flyGoal.subtract(position()).multiply(1, 0, 1).normalize().scale(4).add(position());
            int ground = Math.max(surface(level, getX(), getZ()), surface(level, ahead.x, ahead.z));
            goal = new Vec3(flyGoal.x, Math.max(flyGoal.y, ground) + 5, flyGoal.z);
        }

        if (goal != null) {
            setNoGravity(true);
            landing = true;
            Vec3 push = goal.add(0, Math.sin(tickCount * 0.15) * 0.3, 0).subtract(position()).scale(0.15);
            // Shooting costs speed: under half as fast while a burst is going out.
            double top = target != null && (burst > 0 || still > 0) ? JET_FIRING_SPEED : 0.42;
            if (push.length() > top) push = push.normalize().scale(top);
            if (horizontalCollision) push = new Vec3(push.x, 0.3, push.z); // climb over walls
            if (onGround() && push.y < 0.2) push = new Vec3(push.x, 0.2, push.z);
            setDeltaMovement(getDeltaMovement().lerp(push, 0.35));
        } else {
            setNoGravity(false);
            if (onGround() || isInWater()) landing = false;
            else if (landing && getDeltaMovement().y < -0.22) { // thrusters soften the drop
                setDeltaMovement(getDeltaMovement().x * 0.9, -0.22, getDeltaMovement().z * 0.9);
            }
        }
        resetFallDistance();
        entityData.set(FLYING, goal != null || landing && !onGround());
    }

    private static int surface(ServerLevel level, double x, double z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return unit() != UnitType.JET && super.causeFallDamage(distance, multiplier, source);
    }

    // ---------------- damage and death ----------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // No accidental friendly fire in survival.
        if (source.getEntity() instanceof Player player && !player.isCreative()) return false;
        Vec3 origin = source.getSourcePosition();
        if (unit() == UnitType.RIOTER && origin != null) {
            Vec3 to = origin.subtract(position()).multiply(1, 0, 1).normalize();
            if (to.dot(Vec3.directionFromRotation(0, yBodyRot)) > 0.3) {
                amount *= 0.4F; // the shield takes most of it
                if (bashSoundCooldown == 0) {
                    playSound(SoundEvents.SHIELD_BLOCK, 0.6F, 0.95F + random.nextFloat() * 0.2F);
                    bashSoundCooldown = 10;
                }
            }
        }
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && home != null
                && level().getBlockEntity(home) instanceof BarracksBlockEntity barracks) {
            barracks.lose(getUUID());
        }
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean shouldShowName() {
        return false;
    }

    @Override
    public boolean isCustomNameVisible() {
        return false;
    }

    // ---------------- client animation ----------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        oldAim = aim;
        aim = Mth.clamp(aim + (action() == AIM ? 0.25F : -0.15F), 0F, 1F);
        reloadTime = action() == RELOAD ? reloadTime + 1 : 0;
        if (!synced) { // a soldier coming into view must not replay old shots
            synced = true;
            seenShots = entityData.get(SHOTS);
            seenBashes = entityData.get(BASHES);
        }
        oldFly = fly;
        fly = Mth.clamp(fly + (flying() ? 0.15F : -0.15F), 0F, 1F);
        if (flying()) {
            clientJet.accept(this);
            jetEffects();
        }
        if (shotAge < 100) shotAge++;
        if (bashAge < 100) bashAge++;
        if (entityData.get(SHOTS) != seenShots) {
            seenShots = entityData.get(SHOTS);
            shotAge = 0;
            shotEffects();
            clientShot.accept(this);
        }
        if (entityData.get(BASHES) != seenBashes) {
            seenBashes = entityData.get(BASHES);
            bashAge = 0;
        }
        if (spraying()) {
            clientSpray.accept(this);
            if (sprayStop > 0) sprayTicks = 0;
            sprayStop = 0;
            sprayTicks = Math.min(sprayTicks + 1, 1000);
            if (random.nextInt(3) == 0) { // stray embers
                Vec3 look = Vec3.directionFromRotation(getXRot(), getYHeadRot());
                Vec3 at = position().add(0, 0.9, 0).add(look.scale(1.5 + random.nextDouble() * 3));
                level().addParticle(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, look.x * 0.12, 0.03, look.z * 0.12);
            }
        } else if (sprayTicks > 0 && ++sprayStop > 12) {
            sprayTicks = 0;
            sprayStop = 0;
        }
    }

    /** Flame and exhaust from the two nozzles on the back. */
    private void jetEffects() {
        Vec3 look = Vec3.directionFromRotation(0, yBodyRot);
        Vec3 back = position().add(0, 0.75, 0).subtract(look.scale(0.38));
        for (int side = -1; side <= 1; side += 2) {
            double x = back.x - look.z * side * 0.2, z = back.z + look.x * side * 0.2;
            level().addParticle(ParticleTypes.FLAME, x, back.y, z, random.nextGaussian() * 0.01, -0.22,
                    random.nextGaussian() * 0.01);
            if (tickCount % 3 == 0) {
                level().addParticle(ParticleTypes.SMOKE, x, back.y - 0.3, z, random.nextGaussian() * 0.03, -0.12,
                        random.nextGaussian() * 0.03);
            }
        }
    }

    /** Smoke and sparks left hanging at the muzzle. */
    private void shotEffects() {
        Vec3 look = Vec3.directionFromRotation(getXRot(), yBodyRot);
        Vec3 muzzle = position().add(0, 1.15, 0).add(look.scale(1.2));
        switch (unit()) {
            case TROOPER -> {
                Vec3 rear = position().add(0, 1.1, 0).subtract(look.scale(0.4));
                for (int i = 0; i < 6; i++) {
                    level().addParticle(ParticleTypes.LARGE_SMOKE, rear.x, rear.y, rear.z,
                            -look.x * 0.12 + random.nextGaussian() * 0.02, 0.02, -look.z * 0.12 + random.nextGaussian() * 0.02);
                }
                level().addParticle(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 0, 0.03, 0);
            }
            case RAIL -> {
                for (int i = 0; i < 9; i++) {
                    level().addParticle(ParticleTypes.ELECTRIC_SPARK, muzzle.x, muzzle.y, muzzle.z,
                            look.x * 0.6 + random.nextGaussian() * 0.35, random.nextGaussian() * 0.35,
                            look.z * 0.6 + random.nextGaussian() * 0.35);
                }
            }
            default -> level().addParticle(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z,
                    look.x * 0.02, 0.02, look.z * 0.02);
        }
    }

    /** Changes with every shot, so each muzzle flash looks a little different. */
    public int recoilSeed() {
        return seenShots >> 1;
    }

    /** Whether the latest shot ended its burst. */
    public boolean lastOfBurst() {
        return (seenShots & 1) == 1;
    }

    /** How long a full reload takes, so the animation can be timed to it. */
    public int reloadLength() {
        return reloadTicks();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Unit", entityData.get(UNIT));
        tag.putInt("Rank", rank());
        tag.putInt("Ammo", ammo);
        if (home != null) tag.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(UNIT, tag.getInt("Unit"));
        entityData.set(RANK, Math.max(1, tag.getInt("Rank")));
        ammo = tag.contains("Ammo") ? tag.getInt("Ammo") : -1;
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
    }
}
