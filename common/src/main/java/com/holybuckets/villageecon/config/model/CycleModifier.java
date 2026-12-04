package com.holybuckets.villageecon.config.model;

import com.google.gson.JsonObject;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.VillageEconConfig;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;


public class CycleModifier {

    public static final String CLASS_ID = "009";

    public static final String NONE_ID = "none";

    private final String id;
    private String displayName;
    private int weight;
    private final Map<EconomyResource, ResourceStage> resourceDemandModifiers = new LinkedHashMap<>();
    private final Map<EconomyResource, ResourceStage> resourceProductionModifiers = new LinkedHashMap<>();


    public CycleModifier(String id) {
        this.id = (id == null) ? "" : id.trim();
        this.displayName = this.id;
        this.weight = VillageEconConfig.DEF_WEIGHT;
    }

    public CycleModifier(String id, String displayName, int weight) {
        this(id);
        if (displayName != null && !displayName.isBlank())
            this.displayName = displayName;
        setWeight(weight);
    }


    public String getId() { return id; }

    public String getDisplayName() { return displayName; }

    public int getWeight() { return weight; }

    public boolean isNone() { return NONE_ID.equalsIgnoreCase(id); }

    public ResourceStage getDemandStage(EconomyResource resource) {
        return resourceDemandModifiers.getOrDefault(resource, ResourceStage.NONE);
    }

    public ResourceStage getProductionStage(EconomyResource resource) {
        return resourceProductionModifiers.getOrDefault(resource, ResourceStage.NONE);
    }

    public Map<EconomyResource, ResourceStage> getResourceDemandModifiers() { return resourceDemandModifiers; }

    public Map<EconomyResource, ResourceStage> getResourceProductionModifiers() { return resourceProductionModifiers; }


    public void setWeight(Integer weight) {
        if (weight == null || weight < 0) {
            LoggerProject.logWarning(CLASS_ID + "004", "Invalid weight for cycle modifier: " + id
                + ". Using default value of " + VillageEconConfig.DEF_WEIGHT);
            this.weight = VillageEconConfig.DEF_WEIGHT;
            return;
        }
        this.weight = weight;
    }

    public void putDemandModifier(EconomyResource resource, ResourceStage stage) {
        putModifier(resourceDemandModifiers, resource, stage);
    }

    public void putProductionModifier(EconomyResource resource, ResourceStage stage) {
        putModifier(resourceProductionModifiers, resource, stage);
    }

    public CycleModifier addDemandStage(EconomyResource resource, ResourceStage stage) {
        putDemandModifier(resource, getDemandStage(resource).add(stage));
        return this;
    }

    public CycleModifier addProductionStage(EconomyResource resource, ResourceStage stage) {
        putProductionModifier(resource, getProductionStage(resource).add(stage));
        return this;
    }

    private void putModifier(Map<EconomyResource, ResourceStage> target, EconomyResource resource, ResourceStage stage) {
        if (resource == null) return;
        target.put(resource, (stage == null) ? ResourceStage.NONE : stage);
    }


    public JsonObject serialize()
    {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", id);
        obj.addProperty("displayName", displayName);
        obj.addProperty("weight", weight);
        if (!resourceDemandModifiers.isEmpty())
            obj.add("resourceDemandModifiers", VillagePersonality.serializeModifierMap(resourceDemandModifiers));
        if (!resourceProductionModifiers.isEmpty())
            obj.add("resourceProductionModifiers", VillagePersonality.serializeModifierMap(resourceProductionModifiers));
        return obj;
    }

    public static CycleModifier deserialize(JsonObject obj, Function<String, EconomyResource> resolver)
    {
        String id = obj.has("id") ? obj.get("id").getAsString() : "";
        CycleModifier modifier = new CycleModifier(id);

        if (id.isEmpty()) {
            LoggerProject.logError(CLASS_ID + "001", "Cycle modifier entry is missing 'id' property, entry will be pruned");
            return modifier;
        }

        try {
            if (obj.has("displayName"))
                modifier.displayName = obj.get("displayName").getAsString();
        } catch (Exception e) {
            LoggerProject.logError(CLASS_ID + "002", "Error parsing displayName for cycle modifier: " + id + ". " + e.getMessage());
        }

        try {
            if (obj.has("weight"))
                modifier.setWeight(obj.get("weight").getAsInt());
        } catch (Exception e) {
            LoggerProject.logError(CLASS_ID + "003", "Error parsing weight for cycle modifier: " + id + ". " + e.getMessage());
        }

        VillagePersonality.deserializeModifierMap(obj, "resourceDemandModifiers", resolver, modifier::putDemandModifier, "cycle modifier: " + id);
        VillagePersonality.deserializeModifierMap(obj, "resourceProductionModifiers", resolver, modifier::putProductionModifier, "cycle modifier: " + id);

        return modifier;
    }
}
