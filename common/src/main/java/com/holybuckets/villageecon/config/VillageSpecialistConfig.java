package com.holybuckets.villageecon.config;

import com.google.gson.*;
import com.holybuckets.foundation.modelInterface.IStringSerializable;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.core.model.Specialist;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class VillageSpecialistConfig implements IStringSerializable {

    public static final String CLASS_ID = "035";
    public static final String DEF_CONFIG_FILE_PATH = VillageEconConfig.DEF_VILLAGE_SPECIALIST_CONFIG_PATH;

    private static final String SPECIALISTS_KEY = "specialists";
    private static final String PROFESSION_KEY = "profession";

    private final VillageEconomyJsonConfig economyConfig;
    private final Map<ResourceLocation, Specialist> specialists = new LinkedHashMap<>();


    public VillageSpecialistConfig(VillageEconomyJsonConfig economyConfig) {
        this.economyConfig = economyConfig;
    }

    public VillageSpecialistConfig(VillageEconomyJsonConfig economyConfig, String jsonString) {
        this(economyConfig);
        deserialize(jsonString);
    }


    public Collection<Specialist> getSpecialists() {
        return Collections.unmodifiableCollection(specialists.values());
    }

    @Nullable
    public Specialist getSpecialist(ResourceLocation profession) {
        return (profession == null) ? null : specialists.get(profession);
    }


    @Override
    public String serialize()
    {
        JsonArray arr = new JsonArray();
        for (Specialist specialist : specialists.values()) {
            JsonObject obj = new JsonObject();
            obj.addProperty(PROFESSION_KEY, specialist.getProfession().toString());
            ResourceStage.serializeStages(specialist.getStages(), obj);
            arr.add(obj);
        }

        JsonObject root = new JsonObject();
        root.add(SPECIALISTS_KEY, arr);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root);
    }

    @Override
    public void deserialize(String jsonString) throws RuntimeException
    {
        specialists.clear();
        if (jsonString == null || jsonString.isBlank()) return;

        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(jsonString);
            if (!parsed.isJsonObject())
                throw new JsonParseException("Expected a JSON object at the root of the config");
            root = parsed.getAsJsonObject();
        } catch (Exception e) {
            throw new RuntimeException("Invalid JSON format for VillageSpecialistConfig", e);
        }

        if (!root.has(SPECIALISTS_KEY) || !root.get(SPECIALISTS_KEY).isJsonArray()) {
            LoggerProject.logWarning(CLASS_ID + "001", "Specialist config has no '" + SPECIALISTS_KEY + "' array, no specialists will be active");
            return;
        }

        for (JsonElement element : root.getAsJsonArray(SPECIALISTS_KEY)) {
            if (!element.isJsonObject()) continue;
            try {
                deserializeSpecialist(element.getAsJsonObject());
            } catch (Exception e) {
                LoggerProject.logError(CLASS_ID + "004", "Error deserializing a specialist. " + e.getMessage());
            }
        }
    }

    private void deserializeSpecialist(JsonObject obj)
    {
        String rawProfession = obj.has(PROFESSION_KEY) ? obj.get(PROFESSION_KEY).getAsString() : "";
        ResourceLocation profession = ResourceLocation.tryParse(rawProfession);
        if (rawProfession.isBlank() || profession == null || !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(profession)) {
            LoggerProject.logWarning(CLASS_ID + "002", "Specialist profession '" + rawProfession
                + "' is not a registered villager profession, entry will be pruned");
            return;
        }
        if (specialists.containsKey(profession)) {
            LoggerProject.logWarning(CLASS_ID + "003", "Duplicate specialist profession '" + profession
                + "', the later entry replaces the earlier one");
        }

        JsonObject stageEntries = obj.deepCopy();
        stageEntries.remove(PROFESSION_KEY);
        Map<EconomyResource, ResourceStage> stages = new LinkedHashMap<>();
        ResourceStage.deserializeStages(stageEntries, economyConfig::getResource, stages::put, "specialist: " + profession);
        specialists.put(profession, new Specialist(profession, stages));
    }


    public static VillageSpecialistConfig buildDefaultConfig(VillageEconomyJsonConfig economyConfig)
    {
        VillageSpecialistConfig config = new VillageSpecialistConfig(economyConfig);

        EconomyResource OAK_LOG = economyConfig.getResource("oak_log");
        EconomyResource BREAD = economyConfig.getResource("bread");
        EconomyResource WOOL = economyConfig.getResource("white_wool");
        EconomyResource MOB_PARTS = economyConfig.getResource("hbs_village_econ:mob_parts");
        EconomyResource BOOK = economyConfig.getResource("book");
        EconomyResource MEAT = economyConfig.getResource("beef");
        EconomyResource IRON = economyConfig.getResource("iron_ingot");

        config.define("minecraft:weaponsmith", IRON, 2, OAK_LOG, -1);
        config.define("minecraft:fletcher", OAK_LOG, 2, BREAD, -1);
        config.define("minecraft:mason", MOB_PARTS, 1, MEAT, -1, BREAD, -1);
        config.define("minecraft:cartographer", IRON, 1, OAK_LOG, 1, BOOK, 1);
        config.define("minecraft:farmer", BREAD, 2, BOOK, 1);
        config.define("minecraft:librarian", BOOK, 2);
        config.define("minecraft:fisherman", MEAT, 1, MOB_PARTS, 1);
        config.define("minecraft:butcher", MEAT, 2, BREAD, -1);
        config.define("minecraft:cleric", BOOK, 1, MOB_PARTS, 1);
        config.define("minecraft:shepherd", WOOL, 1, MEAT, 1);
        config.define("minecraft:leatherworker", BOOK, 1, MEAT, -1);
        config.define("minecraft:armorer", MOB_PARTS, 1, IRON, -1);

        Map<EconomyResource, ResourceStage> toolsmith = new LinkedHashMap<>();
        for (EconomyResource resource : economyConfig.getAllResources())
            toolsmith.put(resource, ResourceStage.of(1));
        if (IRON != null) toolsmith.put(IRON, ResourceStage.of(-1));
        config.define("minecraft:toolsmith", toolsmith);

        return config;
    }

    private void define(String profession, Object... resourceStagePairs)
    {
        Map<EconomyResource, ResourceStage> stages = new LinkedHashMap<>();
        for (int i = 0; i + 1 < resourceStagePairs.length; i += 2) {
            if (resourceStagePairs[i] instanceof EconomyResource resource && resourceStagePairs[i + 1] instanceof Integer stage)
                stages.put(resource, ResourceStage.of(stage));
        }
        define(profession, stages);
    }

    private void define(String profession, Map<EconomyResource, ResourceStage> stages) {
        ResourceLocation id = new ResourceLocation(profession);
        specialists.put(id, new Specialist(id, stages));
    }
}
