package com.grimtest.mobile.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Invoker("startAttack")
    boolean grimtest$startAttack();

    @Accessor("rightClickDelay")
    void grimtest$setRightClickDelay(int ticks);
}
