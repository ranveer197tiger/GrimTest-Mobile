package com.grimtest.mobile.client.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.function.Predicate;

/** Item predicates used by the modules. */
public final class Items2 {
    private Items2() {
    }

    public static Predicate<ItemStack> of(Item item) {
        return s -> s.is(item);
    }

    public static boolean sword(ItemStack s) {
        return s.is(ItemTags.SWORDS);
    }

    public static boolean axe(ItemStack s) {
        return s.is(ItemTags.AXES);
    }

    public static boolean spear(ItemStack s) {
        return s.is(ItemTags.SPEARS);
    }

    public static boolean weapon(ItemStack s) {
        return sword(s) || axe(s) || spear(s) || s.is(Items.MACE);
    }

    public static boolean enchanted(ItemStack s, String id) {
        return s.getEnchantments().keySet().stream().anyMatch(h -> h.getRegisteredName().equals(id));
    }

    /** True for a splash potion carrying the effect, e.g. "minecraft:instant_health". */
    public static boolean splash(ItemStack s, String effect) {
        if (!s.is(Items.SPLASH_POTION)) return false;
        PotionContents contents = s.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (MobEffectInstance instance : contents.getAllEffects()) {
            if (effect.isEmpty() || instance.getEffect().getRegisteredName().equals(effect)) return true;
        }
        return false;
    }
}
