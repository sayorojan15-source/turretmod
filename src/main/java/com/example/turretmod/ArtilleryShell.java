package com.example.turretmod;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Consumer;

/**
 * A shell on a fixed arc. Both sides work out the same path, so it flies smoothly at any range.
 * It hurts mobs of the chosen groups and nothing else: no blocks, items, players or friends.
 */
public class ArtilleryShell extends Entity implements IEntityWithComplexSpawn {
    private final double[] from = new double[3], to = new double[3];
    private double apex;
    private int flight = 1;
    private float damage;
    private int modes;
    public static final int SHELL = 0, BOULDER = 1, GRENADE = 2, CANNON = 3, ROCKET = 4, SLUG = 5;
    private int kind; // howitzer shell, silo boulder, strider grenade, tank shell or tank rocket

    public static Consumer<ArtilleryShell> clientTick = shell -> {};

    public ArtilleryShell(EntityType<? extends ArtilleryShell> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(Vec3 start, Vec3 end, double height, int ticks, float power, int targetModes) {
        from[0] = start.x; from[1] = start.y; from[2] = start.z;
        to[0] = end.x; to[1] = end.y; to[2] = end.z;
        apex = height;
        flight = ticks;
        damage = power;
        modes = targetModes;
        setPos(start);
    }

    public void setKind(int value) {
        kind = value;
    }

    public int kind() {
        return kind;
    }

    private double blast() {
        return kind == BOULDER ? Ballistics.BOULDER_BLAST : kind == GRENADE ? 3.0
                : kind == CANNON ? 2.6 : kind == SLUG ? 3.0 : kind == ROCKET ? 2.2 : Ballistics.BLAST;
    }

    public int flight() {
        return flight;
    }

    public Vec3 target() {
        return new Vec3(to[0], to[1], to[2]);
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        for (double d : from) buffer.writeDouble(d);
        for (double d : to) buffer.writeDouble(d);
        buffer.writeDouble(apex);
        buffer.writeVarInt(flight);
        buffer.writeVarInt(kind);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        for (int i = 0; i < 3; i++) from[i] = buffer.readDouble();
        for (int i = 0; i < 3; i++) to[i] = buffer.readDouble();
        apex = buffer.readDouble();
        flight = Math.max(1, buffer.readVarInt());
        kind = buffer.readVarInt();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    // The client follows its own copy of the arc, not position packets.
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
    }

    @Override
    public void tick() {
        super.tick();
        double[] p = Ballistics.point(from, to, apex, Math.min(1.0, tickCount / (double) flight), new double[3]);
        Vec3 last = position(), next = new Vec3(p[0], p[1], p[2]);
        setDeltaMovement(next.subtract(last));
        if (level().isClientSide) {
            setPos(next);
            clientTick.accept(this);
            return;
        }
        if (modes == 0) {
            discard();
            return;
        }
        HitResult wall = level().clip(new ClipContext(last, next, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, CollisionContext.empty()));
        if (wall.getType() != HitResult.Type.MISS) {
            detonate(wall.getLocation());
            return;
        }
        for (Mob mob : level().getEntitiesOfClass(Mob.class, new AABB(last, next).inflate(1),
                mob -> ArtilleryBlockEntity.canHarm(mob, modes))) {
            if (mob.getBoundingBox().inflate(0.3).clip(last, next).isPresent()) {
                detonate(mob.getBoundingBox().getCenter());
                return;
            }
        }
        setPos(next);
        if (tickCount >= flight) detonate(next);
    }

    private void detonate(Vec3 at) {
        ServerLevel level = (ServerLevel) level();
        Vec3 eye = at.add(0, 0.6, 0);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(blast()),
                mob -> ArtilleryBlockEntity.canHarm(mob, modes))) {
            Vec3 middle = mob.getBoundingBox().getCenter();
            AABB box = mob.getBoundingBox();
            double distance = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)),
                    Math.max(box.minY, Math.min(at.y, box.maxY)),
                    Math.max(box.minZ, Math.min(at.z, box.maxZ))).distanceTo(at);
            float amount = Ballistics.blastDamage(damage, distance, blast());
            // Solid cover protects.
            if (amount <= 0 || level.clip(new ClipContext(eye, middle, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) continue;
            mob.invulnerableTime = 0;
            // Railgun slugs go straight through armour.
            if (mob.hurt(kind == SLUG ? level.damageSources().magic() : level.damageSources().explosion(null, null), amount)) {
                double force = 1.6 * amount / damage;
                mob.knockback(force, at.x - mob.getX(), at.z - mob.getZ());
                mob.setDeltaMovement(mob.getDeltaMovement().add(0, 0.3 * force, 0));
                mob.hurtMarked = true;
            }
        }
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, 192,
                new ArtilleryFxPayload(kind == BOULDER ? ArtilleryFxPayload.BOULDER
                        : kind == GRENADE || kind == ROCKET ? ArtilleryFxPayload.GRENADE
                        : kind == CANNON ? ArtilleryFxPayload.CANNON : kind == SLUG ? ArtilleryFxPayload.SLUG
                        : ArtilleryFxPayload.IMPACT, blockPosition(), at, 0F, 0F));
        discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192 * 192;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
