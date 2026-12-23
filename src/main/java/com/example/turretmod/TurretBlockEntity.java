package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ItemParticleOption;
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
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class TurretBlockEntity extends BlockEntity implements MenuProvider {
    // Tuning values
    public static final int MAX_HEALTH = 100;
    public static final int AMMO_SLOTS = 4;
    private static final int ROUNDS_PER_BELT = 25;
    private static final double RANGE = 16.0;
    private static final double AGGRO_RANGE = 10.0;
    private static final float DAMAGE = 1.5F;
    private static final double KNOCKBACK = 0.12;
    private static final int FIRE_INTERVAL = 2;
    private static final int SPIN_UP_TICKS = 26; // matches the spin-up sound
    private static final int SPIN_HOLD = 8;      // short pause before winding down
    private static final int FIRE_SOUND_TICKS = 10; // how often the firing loop restarts

    public final ItemStackHandler ammo = new ItemStackHandler(AMMO_SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(TurretMod.AMMO.get());
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    // Values shown in the menu
    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> health;
                case 1 -> totalRounds();
                case 2 -> modes;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 3;
        }
    };

    private int modes = TargetMode.HOSTILE.bit();
    private int health = MAX_HEALTH;
    private int rounds; // left in the current belt
    private int targetId = -1;
    private boolean spinning;
    private boolean firing;
    private int spinTicks;
    private int idleTicks;
    private int fireSoundTicks;
    private final Set<UUID> provoked = new HashSet<>();

    // Client-side animation
    public float yaw, oldYaw, pitch, oldPitch, spin, oldSpin;
    private float spinSpeed;

    public TurretBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.TURRET_BE.get(), pos, state);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.turretmod.title");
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
        return health < MAX_HEALTH;
    }

    public void repair(int amount) {
        health = Math.min(MAX_HEALTH, health + amount);
        setChanged();
    }

    public void dropAmmo() {
        if (level == null) return;
        for (int i = 0; i < ammo.getSlots(); i++) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    ammo.getStackInSlot(i));
            ammo.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    private int totalRounds() {
        int total = rounds;
        for (int i = 0; i < ammo.getSlots(); i++) {
            total += ammo.getStackInSlot(i).getCount() * ROUNDS_PER_BELT;
        }
        return total;
    }

    private boolean useRound() {
        if (rounds <= 0) {
            for (int i = 0; i < ammo.getSlots(); i++) {
                if (!ammo.extractItem(i, 1, false).isEmpty()) {
                    rounds = ROUNDS_PER_BELT;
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
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, 0.95, 0.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TurretBlockEntity turret) {
        if (level.isClientSide) {
            turret.animate(level);
        } else {
            ServerLevel server = (ServerLevel) level;
            turret.shooting(server);
            turret.takeAttacks(server);
        }
    }

    private void shooting(ServerLevel level) {
        // A redstone signal switches the turret off.
        boolean active = !level.hasNeighborSignal(worldPosition) && totalRounds() > 0;

        Mob target = null;
        if (active) {
            target = level.getEntity(targetId) instanceof Mob mob && isValid(level, mob) ? mob : null;
            if (target == null && level.getGameTime() % 2 == 0) {
                target = level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(RANGE),
                                mob -> isValid(level, mob))
                        .stream()
                        .min(Comparator.comparingDouble(mob -> mob.distanceToSqr(pivot())))
                        .orElse(null);
            }
        }

        boolean wasSpinning = spinning;
        boolean wasFiring = firing;
        firing = false;
        if (fireSoundTicks > 0) fireSoundTicks--;
        if (target != null) {
            if (!spinning) {
                spinning = true;
                spinTicks = 0;
                play(level, TurretMod.SPIN_UP.get(), 1.0F);
            }
            idleTicks = 0;
            spinTicks++;
            if (spinTicks >= SPIN_UP_TICKS) {
                firing = true;
                if (spinTicks % FIRE_INTERVAL == 0 && useRound()) {
                    shoot(level, target);
                }
            }
        } else if (spinning && ++idleTicks >= SPIN_HOLD) {
            spinning = false;
            play(level, TurretMod.SPIN_DOWN.get(), 1.0F);
        }

        int id = target == null ? -1 : target.getId();
        if (id != targetId || spinning != wasSpinning || firing != wasFiring) {
            targetId = id;
            sync();
        }
    }

    private boolean isValid(Level level, Mob mob) {
        Vec3 start = pivot();
        Vec3 end = mob.getBoundingBox().getCenter();
        TargetMode group = TargetMode.of(mob);
        if (!mob.isAlive() || mob.isInvulnerable() || group == null || (modes & group.bit()) == 0) return false;
        if (start.distanceToSqr(end) > RANGE * RANGE) return false;
        Vec3 from = start.add(end.subtract(start).normalize().scale(0.8));
        return level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private void shoot(ServerLevel level, Mob target) {
        Vec3 start = pivot();
        Vec3 path = target.getBoundingBox().getCenter().subtract(start);
        Vec3 dir = path.normalize();
        Vec3 muzzle = start.add(dir.scale(0.95));

        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0.01);

        // Brass casings thrown out of the side. A count of 0 makes the offsets a velocity.
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 port = start.add(side.scale(-0.25));
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)),
                port.x, port.y, port.z, 0, -side.x, 1.0, -side.z, 0.15);
        if (fireSoundTicks <= 0) {
            play(level, TurretMod.FIRE.get(), 1.0F);
            fireSoundTicks = FIRE_SOUND_TICKS;
        }

        provoked.add(target.getUUID());
        target.invulnerableTime = 0;
        if (target.hurt(level.damageSources().generic(), DAMAGE)) {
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

            double reach = 1.4 + mob.getBbWidth() / 2;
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
    }

    public boolean isFiring() {
        return firing;
    }

    /** The mob currently being aimed at, as seen by the client. */
    public Entity getTargetEntity() {
        return level == null || targetId == -1 ? null : level.getEntity(targetId);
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
        tag.putInt("Health", health);
        tag.putInt("Rounds", rounds);
        tag.put("Ammo", ammo.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Modes")) modes = tag.getInt("Modes");
        if (tag.contains("Health")) health = tag.getInt("Health");
        rounds = tag.getInt("Rounds");
        if (tag.contains("Ammo")) ammo.deserializeNBT(registries, tag.getCompound("Ammo"));
        targetId = tag.contains("Target") ? tag.getInt("Target") : -1;
        spinning = tag.getBoolean("Spinning");
        firing = tag.getBoolean("Firing");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Target", targetId);
        tag.putBoolean("Spinning", spinning);
        tag.putBoolean("Firing", firing);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
