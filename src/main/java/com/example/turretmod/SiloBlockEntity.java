package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
 * It needs no ammunition.
 */
public class SiloBlockEntity extends BlockEntity {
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

    public void cycleMode(Player player) {
        mode = (mode + 1) % MODE_KEYS.length;
        setChanged();
        player.displayClientMessage(Component.translatable("message.turretmod.silo_" + MODE_KEYS[mode]), true);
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
        if (reload > 0) reload--;
        if (windup > 0) {
            if (--windup == 0) launch(level);
            return;
        }
        if (reload > 0 || modes() == 0 || (level.getGameTime() + worldPosition.hashCode()) % 10 != 0) return;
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
        return flatDistance(mob.position()) <= Ballistics.SILO_RANGE && ArtilleryBlockEntity.canHarm(mob, modes());
    }

    /** The thickest knot of enemies that some arc can reach. Line of sight does not matter. */
    private Mob findTarget(ServerLevel level) {
        List<Mob> found = level.getEntitiesOfClass(Mob.class,
                new AABB(worldPosition).inflate(Ballistics.SILO_RANGE + 1, 24, Ballistics.SILO_RANGE + 1), this::inReach);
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
        if (modes() == 0 || target == null || !(level.getEntity(target) instanceof Mob mob) || !inReach(mob)) return;
        // Lead the target by how far it walked while the hatch was opening.
        Vec3 velocity = mob.position().subtract(targetWas).scale(1.0 / Ballistics.SILO_WINDUP).multiply(1, 0, 1);
        if (velocity.length() > 0.3) velocity = velocity.normalize().scale(0.3);
        Solution now = solve(level, mob.position());
        if (now == null) return;
        Solution led = solve(level, mob.position().add(velocity.scale(now.flight * 0.85)));
        Solution s = led != null ? led : now;
        ArtilleryShell boulder = new ArtilleryShell(TurretMod.ARTILLERY_SHELL_ENTITY.get(), level);
        boulder.setKind(ArtilleryShell.BOULDER);
        boulder.launch(s.from, s.to, s.apex, s.flight, Ballistics.BOULDER_DAMAGE, modes());
        level.addFreshEntity(boulder);
        reload = Ballistics.SILO_RELOAD;
        target = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Mode", mode);
        tag.putInt("Reload", reload);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mode = Math.floorMod(tag.getInt("Mode"), MODE_KEYS.length);
        reload = tag.getInt("Reload");
    }
}
