package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** The rally map's Confirm button, for the Behemoth Factory. */
public record BehemothRoutePayload(BlockPos factory, List<BlockPos> route) implements CustomPacketPayload {
    public static final Type<BehemothRoutePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "behemoth_route"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BehemothRoutePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BehemothRoutePayload::factory,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(BarracksBlockEntity.MAX_POINTS)), BehemothRoutePayload::route,
            BehemothRoutePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server thread. Only accepted from a player who has that factory open. */
    public static void handle(BehemothRoutePayload payload, IPayloadContext context) {
        if (context.player().containerMenu instanceof BehemothFactoryMenu menu
                && menu.pos().equals(payload.factory())
                && menu.stillValid(context.player())
                && context.player().level().getBlockEntity(payload.factory()) instanceof BehemothFactoryBlockEntity factory) {
            factory.setRoute(payload.route());
        }
    }
}
