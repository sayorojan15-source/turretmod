package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builds and upgrades Behemoths on two separate paths, keeps at most two in service, and holds their route. */
public class BehemothFactoryBlockEntity extends BlockEntity implements MenuProvider {
    private int standard = 1, laser = 0; // laser 0: not unlocked
    private boolean laserSelected;
    private Direction front = Direction.SOUTH;
    private final UUID[] tanks = new UUID[BehemothSpec.LIMIT];
    private final boolean[] tankLaser = new boolean[BehemothSpec.LIMIT];
    private int rebuild;
    private final List<BlockPos> points = new ArrayList<>();
    private int routeVersion;

    public BehemothFactoryBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.BEHEMOTH_BE.get(), pos, state);
    }

    public Direction front() { return front; }
    public boolean laserSelected() { return laserSelected; }
    public int rank(boolean laserPath) { return laserPath ? laser : standard; }
    public List<BlockPos> points() { return points; }
    public int routeVersion() { return routeVersion; }

    public boolean owns(UUID id) {
        return id.equals(tanks[0]) || id.equals(tanks[1]);
    }

    public int deployed() {
        return (tanks[0] != null ? 1 : 0) + (tanks[1] != null ? 1 : 0);
    }

    public void setFront(Direction direction) {
        front = direction;
        sync();
    }

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> laserSelected ? 1 : 0;
                case 1 -> standard;
                case 2 -> laser;
                case 3 -> state(0);
                case 4 -> state(1);
                case 5 -> (rebuild + 19) / 20;
                case 6 -> points.size();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 7;
        }
    };

    /** For the screen: 0 empty bay, 1 away (unloaded), else 2 + hull percent; plus 1000 for a laser tank. */
    private int state(int slot) {
        if (tanks[slot] == null) return 0;
        int value = 1;
        if (level instanceof ServerLevel server && server.getEntity(tanks[slot]) instanceof BehemothTank tank) {
            value = 2 + Math.round(100 * tank.getHealth() / tank.getMaxHealth());
        }
        return value + (tankLaser[slot] ? 1000 : 0);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.turretmod.behemoth_factory");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BehemothFactoryMenu(id, inventory, worldPosition);
    }

    /** Takes emeralds from the player. Creative players pay nothing. */
    private static boolean pay(Player player, int cost) {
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

    public void selectPath(boolean laserPath) {
        laserSelected = laserPath;
        sync();
    }

    public void deploy(Player player) {
        if (!(level instanceof ServerLevel server) || rebuild > 0 || rank(laserSelected) < 1) return;
        int slot = tanks[0] == null ? 0 : tanks[1] == null ? 1 : -1;
        if (slot < 0) {
            player.displayClientMessage(Component.translatable("message.turretmod.behemoth_limit", BehemothSpec.LIMIT), true);
            return;
        }
        Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(0, 0.15, 0);
        if (!server.getEntitiesOfClass(BehemothTank.class, new AABB(worldPosition).inflate(1.5, 1, 1.5)).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.turretmod.behemoth_bay_busy"), true);
            return;
        }
        BehemothTank tank = TurretMod.BEHEMOTH.get().create(server);
        if (tank == null || !pay(player, BehemothSpec.deployCost(laserSelected))) return;
        tank.moveTo(start.x, start.y, start.z, front.toYRot(), 0F);
        tank.yBodyRot = tank.yHeadRot = front.toYRot();
        tank.deploy(worldPosition, laserSelected, rank(laserSelected), slot, front);
        tanks[slot] = tank.getUUID();
        tankLaser[slot] = laserSelected;
        server.addFreshEntity(tank);
        server.playSound(null, worldPosition, TurretMod.STRIDER_DEPLOY.get(), SoundSource.BLOCKS, 2F, 0.5F);
        server.sendParticles(ParticleTypes.CLOUD, start.x, start.y + 0.3, start.z, 50, 1.6, 0.2, 1.6, 0.05);
        sync();
    }

    /** Raises the selected path one step. The other path is untouched. */
    public void upgrade(Player player) {
        if (!(level instanceof ServerLevel server)) return;
        int rank = rank(laserSelected), cost = BehemothSpec.upgradeCost(laserSelected, rank);
        if (cost == 0 || !pay(player, cost)) return;
        if (laserSelected) laser = rank + 1;
        else standard = rank + 1;
        for (int i = 0; i < tanks.length; i++) {
            if (tanks[i] != null && tankLaser[i] == laserSelected && server.getEntity(tanks[i]) instanceof BehemothTank tank) {
                tank.setRank(rank(laserSelected));
                server.sendParticles(ParticleTypes.HAPPY_VILLAGER, tank.getX(), tank.getY() + 2, tank.getZ(),
                        50, 1.6, 1, 1.6, 0);
            }
        }
        server.playSound(null, worldPosition, TurretMod.UI_UPGRADE.get(), SoundSource.BLOCKS, 1F, 0.7F);
        sync();
    }

    /** Takes every tank out of service. One in an unloaded chunk removes itself when it next loads. */
    public void recall() {
        if (!(level instanceof ServerLevel server)) return;
        for (int i = 0; i < tanks.length; i++) {
            if (tanks[i] == null) continue;
            if (server.getEntity(tanks[i]) instanceof BehemothTank tank) {
                server.sendParticles(ParticleTypes.POOF, tank.getX(), tank.getY() + 1.5, tank.getZ(), 80, 1.6, 1, 1.6, 0.05);
                tank.discard();
            }
            tanks[i] = null;
        }
        sync();
    }

    public void lost(UUID id) {
        for (int i = 0; i < tanks.length; i++) {
            if (id.equals(tanks[i])) {
                tanks[i] = null;
                rebuild = BehemothSpec.REBUILD_TICKS;
                sync();
            }
        }
    }

    /** Replaces the whole route with columns picked on the rally map. */
    public void setRoute(List<BlockPos> columns) {
        if (level == null || level.isClientSide) return;
        List<BlockPos> route = new ArrayList<>();
        for (BlockPos column : columns) {
            int dx = column.getX() - worldPosition.getX(), dz = column.getZ() - worldPosition.getZ();
            if (route.size() >= BarracksBlockEntity.MAX_POINTS || !allowed(dx, dz)) continue;
            BlockPos spot = PatrolSpots.find(level, worldPosition, column.getX(), column.getZ());
            if (spot != null) route.add(spot);
        }
        if (route.isEmpty()) return; // keep the old orders
        points.clear();
        points.addAll(route);
        routeVersion++;
        sync();
    }

    /** On the map and clear of the 7 by 7 shed. */
    public static boolean allowed(int dx, int dz) {
        return RallyMath.allowed(dx, dz) && (Math.abs(dx) > 4 || Math.abs(dz) > 4);
    }

    public void clearPoints() {
        points.clear();
        routeVersion++;
        sync();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, BehemothFactoryBlockEntity factory) {
        if (!level.isClientSide && factory.rebuild > 0 && --factory.rebuild == 0) factory.sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void common(CompoundTag tag) {
        tag.putInt("Standard", standard);
        tag.putInt("Laser", laser);
        tag.putBoolean("Selected", laserSelected);
        tag.putInt("Front", front.get2DDataValue());
        tag.putLongArray("Points", points.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        common(tag);
        tag.putInt("Rebuild", rebuild);
        for (int i = 0; i < tanks.length; i++) {
            if (tanks[i] != null) {
                tag.putUUID("Tank" + i, tanks[i]);
                tag.putBoolean("TankLaser" + i, tankLaser[i]);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        standard = Math.max(1, tag.getInt("Standard"));
        laser = tag.getInt("Laser");
        laserSelected = tag.getBoolean("Selected");
        front = Direction.from2DDataValue(tag.getInt("Front"));
        points.clear();
        for (long point : tag.getLongArray("Points")) points.add(BlockPos.of(point));
        rebuild = tag.getInt("Rebuild");
        for (int i = 0; i < tanks.length; i++) {
            tanks[i] = tag.hasUUID("Tank" + i) ? tag.getUUID("Tank" + i) : null;
            tankLaser[i] = tag.getBoolean("TankLaser" + i);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        common(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
