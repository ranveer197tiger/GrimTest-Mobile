package com.grimtest.mobile.client.mixin;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.modules.Listeners;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Shadow
    public HitResult hitResult;

    /** Before a manual attack, so weapon swaps reach the server ahead of the attack packet. */
    @Inject(method = "startAttack", at = @At("HEAD"))
    private void grimtest$beforeAttack(CallbackInfoReturnable<Boolean> info) {
        if (hitResult instanceof EntityHitResult hit) {
            GrimTestClient.registry().dispatch(Listeners.Attack.class, l -> l.onAttack(hit.getEntity()));
        }
    }
}
