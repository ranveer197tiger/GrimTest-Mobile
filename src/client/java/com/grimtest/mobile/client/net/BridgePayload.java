package com.grimtest.mobile.client.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One JSON string each way on grimtest:bridge, shared with the Paper companion plugin. */
public record BridgePayload(String json) implements CustomPacketPayload {
    public static final Type<BridgePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("grimtest", "bridge"));
    public static final StreamCodec<ByteBuf, BridgePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, BridgePayload::json, BridgePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
