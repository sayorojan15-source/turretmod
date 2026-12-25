package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** Sent by the Confirm button. Only x and z of each point matter; the server finds the ground itself. */
public record PatrolPayload(BlockPos barracks, List<BlockPos> route) implements CustomPacketPayload {
    public static final Type<PatrolPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "set_patrol"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PatrolPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PatrolPayload::barracks,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(BarracksBlockEntity.MAX_POINTS)), PatrolPayload::route,
            PatrolPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server thread. Only accepted from a player who has that barracks open. */
    public static void handle(PatrolPayload payload, IPayloadContext context) {
        if (context.player().containerMenu instanceof BarracksMenu menu
                && menu.pos().equals(payload.barracks())
                && menu.stillValid(context.player())
                && context.player().level().getBlockEntity(payload.barracks()) instanceof BarracksBlockEntity barracks) {
            barracks.setRoute(payload.route());
        }
    }
}
