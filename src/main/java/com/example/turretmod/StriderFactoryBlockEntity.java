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
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Builds, upgrades and keeps track of one War Strider. */
public class StriderFactoryBlockEntity extends BlockEntity implements MenuProvider {
    private int rank = 1;
    private Direction front = Direction.SOUTH;
    private UUID strider;
    private int rebuild; // ticks until a lost strider can be replaced
    private boolean out; // client: the bay is empty

    public StriderFactoryBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.WAR_FACTORY_BE.get(), pos, state);
    }

    public int rank() { return rank; }
    public Direction front() { return front; }
    public boolean out() { return out; }
    public boolean owns(UUID id) { return id.equals(strider); }

    public void setFront(Direction direction) {
        front = direction;
        sync();
    }

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> rank;
                case 1 -> strider != null ? 1 : 0;
                case 2 -> health();
                case 3 -> (rebuild + 19) / 20;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    /** Percent, or -1 if the strider is somewhere unloaded. */
    private int health() {
        if (level instanceof ServerLevel server && strider != null
                && server.getEntity(strider) instanceof WarStrider walker) {
            return Math.round(100 * walker.getHealth() / walker.getMaxHealth());
        }
        return -1;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.turretmod.war_factory");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new StriderFactoryMenu(id, inventory, worldPosition);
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

    public void deploy(Player player) {
        if (!(level instanceof ServerLevel server) || strider != null || rebuild > 0) return;
        Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(0, 0.15, 0);
        Vec3 exit = start.add(front.getStepX() * 7, 0, front.getStepZ() * 7);
        WarStrider walker = TurretMod.WAR_STRIDER.get().create(server);
        if (walker == null || !pay(player, StriderSpec.DEPLOY_COST)) return;
        walker.moveTo(start.x, start.y, start.z, front.toYRot(), 0F);
        walker.yBodyRot = walker.yHeadRot = front.toYRot();
        walker.deploy(worldPosition, rank, exit);
        strider = walker.getUUID();
        server.addFreshEntity(walker);
        server.playSound(null, worldPosition, TurretMod.STRIDER_DEPLOY.get(), SoundSource.BLOCKS, 2F, 0.6F);
        server.sendParticles(ParticleTypes.CLOUD, start.x, start.y + 0.3, start.z, 40, 1.2, 0.2, 1.2, 0.05);
        sync();
    }

    public void upgrade(Player player) {
        if (!(level instanceof ServerLevel server) || rank >= StriderSpec.MAX_LEVEL
                || !pay(player, StriderSpec.upgradeCost(rank))) return;
        rank++;
        if (strider != null && server.getEntity(strider) instanceof WarStrider walker) {
            walker.setRank(rank);
            server.sendParticles(ParticleTypes.HAPPY_VILLAGER, walker.getX(), walker.getY() + 3, walker.getZ(),
                    40, 1.2, 1.2, 1.2, 0);
        }
        server.playSound(null, worldPosition, TurretMod.UI_UPGRADE.get(), SoundSource.BLOCKS, 1F, 0.8F);
        sync();
    }

    /** Takes the strider out of service. One in an unloaded chunk removes itself when it next loads. */
    public void recall() {
        if (!(level instanceof ServerLevel server) || strider == null) return;
        if (server.getEntity(strider) instanceof WarStrider walker) {
            server.sendParticles(ParticleTypes.POOF, walker.getX(), walker.getY() + 2, walker.getZ(), 60, 1, 1.8, 1, 0.05);
            walker.discard();
        }
        strider = null;
        sync();
    }

    public void lost(UUID id) {
        if (!owns(id)) return;
        strider = null;
        rebuild = StriderSpec.REBUILD_TICKS;
        sync();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, StriderFactoryBlockEntity factory) {
        if (!level.isClientSide && factory.rebuild > 0 && --factory.rebuild == 0) factory.sync();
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
        tag.putInt("Rebuild", rebuild);
        if (strider != null) tag.putUUID("Strider", strider);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        rank = Math.max(1, tag.getInt("Rank"));
        front = Direction.from2DDataValue(tag.getInt("Front"));
        rebuild = tag.getInt("Rebuild");
        strider = tag.hasUUID("Strider") ? tag.getUUID("Strider") : null;
        out = tag.getBoolean("Out") || strider != null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Rank", rank);
        tag.putInt("Front", front.get2DDataValue());
        tag.putBoolean("Out", strider != null || rebuild > 0);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
