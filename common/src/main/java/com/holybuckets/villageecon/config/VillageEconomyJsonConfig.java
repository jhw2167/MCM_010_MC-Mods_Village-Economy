package com.holybuckets.villageecon.config;

import com.google.gson.*;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.modelInterface.IStringSerializable;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.model.CycleModifier;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.EconomyResource.ResourceType;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.config.model.VillagePersonality;

import javax.annotation.Nullable;
import java.util.*;

public class VillageEconomyJsonConfig implements IStringSerializable {

    public static final String CLASS_ID = "010";
    public static final String DEF_CONFIG_FILE_PATH = VillageEconConfig.DEF_VILLAGE_ECONOMY_CONFIG_PATH;

    private final Map<String, EconomyResource> staples = new LinkedHashMap<>();
    private final Map<String, EconomyResource> basics = new LinkedHashMap<>();
    private final Map<String, EconomyResource> industrials = new LinkedHashMap<>();
    private final Map<String, EconomyResource> luxuries = new LinkedHashMap<>();
    private final Map<String, VillagePersonality> personalityModifiers = new LinkedHashMap<>();
    private final Map<String, CycleModifier> cycleModifiers = new LinkedHashMap<>();


    //** Constructors **//
    public VillageEconomyJsonConfig() {
    }

    public VillageEconomyJsonConfig(String jsonString) {
        this();
        deserialize(jsonString);
    }


    //** Getters **//
    public Collection<EconomyResource> getResources(ResourceType type) {
        return switch (type) {
            case CURRENCY ->  Collections.EMPTY_LIST;
            case STAPLE -> Collections.unmodifiableCollection(staples.values());
            case BASIC -> Collections.unmodifiableCollection(basics.values());
            case INDUSTRIAL -> Collections.unmodifiableCollection(industrials.values());
            case LUXURY -> Collections.unmodifiableCollection(luxuries.values());
        };
    }

    /** All resources across the three pools, in definition order **/
    public List<EconomyResource> getAllResources() {
        List<EconomyResource> all = new ArrayList<>();
        all.addAll(staples.values());
        all.addAll(basics.values());
        all.addAll(industrials.values());
        all.addAll(luxuries.values());
        return all;
    }

    @Nullable
    public EconomyResource getResource(String resourceId) {
        if (staples.containsKey(resourceId)) return staples.get(resourceId);
        if (basics.containsKey(resourceId)) return basics.get(resourceId);
        if (industrials.containsKey(resourceId)) return industrials.get(resourceId);
        return luxuries.get(resourceId);
    }

    public boolean hasResource(String resourceId) {
        return getResource(resourceId) != null;
    }

    public Collection<VillagePersonality> getPersonalities() {
        return Collections.unmodifiableCollection(personalityModifiers.values());
    }

    @Nullable
    public VillagePersonality getPersonality(String id) {
        return personalityModifiers.get(id);
    }

    public Collection<CycleModifier> getCycleModifiers() {
        return Collections.unmodifiableCollection(cycleModifiers.values());
    }

    @Nullable
    public CycleModifier getCycleModifier(String id) {
        return cycleModifiers.get(id);
    }

    /** Removes a resource by id from whichever pool holds it. Used during registry resolution pruning **/
    public void removeResource(String resourceId) {
        staples.remove(resourceId);
        basics.remove(resourceId);
        industrials.remove(resourceId);
        luxuries.remove(resourceId);
    }


    //** SERIALIZERS **//

    @Override
    public String serialize()
    {
        JsonObject root = new JsonObject();

        JsonObject resources = new JsonObject();
        resources.add("staples", serializeResourcePool(staples));
        resources.add("basics", serializeResourcePool(basics));
        resources.add("industrials", serializeResourcePool(industrials));
        resources.add("luxuries", serializeResourcePool(luxuries));
        root.add("resources", resources);

        JsonArray personalities = new JsonArray();
        personalityModifiers.values().forEach(p -> personalities.add(p.serialize()));
        root.add("personalityModifiers", personalities);

        JsonArray cycles = new JsonArray();
        cycleModifiers.values().forEach(c -> cycles.add(c.serialize()));
        root.add("cycleModifiers", cycles);

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        return gson.toJson(root);
    }

    private static JsonArray serializeResourcePool(Map<String, EconomyResource> pool) {
        JsonArray arr = new JsonArray();
        pool.values().forEach(r -> arr.add(r.serialize()));
        return arr;
    }

