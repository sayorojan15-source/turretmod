package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public class TurretBlockEntity extends BlockEntity implements MenuProvider {
    // Tuning values
    public static final int BASE_HEALTH = 100, HEALTH_PER_LEVEL = 50;
    public static final int RANGE_PER_LEVEL = 4;
    public static final int UPGRADE_SLOTS = 3, MAX_LEVEL = 3; // slots: range, damage, armor
    public static final int AMMO_SLOTS = 4;
    private static final double AGGRO_RANGE = 10.0;
    private static final double KNOCKBACK = 0.12;
    private static final int RETARGET_TICKS = 3;   // how often it looks for a closer mob
    private static final double SWITCH_MARGIN = 1.0; // how much closer (blocks) before it switches
    private static final int ROCKET_LOCK_TICKS = 20, ROCKET_RELOAD_TICKS = 40;
    private static final int TESLA_CHARGE_TICKS = 12, TESLA_RELOAD_TICKS = 24, TESLA_MAX_HITS = 4;
    private static final double TESLA_JUMP = 4.5;
    private static final double ROCKET_SPEED = 0.9, BLAST_RADIUS = 3.0;

    /** A rocket in flight. The server uses it for damage, the client for drawing. */
    public static class Rocket {
        public Vec3 pos, oldPos, velocity;
        final int targetId;
        Vec3 aim;
        int age;

        Rocket(Vec3 pos, Vec3 velocity, int targetId, Vec3 aim) {
            this.pos = this.oldPos = pos;
            this.velocity = velocity;
            this.targetId = targetId;
            this.aim = aim;
        }
    }

    /** A spent casing, positioned relative to the turret's pivot. Client only. */
    public static class Casing {
        public Vec3 pos, oldPos, velocity;
        public float spin, oldSpin;
        public int age;
        boolean landed;
    }

    /** A visible bullet. Client only. */
    public static class Tracer {
        public final Vec3 offset, direction; // offset from the pivot to the muzzle
        public final double length, start;
        public double travelled, oldTravelled;

        Tracer(Vec3 offset, Vec3 direction, double length, double start) {
            this.start = start;
            this.offset = offset;
            this.direction = direction;
            this.length = length;
        }
    }

    /** A rocket explosion being drawn. Client only. */
    public static class Blast {
        public static final int LIFETIME = 34;
        public final Vec3 pos;
        public final long seed;
        public int age;

        Blast(Vec3 pos, long seed) {
            this.pos = pos;
            this.seed = seed;
        }
    }

    public final List<Blast> blasts = new ArrayList<>();
    public final List<Rocket> rockets = new ArrayList<>();
    public final List<Casing> casings = new ArrayList<>();
    public final List<Tracer> tracers = new ArrayList<>();
    private int reload;
    private int shots;              // rockets launched, synced so clients can draw them
    private int seenShots = -1;
    private int clientTicks;

    /** A lightning strike being drawn: the coil, then each mob it jumped to. Client only. */
    public static class Arc {
        public static final int LIFETIME = 7;
        public final List<Vec3> points;
        public final long seed;
        public int age;

        Arc(List<Vec3> points, long seed) {
            this.points = points;
            this.seed = seed;
        }
    }

    public final List<Arc> arcs = new ArrayList<>();
    private int[] chain = new int[0]; // mobs hit by the last tesla strike
    private int deploy;               // ticks left in the set-up animation
    private float facing;

    public float facing() {
        return facing;
    }

    public TurretKind kind() {
        return TurretKind.of(getBlockState());
    }

    /** Called when the turret is placed. */
    public void startDeploy(float yawDegrees) {
        deploy = kind().deployTicks;
        facing = yawDegrees;
        health = lastMaxHealth = maxHealth(); // full health for this turret type
        yaw = oldYaw = yawDegrees;
        if (level instanceof ServerLevel server) {
            play(server, TurretMod.DEPLOY_MINIGUN.get(), 1.0F); // building sound for every turret
            sync();
        }
    }

    /** 0 when just placed, 1 when fully set up. */
    public float deployProgress(float partial) {
        if (deploy <= 0) return 1F;
        return Mth.clamp(1F - (deploy - partial) / kind().deployTicks, 0F, 1F);
    }

    private static final int SPIN_UP_TICKS = 26; // matches the spin-up sound
    private static final int SPIN_HOLD = 5;      // bridges the gap between one target and the next

    public final ItemStackHandler ammo = new ItemStackHandler(AMMO_SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(kind().ammo());
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    public static Item upgradeItem(int slot) {
        return switch (slot) {
            case 0 -> TurretMod.RANGE_UPGRADE.get();
            case 1 -> TurretMod.DAMAGE_UPGRADE.get();
            default -> TurretMod.ARMOR_UPGRADE.get();
        };
    }

    public final ItemStackHandler upgrades = new ItemStackHandler(UPGRADE_SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(upgradeItem(slot));
        }

        @Override
        public int getSlotLimit(int slot) {
            return MAX_LEVEL;
        }

        @Override
        protected void onContentsChanged(int slot) {
            // Keep the same health percentage when armor is added or removed.
            int newMax = maxHealth();
            if (newMax != lastMaxHealth) {
                health = Math.max(1, health * newMax / lastMaxHealth);
                lastMaxHealth = newMax;
            }
            setChanged();
        }
    };

    private int level(int slot) {
        return Math.min(MAX_LEVEL, upgrades.getStackInSlot(slot).getCount());
    }

    private double range() {
        return kind().range + level(0) * RANGE_PER_LEVEL;
    }

    public int maxHealth() {
        return kind().baseHealth + level(2) * HEALTH_PER_LEVEL;
    }

    // Values shown in the menu
    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> health;
                case 1 -> totalRounds();
                case 2 -> modes;
                case 3 -> maxHealth();
                case 4 -> kind().ordinal();
                case 5 -> priority.ordinal();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 6;
        }
    };

    private int modes = TargetMode.HOSTILE.bit();
    private Priority priority = Priority.CLOSEST;
    private int health = BASE_HEALTH;
    private int lastMaxHealth = BASE_HEALTH;
    public static Consumer<TurretBlockEntity> clientSounds = turret -> { }; // set on the client
    public Object soundState;
    private int rounds; // left in the current belt
    private int targetId = -1;
    private boolean spinning;
    private boolean firing;
    private int spinTicks;
    private int idleTicks;
    private final Set<UUID> provoked = new HashSet<>();

    // Client-side animation
    public float yaw, oldYaw, pitch, oldPitch, spin, oldSpin;
    private float spinSpeed;

    public TurretBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.TURRET_BE.get(), pos, state);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(switch (kind()) {
            case MINIGUN -> "gui.turretmod.title";
            case ROCKET -> "gui.turretmod.rocket_title";
            case TESLA -> "gui.turretmod.tesla_title";
            case HEAVY -> "gui.turretmod.heavy_title";
        });
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new TurretMenu(id, inventory, worldPosition);
    }

    public void toggleMode(TargetMode mode) {
        modes ^= mode.bit();
        setChanged();
    }

    public int getHealth() {
        return health;
    }

    public boolean isDamaged() {
        return health < maxHealth();
    }

    public void repair(int amount) {
        health = Math.min(maxHealth(), health + amount);
        setChanged();
    }

    public void dropAmmo() {
        if (level == null) return;
        for (int i = 0; i < ammo.getSlots(); i++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    ammo.getStackInSlot(i));
            ammo.setStackInSlot(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < upgrades.getSlots(); i++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    upgrades.getStackInSlot(i).copy());
        }
    }

    private int totalRounds() {
        int total = rounds;
        for (int i = 0; i < ammo.getSlots(); i++) {
            total += ammo.getStackInSlot(i).getCount() * kind().roundsPerItem;
        }
        return total;
    }

    private boolean useRound() {
        if (rounds <= 0) {
            for (int i = 0; i < ammo.getSlots(); i++) {
                if (!ammo.extractItem(i, 1, false).isEmpty()) {
                    rounds = kind().roundsPerItem;
                    break;
                }
            }
        }
        if (rounds <= 0) return false;
        rounds--;
        setChanged();
        return true;
    }

    private Vec3 pivot() {
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, kind().pivotHeight, 0.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TurretBlockEntity turret) {
        if (level.isClientSide) {
            turret.animate(level);
        } else {
            ServerLevel server = (ServerLevel) level;
            turret.shooting(server);
            turret.updateRockets(server);
            turret.takeAttacks(server);
        }
    }

    /** Picks a mob by the chosen priority, sticking with the current one unless another is clearly better. */
    private Mob chooseTarget(ServerLevel level) {
        Mob current = level.getEntity(targetId) instanceof Mob mob && isValid(level, mob) ? mob : null;
        if (current != null) {
            int every = priority == Priority.RANDOM ? 40 : RETARGET_TICKS;
            if (level.getGameTime() % every != 0) return current;
        }

        List<Mob> found = level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(range()),
                mob -> isValid(level, mob));
        if (found.isEmpty()) return null;
        if (priority == Priority.RANDOM) return found.get(level.random.nextInt(found.size()));

        Mob best = found.stream().min(Comparator.comparingDouble(this::score)).orElse(null);
        if (current == null) return best;
        // Only switch for a real improvement, so it does not twitch between similar mobs.
        return score(current) - score(best) > SWITCH_MARGIN ? best : current;
    }

    /** Lower is better. Strength is measured in health. */
    private double score(Mob mob) {
        return switch (priority) {
            case FURTHEST -> -Math.sqrt(mob.distanceToSqr(pivot()));
            case WEAKEST -> mob.getHealth();
            case STRONGEST -> -mob.getMaxHealth();
            default -> Math.sqrt(mob.distanceToSqr(pivot()));
        };
    }

    public void setPriority(Priority value) {
        priority = value;
        targetId = -1;
        sync();
    }

    private void shooting(ServerLevel level) {
        if (deploy > 0) {
            if (--deploy == 0) setChanged();
            return;
        }
        // A redstone signal switches the turret off.
        boolean active = !level.hasNeighborSignal(worldPosition) && totalRounds() > 0;
        Mob target = active ? chooseTarget(level) : null;

        if (kind() == TurretKind.ROCKET) {
            rocketControl(level, target);
            return;
        }
        if (kind() == TurretKind.TESLA) {
            teslaControl(level, target);
            return;
        }

        boolean wasSpinning = spinning;
        boolean wasFiring = firing;
        if (target != null) {
            if (!spinning) {
                spinning = true;
                spinTicks = 0;
            }
            idleTicks = 0;
            spinTicks++;
            firing = false;
            if (spinTicks >= SPIN_UP_TICKS && totalRounds() > 0) {
                firing = true;
                if (spinTicks % kind().fireInterval == 0 && useRound()) {
                    shoot(level, target);
                }
            }
        } else if (spinning && ++idleTicks >= SPIN_HOLD) {
            spinning = false;
            firing = false;
        }

        int id = target == null ? -1 : target.getId();
        if (id != targetId || spinning != wasSpinning || firing != wasFiring) {
            targetId = id;
            sync();
        }
    }

    private void rocketControl(ServerLevel level, Mob target) {
        if (reload > 0) reload--;
        int id = target == null ? -1 : target.getId();
        if (id != targetId) {
            if (targetId == -1) {
                spinTicks = 0;
                play(level, TurretMod.ROCKET_LOCK.get(), 1.0F);
            }
            targetId = id;
            sync();
        }
        if (target != null && ++spinTicks >= ROCKET_LOCK_TICKS && reload == 0 && useRound()) {
            reload = ROCKET_RELOAD_TICKS;
            provoked.add(target.getUUID());
            rockets.add(newRocket(target));
            play(level, TurretMod.ROCKET_LAUNCH.get(), 0.95F + level.random.nextFloat() * 0.1F);
            shots++;
            sync();
        }
    }

    private void teslaControl(ServerLevel level, Mob target) {
        if (reload > 0) reload--;
        int id = target == null ? -1 : target.getId();
        if (id != targetId) {
            if (targetId == -1) {
                spinTicks = 0;
                play(level, TurretMod.TESLA_CHARGE.get(), 1.0F);
            }
            targetId = id;
            sync();
        }
        if (target == null || ++spinTicks < TESLA_CHARGE_TICKS || reload > 0 || !useRound()) return;
        reload = TESLA_RELOAD_TICKS;

        // Hit the target, then jump to the nearest mob that has not been hit yet.
        List<Mob> hit = new ArrayList<>();
        Mob next = target;
        while (next != null && hit.size() < TESLA_MAX_HITS) {
            hit.add(next);
            Mob from = next;
            next = level.getEntitiesOfClass(Mob.class, from.getBoundingBox().inflate(TESLA_JUMP),
                            mob -> !hit.contains(mob) && isValid(level, mob))
                    .stream()
                    .min(Comparator.comparingDouble(mob -> mob.distanceToSqr(from)))
                    .orElse(null);
        }
        chain = hit.stream().mapToInt(Entity::getId).toArray();

        float damage = kind().damage(level(1));
        for (Mob mob : hit) {
            Vec3 at = mob.getBoundingBox().getCenter();
            provoked.add(mob.getUUID());
            mob.invulnerableTime = 0;
            mob.hurt(level.damageSources().generic(), damage);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 14, 0.3, 0.4, 0.3, 0.1);
            damage *= 0.75F;
        }
        play(level, TurretMod.TESLA_ZAP.get(), 0.95F + level.random.nextFloat() * 0.1F);
        shots++;
        sync();
    }

    private Rocket newRocket(Entity target) {
        Vec3 aim = target.getBoundingBox().getCenter();
        Vec3 dir = aim.subtract(pivot()).normalize();
        return new Rocket(pivot().add(dir.scale(0.8)), dir.scale(ROCKET_SPEED), target.getId(), aim);
    }

    /** Homes a rocket in on its target. Returns true once it should explode. */
    private boolean fly(Level level, Rocket rocket) {
        Entity target = level.getEntity(rocket.targetId);
        if (target != null && target.isAlive()) rocket.aim = target.getBoundingBox().getCenter();
        rocket.oldPos = rocket.pos;
        Vec3 toAim = rocket.aim.subtract(rocket.pos);
        if (toAim.length() <= ROCKET_SPEED) {
            rocket.pos = rocket.aim;
            return true;
        }
        rocket.velocity = rocket.velocity.scale(0.5).add(toAim.normalize().scale(ROCKET_SPEED * 0.5))
                .normalize().scale(ROCKET_SPEED);
        Vec3 next = rocket.pos.add(rocket.velocity);
        HitResult hit = level.clip(new ClipContext(rocket.pos, next, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        boolean hitWall = hit.getType() != HitResult.Type.MISS
                && !(hit instanceof BlockHitResult block && isOwn(level, block.getBlockPos()));
        rocket.pos = hitWall ? hit.getLocation() : next;
        return hitWall || ++rocket.age > 80;
    }

    private void updateRockets(ServerLevel level) {
        for (Iterator<Rocket> it = rockets.iterator(); it.hasNext(); ) {
            Rocket rocket = it.next();
            if (fly(level, rocket)) {
                explode(level, rocket.pos);
                it.remove();
            }
        }
    }

    /** Damages only mobs the turret is allowed to target. No blocks, players or pets are hurt. */
    private void explode(ServerLevel level, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, TurretMod.ROCKET_EXPLODE.get(), SoundSource.BLOCKS, 3.0F,
                0.95F + level.random.nextFloat() * 0.1F);
        float damage = TurretKind.ROCKET.damage(level(1));
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(BLAST_RADIUS))) {
            TargetMode group = TargetMode.of(mob);
            double distance = mob.getBoundingBox().getCenter().distanceTo(at);
            if (group == null || (modes & group.bit()) == 0 || distance > BLAST_RADIUS) continue;
            provoked.add(mob.getUUID());
            mob.invulnerableTime = 0;
            if (mob.hurt(level.damageSources().generic(), damage * (float) (1 - distance / (BLAST_RADIUS * 2)))) {
                Vec3 push = mob.position().subtract(at).normalize();
                mob.knockback(0.6, -push.x, -push.z);
                mob.hurtMarked = true;
            }
        }
    }

    private boolean isValid(Level level, Mob mob) {
        Vec3 start = pivot();
        Vec3 end = mob.getBoundingBox().getCenter();
        TargetMode group = TargetMode.of(mob);
        if (!mob.isAlive() || mob.isInvulnerable() || group == null || (modes & group.bit()) == 0) return false;
        if (start.distanceToSqr(end) > range() * range()) return false;
        // Look along the line of sight, stepping through the turret's own hitbox.
        Vec3 step = end.subtract(start).normalize().scale(0.35);
        Vec3 from = start;
        for (int i = 0; i < 24; i++) {
            BlockHitResult hit = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) return true;
            if (!isOwn(level, hit.getBlockPos())) return false;
            from = hit.getLocation().add(step);
            if (from.distanceToSqr(start) >= start.distanceToSqr(end)) return true;
        }
        return false;
    }

    /** True for this turret's own blocks. */
    private boolean isOwn(Level level, BlockPos pos) {
        if (pos.equals(worldPosition)) return true;
        BlockState state = level.getBlockState(pos);
        return state.is(TurretMod.TURRET_PART.get()) && TurretPartBlock.core(pos, state).equals(worldPosition);
    }

    private void shoot(ServerLevel level, Mob target) {
        Vec3 start = pivot();
        Vec3 path = target.getBoundingBox().getCenter().subtract(start);
        Vec3 dir = path.normalize();
        Vec3 muzzle = start.add(dir.scale(0.95));

        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0.01);

        provoked.add(target.getUUID());
        target.invulnerableTime = 0;
        if (target.hurt(level.damageSources().generic(), kind().damage(level(1)))) {
            // knockback() pushes away from the given direction, so pass it reversed.
            target.knockback(KNOCKBACK, -dir.x, -dir.z);
            target.hurtMarked = true;
        }
    }

    /** Hostile mobs, and anything that has been shot, walk up and hit the turret. */
    private void takeAttacks(ServerLevel level) {
        if (level.getGameTime() % 10 != 0) return;
        boolean hitTick = level.getGameTime() % 20 == 0;
        Vec3 center = Vec3.atCenterOf(worldPosition);

        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(AGGRO_RANGE))) {
            TargetMode group = TargetMode.of(mob);
            boolean angry = group == TargetMode.HOSTILE
                    || (group == TargetMode.NEUTRAL && provoked.contains(mob.getUUID()));
            // Players and other living targets take priority.
            if (!angry || !mob.isAlive() || mob.getTarget() != null) continue;

            double reach = (kind() == TurretKind.HEAVY ? 2.5 : 1.4) + mob.getBbWidth() / 2;
            if (mob.position().distanceToSqr(center.x, mob.getY(), center.z) <= reach * reach
                    && Math.abs(mob.getY() - worldPosition.getY()) < 2) {
                if (hitTick) {
                    mob.getLookControl().setLookAt(center.x, center.y, center.z);
                    mob.swing(InteractionHand.MAIN_HAND);
                    double power = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                            ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0;
                    damage(level, Math.max(1, Mth.ceil(power)));
                    if (health <= 0) return;
                }
            } else {
                mob.getNavigation().moveTo(center.x, worldPosition.getY(), center.z, 1.0);
            }
        }
    }

    private void damage(ServerLevel level, int amount) {
        health -= amount;
        setChanged();
        play(level, SoundEvents.IRON_GOLEM_HURT, 1.2F);
        Vec3 c = Vec3.atCenterOf(worldPosition);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 0.4, c.z, 5, 0.2, 0.2, 0.2, 0.01);

        if (health <= 0) {
            for (Player player : level.players()) {
                if (player.blockPosition().closerThan(worldPosition, 48)) {
                    player.displayClientMessage(Component.translatable("message.turretmod.destroyed"), false);
                }
            }
            play(level, SoundEvents.ANVIL_DESTROY, 0.8F);
            level.destroyBlock(worldPosition, false); // ammo drops, the turret is lost
        }
    }

    private void play(ServerLevel level, SoundEvent sound, float pitchValue) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 1.0F, pitchValue);
    }

    private void animate(Level level) {
        oldYaw = yaw;
        oldPitch = pitch;
        oldSpin = spin;

        if (deploy > 0) {
            deploy--;
            yaw = oldYaw = facing;
        }
        Entity target = targetId == -1 ? null : level.getEntity(targetId);
        if (target != null) {
            Vec3 d = target.getBoundingBox().getCenter().subtract(pivot());
            float wantYaw = (float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG);
            float wantPitch = (float) (Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
            yaw += Mth.wrapDegrees(wantYaw - yaw) * 0.4F;
            pitch += (wantPitch - pitch) * 0.4F;
        } else {
            pitch *= 0.9F;
        }
        spinSpeed = spinning ? Math.min(48F, spinSpeed + 2F) : Math.max(0F, spinSpeed - 1.8F);
        spin += spinSpeed;
        animateEffects(level, target);
        clientSounds.accept(this);
    }

    public boolean isSpinning() {
        return spinning;
    }

    public boolean isFiring() {
        return firing;
    }

    /** The mob currently being aimed at, as seen by the client. */
    public Entity getTargetEntity() {
        return level == null || targetId == -1 ? null : level.getEntity(targetId);
    }

    private void animateEffects(Level level, Entity target) {
        clientTicks++;
        RandomSource random = level.random;

        // Bullets and casings. The heavy turret has a gun on each side and alternates between them.
        if (firing && target != null) {
            boolean heavy = kind() == TurretKind.HEAVY;
            double rad = yaw * Mth.DEG_TO_RAD;
            Vec3 left = new Vec3(Math.cos(rad), 0, -Math.sin(rad));
            Vec3 muzzle = heavy ? left.scale(clientTicks % 2 == 0 ? 1.19 : -1.19) : Vec3.ZERO;
            Vec3 path = target.getBoundingBox().getCenter().subtract(pivot().add(muzzle));
            if (heavy || clientTicks % 2 == 0) tracers.add(new Tracer(muzzle, path.normalize(), path.length(), heavy ? 2.4 : 1.1));

            for (int i = 0; i < 2 && casings.size() < 200; i++) {
                Vec3 side = heavy && i == 1 ? left : left.scale(-1);
                Casing c = new Casing();
                c.pos = c.oldPos = side.scale(heavy ? 1.55 : 0.24);
                c.velocity = side.scale(0.09 + random.nextDouble() * 0.06).add(
                        (random.nextDouble() - 0.5) * 0.04, 0.08 + random.nextDouble() * 0.07,
                        (random.nextDouble() - 0.5) * 0.04);
                c.spin = c.oldSpin = random.nextFloat() * 360F;
                casings.add(c);
            }
        }

        if (firing && target != null && kind() == TurretKind.HEAVY) {
            double rad = yaw * Mth.DEG_TO_RAD;
            Vec3 ahead = target.getBoundingBox().getCenter().subtract(pivot()).normalize();
            Vec3 side = new Vec3(Math.cos(rad), 0, -Math.sin(rad)).scale(clientTicks % 2 == 0 ? 1.19 : -1.19);
            Vec3 at = pivot().add(side).add(ahead.scale(3.0));
            level.addParticle(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, ahead.x * 0.08, 0.02, ahead.z * 0.08);
        }

        for (Iterator<Tracer> it = tracers.iterator(); it.hasNext(); ) {
            Tracer t = it.next();
            t.oldTravelled = t.travelled;
            t.travelled += 2.2;
            if (t.oldTravelled >= t.length) it.remove();
        }

        // Casings fall, bounce to a stop, and stay on the ground for a few seconds.
        for (Iterator<Casing> it = casings.iterator(); it.hasNext(); ) {
            Casing c = it.next();
            c.oldPos = c.pos;
            c.oldSpin = c.spin;
            if (++c.age > 80) {
                it.remove();
                continue;
            }
            if (c.landed) continue;
            c.velocity = c.velocity.add(0, -0.03, 0);
            Vec3 next = c.pos.add(c.velocity);
            Vec3 world = pivot().add(next);
            BlockPos below = BlockPos.containing(world);
            boolean onBlock = !isOwn(level, below)
                    && !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
            if (onBlock || next.y < -pivot().y + worldPosition.getY() - 1.5) {
                double y = onBlock ? below.getY() + 1.03 - pivot().y : next.y;
                c.pos = new Vec3(c.pos.x, y, c.pos.z);
                c.landed = true;
            } else {
                c.pos = next;
                c.spin += 35F;
            }
        }

        for (Iterator<Blast> it = blasts.iterator(); it.hasNext(); ) {
            if (++it.next().age >= Blast.LIFETIME) it.remove();
        }

        for (Iterator<Arc> it = arcs.iterator(); it.hasNext(); ) {
            if (++it.next().age >= Arc.LIFETIME) it.remove();
        }

        // Rockets and lightning start when the server's shot counter goes up
        if (seenShots >= 0 && shots != seenShots) {
            if (kind() == TurretKind.TESLA) {
                List<Vec3> points = new ArrayList<>();
                points.add(pivot());
                for (int id : chain) {
                    Entity hit = level.getEntity(id);
                    if (hit != null) points.add(hit.getBoundingBox().getCenter());
                }
                arcs.add(new Arc(points, random.nextLong()));
            } else if (target != null) {
                rockets.add(newRocket(target));
            }
        }
        seenShots = shots;
        for (Iterator<Rocket> it = rockets.iterator(); it.hasNext(); ) {
            Rocket r = it.next();
            if (fly(level, r)) {
                blasts.add(new Blast(r.pos, random.nextLong()));
                it.remove();
                continue;
            }
            Vec3 tail = r.pos.subtract(r.velocity.scale(0.5));
            level.addParticle(ParticleTypes.FLAME, tail.x, tail.y, tail.z, 0, 0, 0);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, tail.x, tail.y, tail.z, 0, 0.005, 0);
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Modes", modes);
        tag.putString("Priority", priority.name());
        tag.putInt("Health", health);
        tag.putInt("Rounds", rounds);
        tag.put("Ammo", ammo.serializeNBT(registries));
        tag.put("Upgrades", upgrades.serializeNBT(registries));
        tag.putInt("Deploy", deploy);
        tag.putFloat("Facing", facing);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Modes")) modes = tag.getInt("Modes");
        for (Priority value : Priority.values()) {
            if (value.name().equals(tag.getString("Priority"))) priority = value;
        }
        if (tag.contains("Upgrades")) upgrades.deserializeNBT(registries, tag.getCompound("Upgrades"));
        lastMaxHealth = maxHealth();
        if (tag.contains("Health")) health = tag.getInt("Health");
        rounds = tag.getInt("Rounds");
        if (tag.contains("Ammo")) ammo.deserializeNBT(registries, tag.getCompound("Ammo"));
        targetId = tag.contains("Target") ? tag.getInt("Target") : -1;
        spinning = tag.getBoolean("Spinning");
        firing = tag.getBoolean("Firing");
        shots = tag.getInt("Shots");
        chain = tag.getIntArray("Chain");
        deploy = tag.getInt("Deploy");
        facing = tag.getFloat("Facing");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Target", targetId);
        tag.putBoolean("Spinning", spinning);
        tag.putBoolean("Firing", firing);
        tag.putInt("Shots", shots);
        tag.putIntArray("Chain", chain);
        tag.putInt("Deploy", deploy);
        tag.putFloat("Facing", facing);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
