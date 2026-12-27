package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/** Tells nearby clients to stage a shot or an impact. Particles, sound and shake are all made client side. */
public record ArtilleryFxPayload(int kind, BlockPos gun, Vec3 at, float yaw, float pitch) implements CustomPacketPayload {
    public static final int FIRE = 0, IMPACT = 1, BOULDER = 2, GRENADE = 3, CANNON = 4, SLUG = 5;
    public static final Type<ArtilleryFxPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "artillery_fx"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArtilleryFxPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.kind);
                buffer.writeBlockPos(p.gun);
                buffer.writeDouble(p.at.x);
                buffer.writeDouble(p.at.y);
                buffer.writeDouble(p.at.z);
                buffer.writeFloat(p.yaw);
                buffer.writeFloat(p.pitch);
            },
            buffer -> new ArtilleryFxPayload(buffer.readVarInt(), buffer.readBlockPos(),
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                    buffer.readFloat(), buffer.readFloat()));

    public static Consumer<ArtilleryFxPayload> client = payload -> {};

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArtilleryFxPayload payload, IPayloadContext context) {
        client.accept(payload);
    }
}
