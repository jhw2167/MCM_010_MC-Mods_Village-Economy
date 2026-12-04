package com.holybuckets.villageecon.config.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.VillageEconConfig;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

public class VillagePersonality {

    public static final String CLASS_ID = "008";

    private final String id;
    private float markup;
    private float interestModifier;
    private float agreeableness;
    private final Map<EconomyResource, ResourceStage> resourceDemandModifiers = new LinkedHashMap<>();
    private final Map<EconomyResource, ResourceStage> resourceProductionModifiers = new LinkedHashMap<>();
    private final Set<ResourceLocation> biomeWhiteList = new HashSet<>();
    private final Set<ResourceLocation> biomeBlackList = new HashSet<>();


    public VillagePersonality(String id) {
        this.id = (id == null) ? "" : id.trim();
        this.markup = VillageEconConfig.DEF_MARKUP;
        this.interestModifier = VillageEconConfig.DEF_INTEREST_MODIFIER;
        this.agreeableness = VillageEconConfig.DEF_AGREEABLENESS;
    }

    public VillagePersonality(String id, float markup, float interestModifier) {
        this(id);
        setMarkup(markup);
        setInterestModifier(interestModifier);
    }


    public String getId() { return id; }

    public float getMarkup() { return markup; }

    public float getInterestModifier() { return interestModifier; }

    public float getAgreeableness() { return agreeableness; }

    public ResourceStage getDemandStage(EconomyResource resource) {
        return resourceDemandModifiers.getOrDefault(resource, ResourceStage.NONE);
    }

    public ResourceStage getProductionStage(EconomyResource resource) {
        return resourceProductionModifiers.getOrDefault(resource, ResourceStage.NONE);
    }

    public Map<EconomyResource, ResourceStage> getResourceDemandModifiers() { return resourceDemandModifiers; }

    public Map<EconomyResource, ResourceStage> getResourceProductionModifiers() { return resourceProductionModifiers; }

    public Set<ResourceLocation> getBiomeWhiteList() { return biomeWhiteList; }

    public Set<ResourceLocation> getBiomeBlackList() { return biomeBlackList; }

    public boolean allowsBiome(ResourceLocation biome) {
        if (biome == null) return true;
        if (biomeBlackList.contains(biome)) return false;
        return biomeWhiteList.isEmpty() || biomeWhiteList.contains(biome);
    }


    public void setMarkup(Float markup) {
        if (markup == null || markup < 0) {
            LoggerProject.logWarning(CLASS_ID + "005", "Invalid markup for personality: " + id
                + ". Using default value of " + VillageEconConfig.DEF_MARKUP);
            this.markup = VillageEconConfig.DEF_MARKUP;
            return;
        }
        this.markup = markup;
    }

    public void setInterestModifier(Float interestModifier) {
        if (interestModifier == null || interestModifier < 0) {
            LoggerProject.logWarning(CLASS_ID + "006", "Invalid interestModifier for personality: " + id
                + ". Using default value of " + VillageEconConfig.DEF_INTEREST_MODIFIER);
            this.interestModifier = VillageEconConfig.DEF_INTEREST_MODIFIER;
            return;
        }
        this.interestModifier = interestModifier;
    }

    public void setAgreeableness(Float agreeableness) {
        if (agreeableness == null || agreeableness < 0 || agreeableness > 1) {
            LoggerProject.logWarning(CLASS_ID + "008", "Invalid agreeableness for personality: " + id
                + ". Must be between 0 and 1. Using default value of " + VillageEconConfig.DEF_AGREEABLENESS);
            this.agreeableness = VillageEconConfig.DEF_AGREEABLENESS;
            return;
        }
        this.agreeableness = agreeableness;
    }

    public void putDemandModifier(EconomyResource resource, ResourceStage stage) {
        putModifier(resourceDemandModifiers, resource, stage, "resourceDemandModifiers");
    }

    public void putProductionModifier(EconomyResource resource, ResourceStage stage) {
        putModifier(resourceProductionModifiers, resource, stage, "resourceProductionModifiers");
    }

