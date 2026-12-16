package com.holybuckets.villageecon.core;

import com.holybuckets.villageecon.config.VillageEconConfig;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.core.model.ActiveSpecialist;
import com.holybuckets.villageecon.core.model.Mayor;
import com.holybuckets.villageecon.entity.MayorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

import java.util.*;

public final class VillageSpecialists {

    public static final String CLASS_ID = "036";

    private VillageSpecialists() { }

    public static void sweep(Mayor mayor)
    {
        if (mayor == null || Mayor.DUMMY_ID.equals(mayor.getVillageChunkId())) return;
        ServerLevel level = mayor.getLevel();
        ChunkPos center = mayor.getChunkPos();
        if (level == null || center == null) return;

        int radius = VillageEconConfig.SPECIALIST_SCAN_RADIUS_CHUNKS;
        if (!entitiesLoaded(level, center, radius)) return;

        AABB box = scanBox(level, center, radius);
        placePendingSpecialists(mayor, level, box);

        Map<UUID, ActiveSpecialist> discovered = new HashMap<>();
        for (Villager villager : level.getEntitiesOfClass(Villager.class, box)) {
            ActiveSpecialist active = ActiveSpecialist.of(villager);
            if (active != null) discovered.put(villager.getUUID(), active);
        }
        mayor.syncSpecialists(discovered);
    }

    private static void placePendingSpecialists(Mayor mayor, ServerLevel level, AABB box)
    {
        Queue<ActiveSpecialist> pending = mayor.getPendingSpecialists();
        if (pending.isEmpty()) return;

        Deque<Villager> unemployed = new ArrayDeque<>(level.getEntitiesOfClass(Villager.class, box, VillageSpecialists::isUnemployed));
        while (!pending.isEmpty())
        {
            ActiveSpecialist next = pending.peek();
            Villager villager = unemployed.isEmpty() ? spawnVillager(mayor, level) : unemployed.poll();
            if (villager == null) return;

            assignSpecialist(level, villager, BuiltInRegistries.VILLAGER_PROFESSION.get(next.getProfession()), next.getTier());
            mayor.completePendingSpecialist();
        }
    }

    private static boolean isUnemployed(Villager villager) {
        return villager.isAlive() && !villager.isBaby() && !(villager instanceof MayorEntity)
            && villager.getVillagerData().getProfession() == VillagerProfession.NONE;
    }

    @Nullable
    private static Villager spawnVillager(Mayor mayor, ServerLevel level)
    {
        Vec3 pos;
        if (mayor.getEntity() != null) {
            pos = mayor.getEntity().position();
        } else {
            ChunkPos chunk = mayor.getChunkPos();
            int x = chunk.getMiddleBlockX();
            int z = chunk.getMiddleBlockZ();
            pos = Vec3.atBottomCenterOf(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z));
        }

        Villager villager = EntityType.VILLAGER.create(level);
        if (villager == null) return null;
        villager.moveTo(pos.x, pos.y, pos.z, VillageManager.RANDOM.nextFloat() * 360f, 0f);
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(villager.blockPosition()), MobSpawnType.MOB_SUMMONED, null, null);
        return level.addFreshEntity(villager) ? villager : null;
    }

    private static void assignSpecialist(ServerLevel level, Villager villager, VillagerProfession profession, int tier)
    {
        int villagerLevel = Math.max(VillagerData.MIN_VILLAGER_LEVEL, Math.min(VillagerData.MAX_VILLAGER_LEVEL, tier));
        villager.setVillagerData(villager.getVillagerData().setProfession(profession).setLevel(VillagerData.MIN_VILLAGER_LEVEL));
        villager.getOffers();
        villager.setVillagerData(villager.getVillagerData().setLevel(villagerLevel));
        villager.setVillagerXp(Math.max(1, VillagerData.getMinXpPerLevel(villagerLevel)));
        villager.refreshBrain(level);
    }

    public static Map<ResourceLocation, ActiveSpecialist> byProfession(Collection<ActiveSpecialist> specialists)
    {
        Map<ResourceLocation, ActiveSpecialist> best = new LinkedHashMap<>();
        if (specialists == null) return best;
        for (ActiveSpecialist specialist : specialists)
            best.merge(specialist.getProfession(), specialist, (a, b) -> (b.getTier() > a.getTier()) ? b : a);
        return best;
    }

    public static ResourceStage calculateBonus(EconomyResource resource, Collection<ActiveSpecialist> specialists)
    {
        ResourceStage total = ResourceStage.NONE;
        if (resource == null || specialists == null) return total;
        for (ActiveSpecialist specialist : byProfession(specialists).values())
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
