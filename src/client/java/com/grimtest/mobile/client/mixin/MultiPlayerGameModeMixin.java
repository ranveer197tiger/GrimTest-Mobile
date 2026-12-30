package com.grimtest.mobile.client.mixin;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.modules.Listeners;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
    @Inject(method = "handleInventoryMouseClick", at = @At("HEAD"))
    private void grimtest$click(int containerId, int slot, int button, ClickType type, Player player, CallbackInfo info) {
        GrimTestClient.registry().dispatch(Listeners.InventoryClick.class, l -> l.onInventoryClick(slot, type.name()));
    }
}
