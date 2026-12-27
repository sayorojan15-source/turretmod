package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class ArtilleryBlockEntity extends BlockEntity implements MenuProvider, Armoured {
    public static final float MAX_HEALTH = 300F;
    private float health = MAX_HEALTH;
    private TurretHull hull;

    public static final int SHELLS = 0, OPTICS = 1, ROUNDS = 2, SLOTS = 3;

    public final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return fits(slot, stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot == SHELLS ? 16 : 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private int modes = TargetMode.HOSTILE.bit();
    private boolean armed = true;

    // Shared with the client for the animation
    private float aimYaw, aimPitch = Ballistics.REST_PITCH;
    private boolean tracking, loaded;
    private int reload; // ticks left, 0 when not reloading

    // Server aiming
    private float yaw, pitch = Ballistics.REST_PITCH;
    private UUID target;
    private Vec3 targetSeenAt;
    private long targetSeenTime;
    private Vec3 targetVelocity = Vec3.ZERO;
    private float sentYaw, sentPitch;

    // Client animation
    public float viewYaw, oldViewYaw, viewPitch = Ballistics.REST_PITCH, oldViewPitch = Ballistics.REST_PITCH;
    public int fireAge = 1000;
    private boolean posed;

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<ArtilleryBlockEntity> clientEffects = artillery -> {};

    public ArtilleryBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.ARTILLERY_BE.get(), pos, state);
    }

    public static boolean fits(int slot, ItemStack stack) {
        return switch (slot) {
            case SHELLS -> stack.is(TurretMod.ARTILLERY_SHELL.get());
            case OPTICS -> stack.is(TurretMod.RANGE_UPGRADE.get());
            case ROUNDS -> stack.is(TurretMod.DAMAGE_UPGRADE.get());
            default -> false;
        };
    }

    public int range() {
        return items.getStackInSlot(OPTICS).isEmpty() ? Ballistics.RANGE : Ballistics.RANGE_UPGRADED;
    }

    private float damage() {
        return items.getStackInSlot(ROUNDS).isEmpty() ? Ballistics.DAMAGE : Ballistics.DAMAGE_UPGRADED;
    }

    public int reload() { return reload; }
    public boolean loaded() { return loaded; }
    public boolean tracking() { return tracking; }

    public void face(float degrees) {
        // Block heading (0 = south, clockwise) to model heading (atan2 of x over z).
        yaw = aimYaw = sentYaw = Ballistics.wrap(-degrees);
        sync();
    }

    /** Everything that drops when the gun is broken, including a shell already on its way into the breech. */
    public List<ItemStack> contents() {
        List<ItemStack> out = new ArrayList<>();
        for (int slot = 0; slot < SLOTS; slot++) out.add(items.getStackInSlot(slot).copy());
        if (loaded || reload > 0) out.add(new ItemStack(TurretMod.ARTILLERY_SHELL.get()));
        return out;
    }

    // ---------------- menu ----------------

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> modes;
                case 1 -> armed ? 1 : 0;
                case 2 -> reload;
                case 3 -> loaded ? 1 : 0;
                case 4 -> range();
                case 5 -> (int) Math.ceil(health);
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

    public void toggleMode(TargetMode mode) {
        modes ^= mode.bit();
        target = null;
        setChanged();
    }

    public void toggleArmed() {
        armed = !armed;
        target = null;
        setChanged();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.turretmod.artillery");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ArtilleryMenu(id, inventory, worldPosition);
    }

    // ---------------- ticking ----------------

    public static void tick(Level level, BlockPos pos, BlockState state, ArtilleryBlockEntity artillery) {
        if (level instanceof ServerLevel server) artillery.serverTick(server);
        else artillery.clientTick();
    }

    /** Only mobs of a chosen group. Players, soldiers, villagers, golems, pets and mounts are always safe. */
    public static boolean canHarm(Mob mob, int modes) {
        if (!mob.isAlive() || mob.isInvulnerable() || mob.isLeashed()) return false;
        if (mob instanceof Soldier || mob instanceof DropTrooper || mob instanceof WarStrider || mob instanceof BehemothTank || mob instanceof WarMachine || mob instanceof AbstractVillager || mob instanceof IronGolem
                || mob instanceof SnowGolem || mob instanceof Allay) return false;
        if (mob.getPassengers().stream().anyMatch(rider -> rider instanceof Player)) return false;
        TargetMode group = TargetMode.of(mob);
        return group != null && (modes & group.bit()) != 0;
    }

    private record Solution(float yaw, float pitch, Vec3 from, Vec3 to, double apex, int flight) {}

    @Override
    public float health() { return health; }

    @Override
    public float maxHealth() { return MAX_HEALTH; }

    @Override
    public void setHealth(float value) {
        health = Math.min(MAX_HEALTH, value);
        setChanged();
    }

    private void serverTick(ServerLevel level) {
        hull = TurretHull.keep(level, hull, TurretMod.ARTILLERY_HULL.get(), this, Vec3.atBottomCenterOf(worldPosition));
        boolean changed = false;
        if (!loaded && reload == 0 && !items.getStackInSlot(SHELLS).isEmpty()) {
            items.extractItem(SHELLS, 1, false);
            reload = Ballistics.RELOAD_TICKS;
            changed = true;
        }
        if (reload > 0) {
            int age = Ballistics.RELOAD_TICKS - reload;
            if (age == Ballistics.BREECH_OPEN) play(level, TurretMod.ARTILLERY_BREECH.get(), 0.85F);
            if (age == Ballistics.RAM) play(level, TurretMod.ARTILLERY_RAM.get(), 1F);
            if (age == Ballistics.BREECH_CLOSE) play(level, TurretMod.ARTILLERY_BREECH.get(), 1.15F);
            if (--reload == 0) {
                loaded = true;
                changed = true;
            }
            setChanged();
        }

        Solution solution = null;
        if (armed && loaded) {
            if (level.getGameTime() % 5 == 0) {
                Mob mob = currentTarget(level);
                if (mob == null && level.getGameTime() % 20 == 0) mob = findTarget(level);
                if (mob == null) target = null;
                else track(mob, level.getGameTime());
            }
            Mob mob = currentTarget(level);
            if (mob != null) {
                solution = solve(level, mob);
                if (solution == null) target = null; // gone behind cover: look for another
            }
        } else {
            target = null;
        }

        boolean wasTracking = tracking;
        tracking = solution != null;
        if (solution != null) {
            aimYaw = solution.yaw;
            aimPitch = solution.pitch;
        } else {
            aimPitch = Ballistics.REST_PITCH;
        }
        yaw = Ballistics.approach(yaw, aimYaw, Ballistics.YAW_SPEED);
        pitch = Ballistics.approach(pitch, aimPitch, Ballistics.PITCH_SPEED);

        if (solution != null && Math.abs(Ballistics.wrap(yaw - aimYaw)) < 1F && Math.abs(pitch - aimPitch) < 1F) {
            fire(level, solution);
            changed = true;
        }

        boolean aimMoved = Math.abs(Ballistics.wrap(aimYaw - sentYaw)) > 2F || Math.abs(aimPitch - sentPitch) > 2F;
        if (changed || wasTracking != tracking || (aimMoved && level.getGameTime() % 5 == 0)) {
            sentYaw = aimYaw;
            sentPitch = aimPitch;
            sync();
        }
    }

    private void play(ServerLevel level, SoundEvent sound, float pitch) {
        level.playSound(null, worldPosition.getX() + 0.5, worldPosition.getY() + 2, worldPosition.getZ() + 0.5,
                sound, SoundSource.BLOCKS, 1.2F, pitch);
    }

    private double flatDistance(Vec3 to) {
        double dx = to.x - worldPosition.getX() - 0.5, dz = to.z - worldPosition.getZ() - 0.5;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private boolean inReach(Mob mob) {
        double distance = flatDistance(mob.position());
        return distance >= Ballistics.MIN_RANGE && distance <= range() && canHarm(mob, modes);
    }

    private Mob currentTarget(ServerLevel level) {
        return target != null && level.getEntity(target) instanceof Mob mob && inReach(mob) ? mob : null;
    }

    /** Prefers the thickest knot of enemies, and only one the shell can actually reach. */
    private Mob findTarget(ServerLevel level) {
        List<Mob> found = level.getEntitiesOfClass(Mob.class,
                new AABB(worldPosition).inflate(range(), 48, range()), this::inReach);
        found.sort(Comparator.comparingDouble((Mob mob) -> flatDistance(mob.position())));
        List<Mob> near = new ArrayList<>(found.subList(0, Math.min(32, found.size())));
        near.sort(Comparator.comparingLong((Mob mob) ->
                -found.stream().filter(other -> other.distanceToSqr(mob) < 25).count()));
        for (int i = 0; i < Math.min(8, near.size()); i++) {
            if (solve(level, near.get(i)) != null) return near.get(i);
        }
        return null;
    }

    /** Remembers how fast the target walks, so the shell can lead it. */
    private void track(Mob mob, long now) {
        if (mob.getUUID().equals(target) && targetSeenAt != null && now > targetSeenTime) {
            targetVelocity = mob.position().subtract(targetSeenAt).scale(1.0 / (now - targetSeenTime)).multiply(1, 0, 1);
            if (targetVelocity.length() > 0.3) targetVelocity = targetVelocity.normalize().scale(0.3);
        } else {
            targetVelocity = Vec3.ZERO;
        }
        target = mob.getUUID();
        targetSeenAt = mob.position();
        targetSeenTime = now;
    }

    private Vec3 muzzle(float heading, float elevation) {
        float[] at = ArtilleryMesh.onBarrel(elevation, ArtilleryMesh.MUZZLE, 0F); // height, forward
        double a = Math.toRadians(heading);
        return new Vec3(worldPosition.getX() + 0.5 + Math.sin(a) * at[1] / 16, worldPosition.getY() + at[0] / 16,
                worldPosition.getZ() + 0.5 + Math.cos(a) * at[1] / 16);
    }

    /** Aim for the mob, trying a higher or flatter arc if the usual one hits something. Null if none is clear. */
    private Solution solve(ServerLevel level, Mob mob) {
        double rough = flatDistance(mob.position());
        int flight = Ballistics.flightTicks(rough);
        Vec3 lead = mob.getUUID().equals(target) ? targetVelocity.scale(flight * 0.85) : Vec3.ZERO;
        Vec3 to = mob.position().add(lead).add(0, 0.3, 0);
        double distance = flatDistance(to);
        float heading = (float) Math.toDegrees(Math.atan2(to.x - worldPosition.getX() - 0.5, to.z - worldPosition.getZ() - 0.5));
        double rise = to.y - worldPosition.getY() - 5.5; // the muzzle stands this high
        for (double arc : Ballistics.ARCS) {
            double apex = Ballistics.apex(distance, arc);
            float elevation = Ballistics.elevation(distance, rise, apex);
            Vec3 from = muzzle(heading, elevation);
            if (clear(level, from, to, apex, 2.5)) return new Solution(heading, elevation, from, to, apex, flight);
        }
        return null;
    }

    /** Whether the arc is free until within {@code slack} blocks of its end. */
    static boolean clear(ServerLevel level, Vec3 from, Vec3 to, double apex, double slack) {
        double[] a = {from.x, from.y, from.z}, b = {to.x, to.y, to.z}, p = new double[3];
        Vec3 last = from;
        for (int i = 1; i <= 24; i++) {
            Ballistics.point(a, b, apex, i / 24.0, p);
            Vec3 next = new Vec3(p[0], p[1], p[2]);
            if (!level.isLoaded(BlockPos.containing(next))) return false;
            HitResult hit = level.clip(new ClipContext(last, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(to) > slack) return false;
            last = next;
        }
        return true;
    }

    private void fire(ServerLevel level, Solution s) {
        loaded = false;
        target = null;
        tracking = false;
        ArtilleryShell shell = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        shell.launch(s.from, s.to, s.apex, s.flight, damage(), modes);
        level.addFreshEntity(shell);
        PacketDistributor.sendToPlayersNear(level, null, s.from.x, s.from.y, s.from.z, 192,
                new ArtilleryFxPayload(ArtilleryFxPayload.FIRE, worldPosition, s.from, s.yaw, s.pitch));
        setChanged();
    }

    // ---------------- client ----------------

    private void clientTick() {
        oldViewYaw = viewYaw;
        oldViewPitch = viewPitch;
        if (fireAge < 1000) fireAge++;
        if (reload > 0) reload--;
        float wantedYaw = aimYaw, wantedPitch = aimPitch;
        if (!tracking && reload == 0) { // idle: a slow watchful sweep
            float time = level.getGameTime() % 24000;
            wantedYaw += (float) Math.sin(time * 0.015) * 14F;
            wantedPitch += (float) Math.sin(time * 0.045) * 1.2F;
        }
        // Hold still for a moment after firing.
        if (fireAge > 20) {
            viewYaw = Ballistics.approach(viewYaw, wantedYaw, Ballistics.YAW_SPEED);
            viewPitch = Ballistics.approach(viewPitch, wantedPitch, Ballistics.PITCH_SPEED);
        }
        clientEffects.accept(this);
    }

    /** The server says the gun has just fired at these angles. */
    public void fired(float heading, float elevation) {
        viewYaw = oldViewYaw = heading;
        viewPitch = oldViewPitch = elevation;
        aimYaw = heading;
        fireAge = 0;
    }

    // ---------------- saving and syncing ----------------

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void writeAim(CompoundTag tag) {
        tag.putFloat("Yaw", aimYaw);
        tag.putFloat("Pitch", aimPitch);
        tag.putBoolean("Tracking", tracking);
        tag.putBoolean("Loaded", loaded);
        tag.putInt("Reload", reload);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("Health", health);
        writeAim(tag);
        tag.put("Items", items.serializeNBT(registries));
        tag.putInt("Modes", modes);
        tag.putBoolean("Armed", armed);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Health")) health = tag.getFloat("Health");
        aimYaw = tag.getFloat("Yaw");
        aimPitch = tag.contains("Pitch") ? tag.getFloat("Pitch") : Ballistics.REST_PITCH;
        tracking = tag.getBoolean("Tracking");
        loaded = tag.getBoolean("Loaded");
        reload = tag.getInt("Reload");
        if (tag.contains("Items")) items.deserializeNBT(registries, tag.getCompound("Items"));
        if (tag.contains("Modes")) modes = tag.getInt("Modes");
        if (tag.contains("Armed")) armed = tag.getBoolean("Armed");
        yaw = aimYaw;
        if (!posed) { // first sight of this gun: no swinging round from zero
            posed = true;
            viewYaw = oldViewYaw = aimYaw;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeAim(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