    @Override
    public void deserialize(String jsonString) throws RuntimeException
    {
        if (jsonString == null || jsonString.isBlank()) return;

        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(jsonString);
            if (!parsed.isJsonObject())
                throw new JsonParseException("Expected a JSON object at the root of the config");
            root = parsed.getAsJsonObject();
        } catch (Exception e) {
            throw new RuntimeException("Invalid JSON format for VillageEconomyJsonConfig", e);
        }

        parseResources(root);
        parsePersonalities(root);
        parseCycleModifiers(root);
    }

    private void parseResources(JsonObject root)
    {
        if (!root.has("resources") || !root.get("resources").isJsonObject()) {
            LoggerProject.logWarning(CLASS_ID + "004", "Economy config has no 'resources' section, default resources will be applied");
            return;
        }
        JsonObject resources = root.getAsJsonObject("resources");

        parseResourcePool(resources, "staples", ResourceType.STAPLE, staples);
        parseResourcePool(resources, "basics", ResourceType.BASIC, basics);
        parseResourcePool(resources, "industrials", ResourceType.INDUSTRIAL, industrials);
        parseResourcePool(resources, "luxuries", ResourceType.LUXURY, luxuries);
    }

    private void parseResourcePool(JsonObject resources, String property, ResourceType type, Map<String, EconomyResource> target)
    {
        target.clear();
        if (!resources.has(property) || !resources.get(property).isJsonArray()) return;

        JsonArray arr = resources.getAsJsonArray(property);
        for (JsonElement element : arr)
        {
            if (!element.isJsonObject()) continue;
            try {
                EconomyResource resource = EconomyResource.deserialize(element.getAsJsonObject(), type);
                if (resource.getResourceId() != null && !resource.getResourceId().isEmpty())
                    target.put(resource.getResourceId(), resource);
            } catch (Exception e) {
                LoggerProject.logError(CLASS_ID + "008", "Error deserializing a resource in '" + property + "'. " + e.getMessage());
            }
        }
    }

    private void parsePersonalities(JsonObject root)
    {
        personalityModifiers.clear();
        if (!root.has("personalityModifiers") || !root.get("personalityModifiers").isJsonArray()) return;

        JsonArray arr = root.getAsJsonArray("personalityModifiers");
        for (JsonElement element : arr)
        {
            if (!element.isJsonObject()) continue;
            try {
                VillagePersonality personality = VillagePersonality.deserialize(element.getAsJsonObject(), this::getResource);
                if (personality.getId() != null && !personality.getId().isEmpty())
                    personalityModifiers.put(personality.getId(), personality);
            } catch (Exception e) {
                LoggerProject.logError(CLASS_ID + "009", "Error deserializing a personality modifier. " + e.getMessage());
            }
        }
    }

    private void parseCycleModifiers(JsonObject root)
    {
        cycleModifiers.clear();
        if (root.has("cycleModifiers") && root.get("cycleModifiers").isJsonArray())
        {
            JsonArray arr = root.getAsJsonArray("cycleModifiers");
            for (JsonElement element : arr)
            {
                if (!element.isJsonObject()) continue;
                try {
                    CycleModifier modifier = CycleModifier.deserialize(element.getAsJsonObject(), this::getResource);
                    if (modifier.getId() != null && !modifier.getId().isEmpty())
                        cycleModifiers.put(modifier.getId(), modifier);
                } catch (Exception e) {
                    LoggerProject.logError(CLASS_ID + "010", "Error deserializing a cycle modifier. " + e.getMessage());
                }
            }
        }

        //Villages must always be able to draw a harmless modifier
        if (!cycleModifiers.containsKey(CycleModifier.NONE_ID)) {
            LoggerProject.logWarning(CLASS_ID + "011",
                "cycleModifiers is missing the '" + CycleModifier.NONE_ID + "' modifier; adding it with default weight so villages aren't always afflicted with something");
            cycleModifiers.put(CycleModifier.NONE_ID, new CycleModifier(CycleModifier.NONE_ID, CycleModifier.NONE_ID, 50));
        }
    }


    //** DEFAULTS **//

    public static VillageEconomyJsonConfig buildDefaultConfig()
    {
        VillageEconomyJsonConfig config = new VillageEconomyJsonConfig();

        //Staples - bought and sold by villages at all levels
        EconomyResource OAK_LOG = new EconomyResource(ResourceType.STAPLE, "oak_log",
            16, 1.4f, 0.5f);
        OAK_LOG.setUseTagsRaw("#minecraft:logs");

        EconomyResource BREAD = new EconomyResource(ResourceType.STAPLE, "bread",
            16, 1.35f, 0.6f);

        EconomyResource WOOL = new EconomyResource(ResourceType.STAPLE, "white_wool",
            16, 1.35f, 0.6f);
        WOOL.setUseTagsRaw("#minecraft:wool");

        config.staples.put(OAK_LOG.getResourceId(), OAK_LOG);
        config.staples.put(BREAD.getResourceId(), BREAD);
        config.staples.put(WOOL.getResourceId(), WOOL);

        //Basics - only produced by the village at basicResourceStartLevel and up
        EconomyResource IRON = new EconomyResource(ResourceType.BASIC, "iron_ingot",
            8, 1.2f, 0.5f);

        EconomyResource MOB_PARTS = new EconomyResource(ResourceType.BASIC, "hbs_village_econ:mob_parts",
            8, 1.2f, 0.5f);

        EconomyResource BOOK = new EconomyResource(ResourceType.BASIC, "book",
            8, 1.2f, 0.5f);

        EconomyResource MEAT = new EconomyResource(ResourceType.BASIC, "beef",
            8, 1.2f, 0.5f);
        MEAT.setUseTagsRaw("#hbs_village_econ:raw_meat");



        config.basics.put(IRON.getResourceId(), IRON);
        config.basics.put(MOB_PARTS.getResourceId(), MOB_PARTS);
        config.basics.put(BOOK.getResourceId(), BOOK);
        config.basics.put(MEAT.getResourceId(), MEAT);

        EconomyResource GOLD = new EconomyResource(ResourceType.INDUSTRIAL, "gold_ingot",
            8, 1.1f, 0.5f);

        EconomyResource RARE_MOB_PARTS = new EconomyResource(ResourceType.INDUSTRIAL, "hbs_village_econ:rare_mob_parts",
            8, 1.2f, 0.5f);

        config.industrials.put(GOLD.getResourceId(), GOLD);
        config.industrials.put(RARE_MOB_PARTS.getResourceId(), RARE_MOB_PARTS);

        //Luxuries - only produced at luxuryResourceStartLevel and up, assigned per village by weight
        EconomyResource CAKE = new EconomyResource(ResourceType.LUXURY, "cake", 4, 1.15f, 0f);
        EconomyResource REDSTONE = new EconomyResource(ResourceType.LUXURY, "redstone", 8, 1.15f, 0f);
        EconomyResource LAPIS = new EconomyResource(ResourceType.LUXURY, "lapis_lazuli", 8, 1.15f, 0f);
        EconomyResource GLOWSTONE = new EconomyResource(ResourceType.LUXURY, "glowstone_dust", 8, 1.15f, 0f);
        EconomyResource AMETHYST = new EconomyResource(ResourceType.LUXURY, "amethyst_shard", 4, 1.15f, 0f);

        for (EconomyResource luxury : List.of(CAKE, REDSTONE, LAPIS, GLOWSTONE, AMETHYST))
            config.luxuries.put(luxury.getResourceId(), luxury);

        addPersonalities(config);

        return config;
    }


    private static void biomes(VillagePersonality p, String... biomes) {
        for (String biome : biomes)
            p.getBiomeWhiteList().add(HBUtil.LevelUtil.toBiomeResourceLocation(biome));
    }

    //Different classifications of personalities
    // production - only modifies production
    // demand - only modifies demand
    // biome - has demand and production modifiers based on what we would expect for the biome its in, these should be general descriptors like "desert, forest, wet, coastal, barren, cliffside, arable, magical"
    // temperment - list of greedy, generous, industrious, lazy, competitive, wise, foolish, friendly, strong, weak, artistic, musical, workmanlike, noble,
    private static void addPersonalities(VillageEconomyJsonConfig config) {
        addBiomePersonalities(config);
        addTempermentPersonalities(config);
    }

    private static void addBiomePersonalities(VillageEconomyJsonConfig config)
    {
        EconomyResource OAK_LOG = config.getResource("oak_log");
        EconomyResource BREAD = config.getResource("bread");
        EconomyResource IRON = config.getResource("iron_ingot");
        EconomyResource GOLD = config.getResource("gold_ingot");
        EconomyResource CAKE = config.getResource("cake");

        VillagePersonality DESERT = personality("desert", 1.15f, 1.05f, 0.45f);
        production(DESERT, -3, OAK_LOG, BREAD);
        demand(DESERT, 2, OAK_LOG);
        demand(DESERT, 1, BREAD);
        biomes(DESERT, "desert", "badlands", "wooded_badlands", "eroded_badlands");

        VillagePersonality FOREST = personality("forest", 0.95f, 1f, 0.55f);
        production(FOREST, 2, OAK_LOG);
        production(FOREST, 1, BREAD);
        demand(FOREST, -2, OAK_LOG);
        demand(FOREST, 1, IRON);
        biomes(FOREST, "forest", "birch_forest", "old_growth_birch_forest", "dark_forest",
            "flower_forest", "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "jungle");

        VillagePersonality WET = personality("wet", 0.9f, 0.95f, 0.6f);
        production(WET, 1, OAK_LOG, BREAD);
        production(WET, -1, IRON);
        demand(WET, 1, IRON);
        biomes(WET, "swamp", "mangrove_swamp", "river", "frozen_river", "lush_caves");

        VillagePersonality COASTAL = personality("coastal", 1.1f, 1.05f, 0.7f);
        production(COASTAL, 1, BREAD, GOLD, CAKE);
        demand(COASTAL, 2, GOLD);
        demand(COASTAL, 1, CAKE);
        biomes(COASTAL, "beach", "snowy_beach", "stony_shore");

        VillagePersonality BARREN = personality("barren", 1.2f, 1f, 0.4f);
        production(BARREN, -1, OAK_LOG);
        production(BARREN, -3, BREAD);
        production(BARREN, 2, IRON);
        demand(BARREN, 1, OAK_LOG);
        demand(BARREN, 2, BREAD);
        biomes(BARREN, "stony_peaks", "jagged_peaks", "frozen_peaks", "snowy_slopes",
            "windswept_gravelly_hills", "ice_spikes");

        VillagePersonality CLIFFSIDE = personality("cliffside", 1.3f, 1.1f, 0.3f);
        production(CLIFFSIDE, 1, IRON);
        demand(CLIFFSIDE, 1, OAK_LOG, BREAD);
        biomes(CLIFFSIDE, "windswept_hills", "windswept_forest", "grove", "meadow");

        VillagePersonality ARABLE = personality("arable", 0.9f, 1f, 0.65f);
        production(ARABLE, 1, OAK_LOG);
        production(ARABLE, 2, BREAD);
        demand(ARABLE, -2, BREAD);
        demand(ARABLE, 2, GOLD);
        demand(ARABLE, 1, CAKE);
        biomes(ARABLE, "plains", "sunflower_plains", "savanna", "savanna_plateau", "cherry_grove");

        VillagePersonality MAGICAL = personality("magical", 1.25f, 1.1f, 0.5f);
        production(MAGICAL, -1, OAK_LOG, BREAD);
        production(MAGICAL, 2, GOLD);
        production(MAGICAL, 3, CAKE);
        demand(MAGICAL, 2, IRON);
        biomes(MAGICAL, "mushroom_fields", "deep_dark", "dripstone_caves");

        register(config, DESERT, FOREST, WET, COASTAL, BARREN, CLIFFSIDE, ARABLE, MAGICAL);
    }

    private static void addTempermentPersonalities(VillageEconomyJsonConfig config)
    {
        EconomyResource OAK_LOG = config.getResource("oak_log");
        EconomyResource BREAD = config.getResource("bread");
        EconomyResource IRON = config.getResource("iron_ingot");
        EconomyResource GOLD = config.getResource("gold_ingot");
        EconomyResource CAKE = config.getResource("cake");

        VillagePersonality GREEDY = personality("greedy", 2f, 1.2f, 0.15f);
        demand(GREEDY, 2, GOLD);
        demand(GREEDY, 1, CAKE);

        VillagePersonality GENEROUS = personality("generous", 0.7f, 0.9f, 0.9f);
        production(GENEROUS, 1, OAK_LOG, BREAD);
        demand(GENEROUS, -1, GOLD, CAKE);

        VillagePersonality INDUSTRIOUS = personality("industrious", 1f, 1.1f, 0.6f);
        production(INDUSTRIOUS, 1, OAK_LOG, BREAD, IRON);

        VillagePersonality LAZY = personality("lazy", 1.05f, 0.9f, 0.75f);
        production(LAZY, -1, OAK_LOG, BREAD, IRON);
        demand(LAZY, 1, OAK_LOG, BREAD);

        VillagePersonality COMPETITIVE = personality("competitive", 1.3f, 1.2f, 0.25f);
        production(COMPETITIVE, 1, IRON);
        demand(COMPETITIVE, 1, IRON, GOLD, CAKE);

        VillagePersonality WISE = personality("wise", 1.1f, 1.15f, 0.55f);
        production(WISE, 1, GOLD, CAKE);
        demand(WISE, -1, OAK_LOG, BREAD);

        VillagePersonality FOOLISH = personality("foolish", 0.85f, 0.9f, 0.95f);
        production(FOOLISH, -1, IRON);
        demand(FOOLISH, 2, GOLD, CAKE);

        VillagePersonality FRIENDLY = personality("friendly", 0.8f, 1f, 0.95f);
        production(FRIENDLY, 1, OAK_LOG, BREAD);

        VillagePersonality STRONG = personality("strong", 1.05f, 1f, 0.5f);
        production(STRONG, 1, OAK_LOG, IRON);

        VillagePersonality WEAK = personality("weak", 0.95f, 0.95f, 0.8f);
        production(WEAK, -1, IRON);
        demand(WEAK, 2, IRON);

        VillagePersonality ARTISTIC = personality("artistic", 1.2f, 1f, 0.6f);
        production(ARTISTIC, -1, OAK_LOG, BREAD);
        production(ARTISTIC, 2, GOLD);
        production(ARTISTIC, 3, CAKE);
        demand(ARTISTIC, 1, GOLD, CAKE);

        VillagePersonality MUSICAL = personality("musical", 1.15f, 1f, 0.85f);
        production(MUSICAL, 1, GOLD, CAKE);
        demand(MUSICAL, 1, GOLD, CAKE);

        VillagePersonality WORKMANLIKE = personality("workmanlike", 1f, 1.05f, 0.7f);
        production(WORKMANLIKE, 1, OAK_LOG, BREAD, IRON);
        production(WORKMANLIKE, -1, GOLD, CAKE);
        demand(WORKMANLIKE, -1, GOLD, CAKE);

        VillagePersonality NOBLE = personality("noble", 1.45f, 1.1f, 0.35f);
        production(NOBLE, 2, GOLD);
        production(NOBLE, 1, CAKE);
        demand(NOBLE, 2, GOLD);
        demand(NOBLE, 1, CAKE);

        register(config, GREEDY, GENEROUS, INDUSTRIOUS, LAZY, COMPETITIVE, WISE, FOOLISH,
            FRIENDLY, STRONG, WEAK, ARTISTIC, MUSICAL, WORKMANLIKE, NOBLE);
    }

    private static VillagePersonality personality(String id, float markup, float interestModifier, float agreeableness)
    {
        VillagePersonality p = new VillagePersonality(id, markup, interestModifier);
        p.setAgreeableness(agreeableness);
        return p;
    }

    private static void register(VillageEconomyJsonConfig config, VillagePersonality... personalities) {
        for (VillagePersonality p : personalities)
            config.personalityModifiers.put(p.getId(), p);
    }

    private static void production(VillagePersonality p, int stage, EconomyResource... resources) {
        for (EconomyResource r : resources) p.putProductionModifier(r, ResourceStage.of(stage));
    }

    private static void demand(VillagePersonality p, int stage, EconomyResource... resources) {
        for (EconomyResource r : resources) p.putDemandModifier(r, ResourceStage.of(stage));
    }


    private static void addCycleModifiers(VillageEconomyJsonConfig config) {

        CycleModifier NONE = new CycleModifier(CycleModifier.NONE_ID, "none", 50);

        CycleModifier DROUGHT = new CycleModifier("drought", "A Drought", 10);
        DROUGHT.addProductionStage(config.getResource("bread"), ResourceStage.of(-2));

        CycleModifier GOLD_RUSH = new CycleModifier("gold_rush", "A Gold Rush", 5);
        GOLD_RUSH.addDemandStage(config.getResource("gold_ingot"), ResourceStage.of(1));
        GOLD_RUSH.addProductionStage(config.getResource("gold_ingot"), ResourceStage.of(2));

        config.cycleModifiers.put(NONE.getId(), NONE);
        config.cycleModifiers.put(DROUGHT.getId(), DROUGHT);
        config.cycleModifiers.put(GOLD_RUSH.getId(), GOLD_RUSH);

    }

}
