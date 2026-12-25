package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BarracksBlockEntity extends BlockEntity implements MenuProvider {
    public static final int MAX_LEVEL = 4, MAX_POINTS = 6, DOOR_TICKS = 30;
    private static final int[] UPGRADE_COST = {0, 24, 40, 64};

    private int rank = 1;
    private Direction front = Direction.SOUTH;
    private final List<UUID> squad = new ArrayList<>();
    private final List<BlockPos> points = new ArrayList<>();
    private int routeVersion; // tells soldiers to start over on a new route
    public int door, oldDoor; // client: ticks left with the door open

    public BarracksBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.BARRACKS_BE.get(), pos, state);
    }

    public static int squadLimit(int rank) {
        return 2 + rank * 2;
    }

    /** Emeralds needed to get from this level to the next. */
    public static int upgradeCost(int rank) {
        return rank >= MAX_LEVEL ? 0 : UPGRADE_COST[rank];
    }

    public int rank() { return rank; }
    public Direction front() { return front; }
    public List<BlockPos> points() { return points; }
    public int routeVersion() { return routeVersion; }

    public void setFront(Direction direction) {
        front = direction;
        sync();
    }

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> rank;
                case 1 -> squad.size();
                case 2 -> points.size();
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

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.turretmod.barracks");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BarracksMenu(id, inventory, worldPosition);
    }

    /** Takes emeralds from the player. Creative players pay nothing. */
    private boolean pay(Player player, int cost) {
        if (player.getAbilities().instabuild) return true;
        Inventory inventory = player.getInventory();
        if (inventory.countItem(Items.EMERALD) < cost) {
            player.displayClientMessage(Component.translatable("message.turretmod.need_emeralds", cost), true);
            return false;
        }
        for (int i = 0; i < inventory.getContainerSize() && cost > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.EMERALD)) {
                int taken = Math.min(cost, stack.getCount());
                stack.shrink(taken);
                cost -= taken;
            }
        }
        return true;
    }

    public void deploy(Player player, UnitType type) {
        if (!(level instanceof ServerLevel server) || rank < type.level) return;
        prune(server);
        if (squad.size() >= squadLimit(rank)) {
            player.displayClientMessage(Component.translatable("message.turretmod.squad_full"), true);
            return;
        }
        BlockPos spot = exit(server);
        if (spot == null) {
            player.displayClientMessage(Component.translatable("message.turretmod.door_blocked"), true);
            return;
        }
        if (!pay(player, type.cost)) return;
        Soldier soldier = TurretMod.SOLDIER.get().spawn(server, spot, MobSpawnType.MOB_SUMMONED);
        if (soldier == null) return;
        soldier.enlist(type, rank, worldPosition);
        soldier.setYRot(front.toYRot());
        soldier.yBodyRot = front.toYRot();
        squad.add(soldier.getUUID());
        server.blockEvent(worldPosition, getBlockState().getBlock(), 1, 0); // swing the door open
        server.playSound(null, spot, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
        setChanged();
    }

    /** A free spot outside, preferably in front of the door. */
    private BlockPos exit(ServerLevel server) {
        Direction[] sides = {front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()};
        for (Direction side : sides) {
            for (int drop = 0; drop >= -2; drop--) {
                BlockPos spot = worldPosition.relative(side, 2).above(drop);
                if (server.getBlockState(spot).getCollisionShape(server, spot).isEmpty()
                        && server.getBlockState(spot.above()).getCollisionShape(server, spot.above()).isEmpty()
                        && !server.getBlockState(spot.below()).getCollisionShape(server, spot.below()).isEmpty()) {
                    return spot;
                }
            }
        }
        return null;
    }

    public void upgrade(Player player) {
        if (!(level instanceof ServerLevel server) || rank >= MAX_LEVEL || !pay(player, upgradeCost(rank))) return;
        rank++;
        for (UUID id : squad) {
            if (server.getEntity(id) instanceof Soldier soldier) {
                soldier.setRank(rank);
                soldier.setHealth(soldier.getMaxHealth());
            }
        }
        server.playSound(null, worldPosition, TurretMod.UI_UPGRADE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        server.sendParticles(ParticleTypes.HAPPY_VILLAGER, worldPosition.getX() + 0.5, worldPosition.getY() + 2.3,
                worldPosition.getZ() + 0.5, 30, 1.2, 0.3, 1.2, 0);
        sync();
    }

    /** Forgets soldiers that no longer exist. Ones in unloaded chunks stay on the list. */
    private void prune(ServerLevel server) {
        squad.removeIf(id -> {
            Entity entity = server.getEntity(id);
            return entity != null && !entity.isAlive();
        });
    }

    public void lose(UUID id) {
        squad.remove(id);
        setChanged();
    }

    /** Sends the whole squad home for good. */
    public void disband() {
        if (!(level instanceof ServerLevel server)) return;
        for (UUID id : squad) {
            if (server.getEntity(id) instanceof Soldier soldier) {
                server.sendParticles(ParticleTypes.POOF, soldier.getX(), soldier.getY() + 1, soldier.getZ(),
                        10, 0.2, 0.5, 0.2, 0.02);
                soldier.discard();
            }
        }
        squad.clear();
        setChanged();
    }

    public void addPoint(Player player, BlockPos point) {
        if (points.size() >= MAX_POINTS) {
            player.displayClientMessage(Component.translatable("message.turretmod.points_full"), true);
            return;
        }
        points.add(point.immutable());
        routeVersion++;
        player.displayClientMessage(Component.translatable("message.turretmod.point_added", points.size(), MAX_POINTS), true);
        sync();
    }

    public void clearPoints() {
        points.clear();
        routeVersion++;
        sync();
    }

    /** Replaces the whole route with columns picked on the rally map. */
    public void setRoute(List<BlockPos> columns) {
        if (level == null || level.isClientSide) return;
        List<BlockPos> route = new ArrayList<>();
        for (BlockPos column : columns) {
            if (route.size() >= MAX_POINTS
                    || !RallyMath.allowed(column.getX() - worldPosition.getX(), column.getZ() - worldPosition.getZ())) continue;
            BlockPos spot = PatrolSpots.find(level, worldPosition, column.getX(), column.getZ());
            if (spot != null) route.add(spot);
        }
        if (route.isEmpty()) return; // keep the old orders
        points.clear();
        points.addAll(route);
        routeVersion++;
        sync();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, BarracksBlockEntity barracks) {
        if (level.isClientSide) {
            barracks.oldDoor = barracks.door;
            if (barracks.door > 0) barracks.door--;
        }
    }

    @Override
    public boolean triggerEvent(int id, int value) {
        if (id == 1) {
            door = oldDoor = DOOR_TICKS;
            return true;
        }
        return super.triggerEvent(id, value);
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
        tag.putInt("Rank", rank);
        tag.putInt("Front", front.get2DDataValue());
        ListTag ids = new ListTag();
        for (UUID id : squad) ids.add(NbtUtils.createUUID(id));
        tag.put("Squad", ids);
        tag.putLongArray("Points", points.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        rank = Math.max(1, tag.getInt("Rank"));
        front = Direction.from2DDataValue(tag.getInt("Front"));
        if (tag.contains("Squad")) {
            squad.clear();
            for (Tag id : tag.getList("Squad", Tag.TAG_INT_ARRAY)) squad.add(NbtUtils.loadUUID(id));
        }
        if (tag.contains("Points")) {
            points.clear();
            for (long point : tag.getLongArray("Points")) points.add(BlockPos.of(point));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Rank", rank);
        tag.putInt("Front", front.get2DDataValue());
        tag.putLongArray("Points", points.stream().mapToLong(BlockPos::asLong).toArray()); // for the rally map
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
