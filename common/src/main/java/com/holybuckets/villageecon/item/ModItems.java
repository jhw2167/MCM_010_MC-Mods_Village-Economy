package com.holybuckets.villageecon.item;


import com.holybuckets.villageecon.Constants;
import net.blay09.mods.balm.api.DeferredObject;
import net.blay09.mods.balm.api.item.BalmItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class ModItems {

    /** Marker sprite plotted on the trade screen price graph **/
    public static DeferredObject<Item> dot;
    public static DeferredObject<Item> mobParts;
    public static DeferredObject<Item> rareMobParts;
    public static DeferredObject<CreativeModeTab> creativeModeTab;

    public static void initialize(BalmItems items) {
        dot = items.registerItem(rl -> new Item(new Item.Properties()), id("dot"), null);

        mobParts = items.registerItem(rl -> new MobPartsItem(new Item.Properties(),
            Items.ROTTEN_FLESH, Items.BONE, Items.SPIDER_EYE, Items.SLIME_BALL, Items.GUNPOWDER),
            id("mob_parts"), id(Constants.MOD_ID));

        rareMobParts = items.registerItem(rl -> new MobPartsItem(new Item.Properties(),
            Items.ENDER_PEARL, Items.PRISMARINE_SHARD, Items.BLAZE_ROD, Items.GHAST_TEAR, Items.PHANTOM_MEMBRANE),
            id("rare_mob_parts"), id(Constants.MOD_ID));

        creativeModeTab = items.registerCreativeModeTab(() -> new ItemStack(mobParts.get()), id(Constants.MOD_ID));
    }

    private static ResourceLocation id(String name) {
        return new ResourceLocation(Constants.MOD_ID, name);
    }

}
