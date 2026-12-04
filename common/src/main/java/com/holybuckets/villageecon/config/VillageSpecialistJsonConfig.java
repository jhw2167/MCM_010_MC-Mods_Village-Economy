package com.holybuckets.villageecon.config;

import com.google.gson.*;
import com.holybuckets.foundation.modelInterface.IStringSerializable;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.core.model.Specialist;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class VillageSpecialistJsonConfig implements IStringSerializable {

    public static final String CLASS_ID = "035";
    public static final String DEF_CONFIG_FILE_PATH = VillageEconConfig.DEF_VILLAGE_SPECIALIST_CONFIG_PATH;

    private static final String SPECIALISTS_KEY = "specialists";

    private final VillageEconomyJsonConfig economyConfig;
    private final Map<ResourceLocation, Specialist> specialists = new LinkedHashMap<>();


    public VillageSpecialistJsonConfig(VillageEconomyJsonConfig economyConfig) {
        this.economyConfig = economyConfig;
    }

    public VillageSpecialistJsonConfig(VillageEconomyJsonConfig economyConfig, String jsonString) {
        this(economyConfig);
        deserialize(jsonString);
    }


    public Collection<Specialist> getSpecialists() {
        return Collections.unmodifiableCollection(specialists.values());
    }

    @Nullable
    public Specialist getSpecialist(ResourceLocation profession) {
        return specialists.get(profession);
    }

    @Nullable
    public Specialist getSpecialist(Entity entity) {
        ResourceLocation profession = Specialist.professionOf(entity);
        if (profession == null) return null;
        Specialist specialist = specialists.get(profession);
        return (specialist != null && specialist.matches(entity)) ? specialist : null;
    }


    @Override
    public String serialize()
    {
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        specialists.values().forEach(s -> arr.add(s.serialize()));
        root.add(SPECIALISTS_KEY, arr);

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        return gson.toJson(root);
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
            throw new RuntimeException("Invalid JSON format for VillageSpecialistJsonConfig", e);
        }

        if (!root.has(SPECIALISTS_KEY) || !root.get(SPECIALISTS_KEY).isJsonArray()) {
            LoggerProject.logWarning(CLASS_ID + "001", "Specialist config has no '" + SPECIALISTS_KEY + "' array, no specialists will be active");
            return;
        }

        for (JsonElement element : root.getAsJsonArray(SPECIALISTS_KEY))
        {
            if (!element.isJsonObject()) continue;
            try {
                Specialist specialist = Specialist.deserialize(element.getAsJsonObject(), economyConfig::getResource);
                if (specialist == null) continue;
                if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(specialist.getProfession())) {
                    LoggerProject.logWarning(CLASS_ID + "002", "Specialist profession '" + specialist.getProfession()
                        + "' is not a registered villager profession, entry will be pruned");
                    continue;
                }
                if (specialists.containsKey(specialist.getProfession())) {
                    LoggerProject.logWarning(CLASS_ID + "003", "Duplicate specialist profession '" + specialist.getProfession()
                        + "', the later entry replaces the earlier one");
                }
                specialists.put(specialist.getProfession(), specialist);
            } catch (Exception e) {
                LoggerProject.logError(CLASS_ID + "004", "Error deserializing a specialist. " + e.getMessage());
            }
        }
    }


    public static VillageSpecialistJsonConfig buildDefaultConfig(VillageEconomyJsonConfig economyConfig)
    {
        VillageSpecialistJsonConfig config = new VillageSpecialistJsonConfig(economyConfig);

        EconomyResource OAK_LOG = economyConfig.getResource("oak_log");
        EconomyResource BREAD = economyConfig.getResource("bread");
        EconomyResource WOOL = economyConfig.getResource("white_wool");
        EconomyResource MOB_PARTS = economyConfig.getResource("hbs_village_econ:mob_parts");
        EconomyResource BOOK = economyConfig.getResource("book");
        EconomyResource MEAT = economyConfig.getResource("beef");
        EconomyResource IRON = economyConfig.getResource("iron_ingot");

        config.define("minecraft:weaponsmith").putStage(IRON, 2).putStage(OAK_LOG, -1);
        config.define("minecraft:fletcher").putStage(OAK_LOG, 2).putStage(BREAD, -1);
        config.define("minecraft:mason").putStage(MOB_PARTS, 1).putStage(MEAT, -1).putStage(BREAD, -1);
        config.define("minecraft:cartographer").putStage(IRON, 1).putStage(OAK_LOG, 1).putStage(BOOK, 1);
        config.define("minecraft:farmer").putStage(BREAD, 2).putStage(BOOK, 1);
        config.define("minecraft:librarian").putStage(BOOK, 2);
        config.define("minecraft:fisherman").putStage(MEAT, 1).putStage(MOB_PARTS, 1);
        config.define("minecraft:butcher").putStage(MEAT, 2).putStage(BREAD, -1);
        config.define("minecraft:cleric").putStage(BOOK, 1).putStage(MOB_PARTS, 1);
        config.define("minecraft:shepherd").putStage(WOOL, 1).putStage(MEAT, 1);
        config.define("minecraft:leatherworker").putStage(BOOK, 1).putStage(MEAT, -1);
        config.define("minecraft:armorer").putStage(MOB_PARTS, 1).putStage(IRON, -1);

        Specialist toolsmith = config.define("minecraft:toolsmith");
        for (EconomyResource resource : economyConfig.getAllResources())
            toolsmith.putStage(resource, 1);
        toolsmith.putStage(IRON, -1);

        return config;
    }

    private Specialist define(String profession) {
        Specialist specialist = new Specialist(new ResourceLocation(profession));
        specialists.put(specialist.getProfession(), specialist);
        return specialist;
    }
}
