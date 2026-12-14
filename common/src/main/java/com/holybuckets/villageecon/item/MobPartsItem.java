package com.holybuckets.villageecon.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

public class MobPartsItem extends Item {

    private final List<Item> components;

    public MobPartsItem(Properties properties, Item... components) {
        super(properties);
        this.components = List.of(components);
    }

    public List<Item> getComponents() { return components; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand)
    {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            for (Item component : components)
                player.spawnAtLocation(new ItemStack(component));
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
