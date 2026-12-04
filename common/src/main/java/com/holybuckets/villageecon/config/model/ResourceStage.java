package com.holybuckets.villageecon.config.model;

import com.google.gson.JsonObject;
import com.holybuckets.villageecon.LoggerProject;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class ResourceStage {

    public static final String CLASS_ID = "033";

    public static final ResourceStage NONE = new ResourceStage(0);

    private static final float POSITIVE_STEP = 0.5f;
    private static final float NEGATIVE_STEP = 0.25f;

    private final int stage;

    private ResourceStage(int stage) {
        this.stage = stage;
    }

    public static ResourceStage of(int stage) {
        return (stage == 0) ? NONE : new ResourceStage(stage);
    }

    public int getStage() { return stage; }

    public boolean isNone() { return stage == 0; }

    public ResourceStage add(ResourceStage other) {
        if (other == null || other.stage == 0) return this;
        return of(stage + other.stage);
    }

    public ResourceStage subtract(ResourceStage other) {
        if (other == null || other.stage == 0) return this;
        return of(stage - other.stage);
    }

    public float getModifier() {
        if (stage >= 0) return 1f + POSITIVE_STEP * stage;
        return Math.max(0f, 1f + NEGATIVE_STEP * stage);
    }


    public static void serializeStages(Map<EconomyResource, ResourceStage> stages, JsonObject target) {
        stages.forEach((resource, stage) -> target.addProperty(resource.getResourceId(), stage.getStage()));
    }

    public static void deserializeStages(JsonObject source, Function<String, EconomyResource> resolver,
        BiConsumer<EconomyResource, ResourceStage> consumer, String ownerId)
    {
        for (String key : source.keySet())
        {
            EconomyResource resource = resolver.apply(key);
            if (resource == null) {
                LoggerProject.logWarning(CLASS_ID + "001", ownerId + " references unknown resource '" + key
                    + "'; the stage will be ignored");
                continue;
            }
            try {
                float raw = source.get(key).getAsFloat();
                int stage = Math.round(raw);
                if (raw != stage) {
                    LoggerProject.logWarning(CLASS_ID + "002", ownerId + " stage for '" + key
                        + "' must be a whole number, rounding " + raw + " to " + stage);
                }
                consumer.accept(resource, of(stage));
            } catch (Exception e) {
                LoggerProject.logError(CLASS_ID + "003", "Error parsing stage '" + key + "' for: " + ownerId
                    + ". " + e.getMessage());
            }
        }
    }


    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        return (obj instanceof ResourceStage other) && other.stage == stage;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(stage);
    }

    @Override
    public String toString() {
        return String.valueOf(stage);
    }
}
