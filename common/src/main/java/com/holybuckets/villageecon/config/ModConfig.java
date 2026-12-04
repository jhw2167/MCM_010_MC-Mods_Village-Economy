package com.holybuckets.villageecon.config;

import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.model.CycleModifier;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.EconomyResource.ResourceType;
import com.holybuckets.villageecon.config.model.VillagePersonality;
import com.holybuckets.villageecon.item.ModItems;
import net.blay09.mods.balm.api.Balm;
import net.blay09.mods.balm.api.event.EventPriority;
import net.blay09.mods.balm.api.event.server.ServerStartingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.Structure;

import javax.annotation.Nullable;
import java.io.File;
import java.util.*;

/**
 * Class: ModConfig
 * Description: Singleton configuration for the HBs Village Economy mod.
 *
 * On server start, loads the economy JSON config and hydrates all resource entries
 * against the item registry. Any resources whose items fail to resolve are pruned
 * and logged, and modifier maps referencing unknown resources are warned about.
 */
public class ModConfig {

    private static final String CLASS_ID = "011";
    private static ModConfig INSTANCE;

    private VillageEconomyJsonConfig economyConfig;
    private VillageSpecialistJsonConfig specialistConfig;
    private final Set<ResourceLocation> villageStructures = new HashSet<>();
    private final Set<ResourceLocation> customMayorSpawnStructures = new HashSet<>();

