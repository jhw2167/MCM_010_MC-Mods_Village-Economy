package com.holybuckets.villageecon.core.model;

import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;

import javax.annotation.Nullable;

public class ActiveSpecialist {

    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 5;

    private final Specialist specialist;
    private int tier;

    public ActiveSpecialist(Specialist specialist, int tier) {
        this.specialist = specialist;
        this.tier = clampTier(tier);
    }

    public Specialist getSpecialist() { return specialist; }

    public ResourceLocation getProfession() { return specialist.getProfession(); }

    public int getTier() { return tier; }

    public void setTier(int tier) { this.tier = clampTier(tier); }

    public boolean isMaxTier() { return tier >= MAX_TIER; }

    public ResourceStage getStage(EconomyResource resource)
    {
        ResourceStage base = specialist.getStage(resource);
        if (base.getStage() <= 0) return base;
        return ResourceStage.of(base.getStage() + tierBonus(tier));
    }

    public static int tierBonus(int tier) {
        return Math.max(0, clampTier(tier) - 1);
    }

    public static int clampTier(int tier) {
        return Math.max(MIN_TIER, Math.min(MAX_TIER, tier));
    }

    @Nullable
    public static ActiveSpecialist of(Entity entity)
    {
        Specialist specialist = Specialist.of(entity);
        if (specialist == null) return null;
        return new ActiveSpecialist(specialist, ((Villager) entity).getVillagerData().getLevel());
    }

    @Override
    public String toString() {
        return specialist + ":" + tier;
    }

    public boolean is(Specialist specialist) {
        return this.specialist.equals(specialist);
    }
}
