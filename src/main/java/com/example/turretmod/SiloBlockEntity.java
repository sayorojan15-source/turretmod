package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Picks a target within range (walls or not), opens its hatch and lobs a boulder over whatever is in the way.
 * It throws cobblestone from its magazine.
 */
public class SiloBlockEntity extends BlockEntity implements MenuProvider, Armoured {
    public static final int AMMO = 0, OPTICS = 1, ROUNDS = 2, PLATING = 3, SLOTS = 4, MAX_LEVEL = 3;
    public static final float BASE_HEALTH = 200F;

    public final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return fits(slot, stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot == AMMO ? 64 : MAX_LEVEL;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private float health = BASE_HEALTH;
    private TurretHull hull;

    private static final int LAUNCH_EVENT = 1;
    private static final String[] MODE_KEYS = {"hostile", "both", "hold"};

    private int mode; // 0 hostiles, 1 hostiles and neutrals, 2 hold fire
    private int reload, windup;
    private UUID target;
    private Vec3 targetWas;

    /** Client: ticks since the hatch began to open. */
    public int fireAge = 1000;
    public static Consumer<SiloBlockEntity> clientEffects = silo -> {};

    public SiloBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.SILO_BE.get(), pos, state);
    }

    /** The middle of the two by two footprint, at ground level. */
    public Vec3 centre() {
        return new Vec3(worldPosition.getX() + 1, worldPosition.getY(), worldPosition.getZ() + 1);
    }

    public void setMode(int value) {
        mode = Math.floorMod(value, MODE_KEYS.length);
        target = null;
        setChanged();
    }

    public static boolean fits(int slot, ItemStack stack) {
        return switch (slot) {
            case AMMO -> stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE);
            case OPTICS -> stack.is(TurretMod.RANGE_UPGRADE.get());
            case ROUNDS -> stack.is(TurretMod.DAMAGE_UPGRADE.get());
            case PLATING -> stack.is(TurretMod.ARMOR_UPGRADE.get());
            default -> false;
        };
    }

    /** Upgrade level 0 to 3: the number of that upgrade fitted. */
    public int level(int slot) {
        return Math.min(MAX_LEVEL, items.getStackInSlot(slot).getCount());
    }

    public int range() { return (int) Ballistics.SILO_RANGE + 4 * level(OPTICS); }
    public float damage() { return Ballistics.BOULDER_DAMAGE * (1F + 0.2F * level(ROUNDS)); }

    @Override
    public float health() { return health; }

    @Override
    public float maxHealth() { return BASE_HEALTH + 60F * level(PLATING); }

    @Override
    public void setHealth(float value) {
        health = Math.min(maxHealth(), value);
        setChanged();
    }

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> mode;
                case 1 -> (int) Math.ceil(Math.min(health, maxHealth()));
                case 2 -> (int) maxHealth();
                case 3 -> range();
                case 4 -> Math.round(damage() * 10F);
                case 5 -> reload;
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

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.turretmod.boulder_silo");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new SiloMenu(id, inventory, worldPosition);
    }

    private int modes() {
        return switch (mode) {
            case 0 -> TargetMode.HOSTILE.bit();
            case 1 -> TargetMode.HOSTILE.bit() | TargetMode.NEUTRAL.bit();
            default -> 0;
        };
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SiloBlockEntity silo) {
        if (level instanceof ServerLevel server) silo.serverTick(server);
        else {
            if (silo.fireAge < 1000) silo.fireAge++;
            clientEffects.accept(silo);
        }
    }

    @Override
    public boolean triggerEvent(int id, int value) {
        if (id != LAUNCH_EVENT) return super.triggerEvent(id, value);
        if (level != null && level.isClientSide) fireAge = 0;
        return true;
    }

    private record Solution(Vec3 from, Vec3 to, double apex, int flight) {}

    private void serverTick(ServerLevel level) {
        hull = TurretHull.keep(level, hull, TurretMod.SILO_HULL.get(), this, centre());
        if (health > maxHealth()) health = maxHealth(); // plating taken out
        if (reload > 0) reload--;
        if (windup > 0) {
            if (--windup == 0) launch(level);
            return;
        }
        if (reload > 0 || modes() == 0 || items.getStackInSlot(AMMO).isEmpty() || (level.getGameTime() + worldPosition.hashCode()) % 10 != 0) return;
        Mob mob = findTarget(level);
        if (mob == null) return;
        target = mob.getUUID();
        targetWas = mob.position();
        windup = Ballistics.SILO_WINDUP;
        level.blockEvent(worldPosition, getBlockState().getBlock(), LAUNCH_EVENT, 0);
    }

    private double flatDistance(Vec3 to) {
        Vec3 c = centre();
        return Math.hypot(to.x - c.x, to.z - c.z);
    }

    private boolean inReach(Mob mob) {
        return flatDistance(mob.position()) <= range() && ArtilleryBlockEntity.canHarm(mob, modes());
    }

    /** The thickest knot of enemies that some arc can reach. Line of sight does not matter. */
    private Mob findTarget(ServerLevel level) {
        List<Mob> found = level.getEntitiesOfClass(Mob.class,
                new AABB(worldPosition).inflate(range() + 1, 24, range() + 1), this::inReach);
        found.sort(Comparator.comparingDouble((Mob mob) -> flatDistance(mob.position())));
        List<Mob> near = new java.util.ArrayList<>(found.subList(0, Math.min(24, found.size())));
        near.sort(Comparator.comparingLong((Mob mob) ->
                -found.stream().filter(other -> other.distanceToSqr(mob) < 9).count()));
        for (int i = 0; i < Math.min(6, near.size()); i++) {
            if (solve(level, near.get(i).position()) != null) return near.get(i);
        }
        return null;
    }

    private Solution solve(ServerLevel level, Vec3 at) {
        Vec3 from = centre().add(0, 1.3, 0);
        Vec3 to = at.add(0, 0.3, 0);
        double distance = flatDistance(to);
        for (int i = 0; i < Ballistics.SILO_ARCS; i++) {
            double apex = Ballistics.siloApex(distance, i);
            if (ArtilleryBlockEntity.clear(level, from, to, apex, 1.5)) {
                return new Solution(from, to, apex, Ballistics.siloFlightTicks(distance, apex));
            }
        }
        return null;
    }

    private void launch(ServerLevel level) {
        if (modes() == 0 || items.getStackInSlot(AMMO).isEmpty() || target == null || !(level.getEntity(target) instanceof Mob mob) || !inReach(mob)) return;
        // Lead the target by how far it walked while the hatch was opening.
        Vec3 velocity = mob.position().subtract(targetWas).scale(1.0 / Ballistics.SILO_WINDUP).multiply(1, 0, 1);
        if (velocity.length() > 0.3) velocity = velocity.normalize().scale(0.3);
        Solution now = solve(level, mob.position());
        if (now == null) return;
        Solution led = solve(level, mob.position().add(velocity.scale(now.flight * 0.85)));
        Solution s = led != null ? led : now;
        ArtilleryShell boulder = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        boulder.setKind(ArtilleryShell.BOULDER);
        boulder.launch(s.from, s.to, s.apex, s.flight, damage(), modes());
        level.addFreshEntity(boulder);
        items.extractItem(AMMO, 1, false);
        reload = Ballistics.SILO_RELOAD;
        target = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Items", items.serializeNBT(registries));
        tag.putFloat("Health", health);
        tag.putInt("Mode", mode);
        tag.putInt("Reload", reload);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Items")) items.deserializeNBT(registries, tag.getCompound("Items"));
        if (tag.contains("Health")) health = tag.getFloat("Health");
        mode = Math.floorMod(tag.getInt("Mode"), MODE_KEYS.length);
        reload = tag.getInt("Reload");
    }
}
