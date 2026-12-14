package com.holybuckets.villageecon.core.model;

import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.VillageSpecialistConfig;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.entity.MayorEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class Specialist {

    private final ResourceLocation profession;
    private final Map<EconomyResource, ResourceStage> stages;

    public Specialist(ResourceLocation profession, Map<EconomyResource, ResourceStage> stages) {
        this.profession = profession;
        this.stages = Collections.unmodifiableMap(new LinkedHashMap<>(stages));
    }

    public ResourceLocation getProfession() { return profession; }

    public Map<EconomyResource, ResourceStage> getStages() { return stages; }

    public ResourceStage getStage(EconomyResource resource) {
        return stages.getOrDefault(resource, ResourceStage.NONE);
    }

    @Nullable
    public static Specialist of(Entity entity)
    {
        if (!(entity instanceof Villager villager) || entity instanceof MayorEntity) return null;
        if (!villager.isAlive() || villager.isBaby()) return null;

        VillageSpecialistConfig config = ModConfig.getInstance().getSpecialistConfig();
        if (config == null) return null;
        return config.getSpecialist(BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession()));
    }

    @Override
    public String toString() {
        return profession.toString();
    }
}