    public VillagePersonality addDemandStage(EconomyResource resource, ResourceStage stage) {
        putDemandModifier(resource, getDemandStage(resource).add(stage));
        return this;
    }

    public VillagePersonality addProductionStage(EconomyResource resource, ResourceStage stage) {
        putProductionModifier(resource, getProductionStage(resource).add(stage));
        return this;
    }

    private void putModifier(Map<EconomyResource, ResourceStage> target, EconomyResource resource, ResourceStage stage, String property) {
        if (resource == null) return;
        if (stage == null) {
            LoggerProject.logWarning(CLASS_ID + "007", "Invalid value in " + property + " for personality: " + id
                + ". Using default stage of 0");
            target.put(resource, ResourceStage.NONE);
            return;
        }
        target.put(resource, stage);
    }


    public JsonObject serialize()
    {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", id);
        obj.addProperty("markup", markup);
        obj.addProperty("interestModifier", interestModifier);
        obj.addProperty("agreeableness", agreeableness);

        obj.add("resourceDemandModifiers", serializeModifierMap(resourceDemandModifiers));
        obj.add("resourceProductionModifiers", serializeModifierMap(resourceProductionModifiers));

        if (!biomeWhiteList.isEmpty()) {
            JsonArray whitelist = new JsonArray();
            biomeWhiteList.forEach(b -> whitelist.add(b.toString()));
            obj.add("biomeWhiteList", whitelist);
        }
        if (!biomeBlackList.isEmpty()) {
            JsonArray blacklist = new JsonArray();
            biomeBlackList.forEach(b -> blacklist.add(b.toString()));
            obj.add("biomeBlackList", blacklist);
        }
        return obj;
    }

    static JsonObject serializeModifierMap(Map<EconomyResource, ResourceStage> map) {
        JsonObject obj = new JsonObject();
        ResourceStage.serializeStages(map, obj);
        return obj;
    }

    public static VillagePersonality deserialize(JsonObject obj, Function<String, EconomyResource> resolver)
    {
        String id = obj.has("id") ? obj.get("id").getAsString() : "";
        VillagePersonality personality = new VillagePersonality(id);

        if (id.isEmpty()) {
            LoggerProject.logError(CLASS_ID + "001", "Personality entry is missing 'id' property, entry will be pruned");
            return personality;
        }

        try {
            if (obj.has("markup"))
                personality.setMarkup(obj.get("markup").getAsFloat());
        } catch (Exception e) {
            LoggerProject.logError(CLASS_ID + "002", "Error parsing markup for personality: " + id + ". " + e.getMessage());
        }

        try {
            if (obj.has("interestModifier"))
                personality.setInterestModifier(obj.get("interestModifier").getAsFloat());
        } catch (Exception e) {
            LoggerProject.logError(CLASS_ID + "003", "Error parsing interestModifier for personality: " + id + ". " + e.getMessage());
        }

        try {
            if (obj.has("agreeableness"))
                personality.setAgreeableness(obj.get("agreeableness").getAsFloat());
        } catch (Exception e) {
            LoggerProject.logError(CLASS_ID + "009", "Error parsing agreeableness for personality: " + id + ". " + e.getMessage());
        }

        deserializeModifierMap(obj, "resourceDemandModifiers", resolver, personality::putDemandModifier, "personality: " + id);
        deserializeModifierMap(obj, "resourceProductionModifiers", resolver, personality::putProductionModifier, "personality: " + id);

        EconomyResource.parseBiomeList(obj, "biomeWhiteList", personality.biomeWhiteList, "personality: " + id);
        EconomyResource.parseBiomeList(obj, "biomeBlackList", personality.biomeBlackList, "personality: " + id);

        return personality;
    }

    static void deserializeModifierMap(JsonObject obj, String property, Function<String, EconomyResource> resolver,
        BiConsumer<EconomyResource, ResourceStage> consumer, String ownerId)
    {
        if (!obj.has(property) || !obj.get(property).isJsonObject()) return;
        ResourceStage.deserializeStages(obj.getAsJsonObject(property), resolver, consumer, ownerId + " " + property);
    }
}