    public static ModConfig getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ModConfig();
        }
        return INSTANCE;
    }

    private ModConfig() { }

    public static void init(EventRegistrar registrar) {
        INSTANCE = ModConfig.getInstance();
        registrar.registerOnBeforeServerStarted(ModConfig::onBeforeServerStarted, EventPriority.High);
        registrar.registerOnServerStopped(ModConfig::onServerStopped, EventPriority.Low);
    }


    //** Balm config access **//
    public static VillageEconConfig getBalmConfig() {
        VillageEconConfig config = Balm.getConfig().getActiveConfig(VillageEconConfig.class);
        return (config != null) ? config : new VillageEconConfig();
    }

    public static VillageEconConfig.DefaultEconomyConfigs getDefaults() {
        return getBalmConfig().defaultEconomyConfigs;
    }


    //** Economy config access **//
    public VillageEconomyJsonConfig getEconomyConfig() {
        return economyConfig;
    }

    public VillageSpecialistJsonConfig getSpecialistConfig() {
        return specialistConfig;
    }

    public float getStartingReserveCurrency(int villageLevel) {
        float base = getDefaults().startingReserveCurrency;
        if (base <= 0f) return 0f;

        float growthFactor = getDefaults().growthFactor;
        if (growthFactor <= 0f) return base;

        int steps = villageLevel - VillageEconConfig.STARTING_VILLAGE_LEVEL;
        return base * (float) Math.pow(growthFactor, steps);
    }

    public Collection<EconomyResource> getResources(ResourceType type) {
        return economyConfig.getResources(type);
    }

    public List<EconomyResource> getAllResources() {
        return economyConfig.getAllResources();
    }

    @Nullable
    public EconomyResource getResource(String resourceId) {
        return economyConfig.getResource(resourceId);
    }

    public Collection<VillagePersonality> getPersonalities() {
        return economyConfig.getPersonalities();
    }

    public VillagePersonality getVillagePersonality(String id) {
        return economyConfig.getPersonality(id);
    }

    public Collection<CycleModifier> getCycleModifiers() {
        return economyConfig.getCycleModifiers();
    }

    public List<VillagePersonality> getPersonalitiesForBiome(ResourceLocation biome) {
        return economyConfig.getPersonalities().stream()
            .filter(p -> p.allowsBiome(biome)).toList();
    }

    public List<VillagePersonality> getTemperamentPersonalities() {
        return economyConfig.getPersonalities().stream()
            .filter(p -> p.getBiomeWhiteList().isEmpty()).toList();
    }

    @Nullable
    public VillagePersonality getBiomePersonality(ResourceLocation biome) {
        if (biome == null) return null;
        for (VillagePersonality p : economyConfig.getPersonalities()) {
            if (p.getBiomeWhiteList().contains(biome) && p.allowsBiome(biome)) return p;
        }
        return null;
    }

    public List<EconomyResource> getLuxuriesForBiome(ResourceLocation biome) {
        return economyConfig.getResources(ResourceType.LUXURY).stream()
            .filter(r -> r.allowsBiome(biome)).toList();
    }

    public Item getCurrencyItem() {
        Item item = HBUtil.ItemUtil.itemNameToItem(getBalmConfig().tradeConfigs.currencyItem);
        return (item != null) ? item : Items.EMERALD;
    }

    /** Sprite plotted for each historical sale on the trade screen price graph **/
    public Item getGraphMarkerItem() {
        return ModItems.dot.get();
    }

    public int getMayorTradeSlotCapacity() {
        return Math.max(1, getBalmConfig().tradeConfigs.mayorTradeSlotCapacity);
    }

    public Set<ResourceLocation> getVillageStructures() {
        return Collections.unmodifiableSet(villageStructures);
    }

    public boolean isVillageStructure(ResourceLocation structureLoc) {
        if (structureLoc == null) return false;
        return villageStructures.contains(structureLoc);
    }

    public Set<ResourceLocation> getCustomMayorSpawnStructures() {
        return Collections.unmodifiableSet(customMayorSpawnStructures);
    }

    public boolean isCustomMayorSpawnStructure(ResourceLocation structureLoc) {
        if (structureLoc == null) return false;
        return customMayorSpawnStructures.contains(structureLoc);
    }

    public boolean isMayorSpawnStructure(ResourceLocation structureLoc) {
        return isVillageStructure(structureLoc) || isCustomMayorSpawnStructure(structureLoc);
    }


    //** Loading and hydration **//

    private void onBeforeServerStarted(@Nullable MinecraftServer server)
    {
        VillageEconConfig activeConfig = getBalmConfig();
        String configPath = activeConfig.villageEconomyConfig;

        File configFile        = new File(configPath);
        File defaultConfigFile = new File(VillageEconomyJsonConfig.DEF_CONFIG_FILE_PATH);

        LoggerProject.logInfo("011000",
            "Loading village economy config from: " + configFile.getAbsolutePath());

        String json = HBUtil.FileIO.loadJsonConfigs(
            configFile,
            defaultConfigFile,
            VillageEconomyJsonConfig.buildDefaultConfig()
        );

        try {
            this.economyConfig = new VillageEconomyJsonConfig(json);
        } catch (RuntimeException e) {
            String msg = String.format("Failed to parse user village economy config JSON: %s. Error:\n %s.\n\n Default configs will be applied",
                configFile.getAbsolutePath(), e.getCause());
            LoggerProject.logError("011001", msg);
            this.economyConfig = new VillageEconomyJsonConfig(
                VillageEconomyJsonConfig.buildDefaultConfig().serialize()
            );
        }

        EconomyResource.setCurrency(getCurrencyItem());
        hydrateResources();
        validateModifierReferences();
        validateLuxuryPool();
        loadSpecialistConfig(activeConfig);
        loadVillageStructures(activeConfig);
        loadCustomMayorSpawnStructures(activeConfig, server);

        LoggerProject.logInfo("011002",
            "Village economy config loaded: " + economyConfig.getAllResources().size() + " resource(s), "
            + economyConfig.getPersonalities().size() + " personality modifier(s), "
            + economyConfig.getCycleModifiers().size() + " cycle modifier(s)");
    }

    private void hydrateResources()
    {
        List<String> toRemove = new ArrayList<>();
        for (EconomyResource resource : economyConfig.getAllResources())
        {
            resource.hydrate();
            if (!resource.isValid()) {
                LoggerProject.logError("011003",
                    "Economy resource '" + resource.getResourceId()
                    + "': item not found in registry, removing resource");
                toRemove.add(resource.getResourceId());
            }
        }
        toRemove.forEach(economyConfig::removeResource);
    }

    private void validateModifierReferences()
    {
        for (VillagePersonality p : economyConfig.getPersonalities()) {
            pruneRemovedResources(p.getResourceDemandModifiers().keySet(), "personality '" + p.getId() + "' resourceDemandModifiers");
            pruneRemovedResources(p.getResourceProductionModifiers().keySet(), "personality '" + p.getId() + "' resourceProductionModifiers");
        }
        for (CycleModifier c : economyConfig.getCycleModifiers()) {
            pruneRemovedResources(c.getResourceDemandModifiers().keySet(), "cycle modifier '" + c.getId() + "' resourceDemandModifiers");
            pruneRemovedResources(c.getResourceProductionModifiers().keySet(), "cycle modifier '" + c.getId() + "' resourceProductionModifiers");
        }
    }

    private void pruneRemovedResources(Set<EconomyResource> keys, String owner) {
        keys.removeIf(resource -> {
            if (economyConfig.hasResource(resource.getResourceId())) return false;
            LoggerProject.logWarning("011004",
                owner + " references removed resource '" + resource.getResourceId() + "'; the modifier was dropped");
            return true;
        });
    }

    private void loadSpecialistConfig(VillageEconConfig activeConfig)
    {
        File configFile        = new File(activeConfig.villageEconomySpecialistConfig);
        File defaultConfigFile = new File(VillageSpecialistJsonConfig.DEF_CONFIG_FILE_PATH);

        LoggerProject.logInfo("011010",
            "Loading village specialist config from: " + configFile.getAbsolutePath());

        String json = HBUtil.FileIO.loadJsonConfigs(
            configFile,
            defaultConfigFile,
            VillageSpecialistJsonConfig.buildDefaultConfig(economyConfig)
        );

        try {
            this.specialistConfig = new VillageSpecialistJsonConfig(economyConfig, json);
        } catch (RuntimeException e) {
            String msg = String.format("Failed to parse user village specialist config JSON: %s. Error:\n %s.\n\n Default configs will be applied",
                configFile.getAbsolutePath(), e.getCause());
            LoggerProject.logError("011011", msg);
            this.specialistConfig = VillageSpecialistJsonConfig.buildDefaultConfig(economyConfig);
        }

        LoggerProject.logInfo("011012",
            "Village specialist config loaded: " + specialistConfig.getSpecialists().size() + " specialist(s)");
    }

    /** Ensure the luxury pool can satisfy the assigned luxury count **/
    private void validateLuxuryPool()
    {
        int poolSize = economyConfig.getResources(ResourceType.LUXURY).size();
        int assigned = getDefaults().assignedLuxuryResourceCount;
        if (assigned > poolSize) {
            LoggerProject.logWarning("011005",
                "assignedLuxuryResourceCount (" + assigned + ") exceeds the luxury pool size ("
                + poolSize + "); villages will be assigned at most " + poolSize + " luxuries");
        }
    }

    /** Parse the configured village structure ids into resource locations **/
    private void loadVillageStructures(VillageEconConfig activeConfig)
    {
        villageStructures.clear();
        for (String structId : activeConfig.villageStructures) {
            try {
                villageStructures.add(new ResourceLocation(structId));
            } catch (Exception e) {
                LoggerProject.logWarning("011006",
                    "Invalid village structure id in config: '" + structId + "'. " + e.getMessage());
            }
        }
    }

    private void loadCustomMayorSpawnStructures(VillageEconConfig activeConfig, @Nullable MinecraftServer server)
    {
        customMayorSpawnStructures.clear();
        if (activeConfig.customMayorSpawnStructures == null) return;

        Registry<Structure> registry = (server == null) ? null : server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (String structId : activeConfig.customMayorSpawnStructures) {
            ResourceLocation loc = (structId == null) ? null : ResourceLocation.tryParse(structId.trim());
            if (loc == null) {
                LoggerProject.logWarning("011007",
                    "Invalid custom mayor spawn structure id in config: '" + structId + "'");
                continue;
            }
            if (registry != null && !registry.containsKey(loc)) {
                LoggerProject.logWarning("011008",
                    "Custom mayor spawn structure '" + loc + "' is not registered; is its mod installed? Skipping");
                continue;
            }
            customMayorSpawnStructures.add(loc);
        }

        LoggerProject.logInfo("011009",
            "Loaded " + customMayorSpawnStructures.size() + " custom mayor spawn structure(s)");
    }

    private void onServerStopped() {
        INSTANCE = null;
    }

    // -----------------------------------------------------------------------
    // Static event adapters
    // -----------------------------------------------------------------------

    private static void onBeforeServerStarted(ServerStartingEvent event) {
        getInstance().onBeforeServerStarted(event.getServer());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        getInstance().onServerStopped();
    }
}
