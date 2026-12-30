package com.grimtest.mobile.client.mixin;

import com.grimtest.mobile.client.GrimTestClient;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts packets for the stability monitor. Nothing is delayed, dropped or altered. */
@Mixin(Connection.class)
public class ConnectionMixin {
    @Shadow
    @Final
    private PacketFlow receiving;

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void grimtest$in(ChannelHandlerContext context, Packet<?> packet, CallbackInfo info) {
        if (receiving == PacketFlow.CLIENTBOUND) GrimTestClient.packets().inbound(System.currentTimeMillis());
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void grimtest$out(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo info) {
        if (receiving == PacketFlow.CLIENTBOUND) GrimTestClient.packets().outbound();
    }
}
