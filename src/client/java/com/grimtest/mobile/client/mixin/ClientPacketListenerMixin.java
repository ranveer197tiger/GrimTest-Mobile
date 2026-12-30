package com.grimtest.mobile.client.mixin;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.modules.Listeners;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Read only: observes packets after vanilla has applied them. */
@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "handleSetEntityMotion", at = @At("TAIL"))
    private void grimtest$velocity(ClientboundSetEntityMotionPacket packet, CallbackInfo info) {
        if (Minecraft.getInstance().player != null && packet.getId() == Minecraft.getInstance().player.getId()) {
            GrimTestClient.registry().dispatch(Listeners.Velocity.class, Listeners.Velocity::onVelocity);
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void grimtest$correction(ClientboundPlayerPositionPacket packet, CallbackInfo info) {
        GrimTestClient.registry().dispatch(Listeners.Correction.class, Listeners.Correction::onCorrection);
    }
}
