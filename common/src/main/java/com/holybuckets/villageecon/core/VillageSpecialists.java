package com.holybuckets.villageecon.core;

import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.core.model.Mayor;
import com.holybuckets.villageecon.core.model.Specialist;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.Set;

public final class VillageSpecialists {

    public static final String CLASS_ID = "036";

    private VillageSpecialists() { }

    public static void sweep(Mayor mayor)
    {
        if (mayor == null || Mayor.DUMMY_ID.equals(mayor.getVillageChunkId())) return;
        ServerLevel level = mayor.getLevel();
        ChunkPos center = mayor.getChunkPos();
        if (level == null || center == null) return;

        int radius = Math.max(0, ModConfig.getDefaults().specialistScanRadiusChunks);
        if (!entitiesLoaded(level, center, radius)) return;

        mayor.clearSpecialists();
        for (Villager villager : level.getEntitiesOfClass(Villager.class, scanBox(level, center, radius)))
            mayor.addSpecialist(villager);
    }

    public static ResourceStage calculateBonus(EconomyResource resource, Set<Specialist> specialists)
    {
        ResourceStage total = ResourceStage.NONE;
        if (resource == null || specialists == null) return total;
        for (Specialist specialist : specialists)
            total = total.add(specialist.getStage(resource));
        return total;
    }

    private static boolean entitiesLoaded(ServerLevel level, ChunkPos center, int radius)
    {
        for (int x = center.x - radius; x <= center.x + radius; x++) {
            for (int z = center.z - radius; z <= center.z + radius; z++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    private static AABB scanBox(ServerLevel level, ChunkPos center, int radius)
    {
        return new AABB(
            (center.x - radius) << 4, level.getMinBuildHeight(), (center.z - radius) << 4,
            (center.x + radius + 1) << 4, level.getMaxBuildHeight(), (center.z + radius + 1) << 4
        );
    }
}
