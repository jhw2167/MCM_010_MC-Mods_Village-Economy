package com.holybuckets.villageecon.core.model;

import com.google.gson.JsonObject;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.VillageSpecialistJsonConfig;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.entity.MayorEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

public class Specialist {

    public static final String CLASS_ID = "034";
    public static final String PROFESSION_KEY = "profession";

    private static final String NBT_PROFESSION = "profession";
    private static final String NBT_UUID = "uuid";

    private final ResourceLocation profession;
    private final Map<EconomyResource, ResourceStage> stages;
    private final UUID uuid;


    public Specialist(ResourceLocation profession) {
        this(profession, new LinkedHashMap<>(), null);
    }

    private Specialist(ResourceLocation profession, Map<EconomyResource, ResourceStage> stages, @Nullable UUID uuid) {
        this.profession = profession;
        this.stages = stages;
        this.uuid = uuid;
    }


    public ResourceLocation getProfession() { return profession; }

    @Nullable
    public UUID getUuid() { return uuid; }

    public Map<EconomyResource, ResourceStage> getStages() {
        return Collections.unmodifiableMap(stages);
    }

    public ResourceStage getStage(EconomyResource resource) {
        return stages.getOrDefault(resource, ResourceStage.NONE);
    }

    public Specialist putStage(EconomyResource resource, ResourceStage stage) {
        if (resource == null || stage == null) return this;
        stages.put(resource, stage);
        return this;
    }

    public Specialist putStage(EconomyResource resource, int stage) {
        return putStage(resource, ResourceStage.of(stage));
    }

    public boolean matches(Entity entity) {
        if (!(entity instanceof Villager villager) || entity instanceof MayorEntity) return false;
        if (!villager.isAlive() || villager.isBaby()) return false;
        return profession.equals(professionOf(villager));
    }

    public Specialist forEntity(Entity entity) {
        return withUuid(entity.getUUID());
    }

    public Specialist withUuid(UUID uuid) {
        return new Specialist(profession, Collections.unmodifiableMap(stages), uuid);
    }

    @Nullable
    public static ResourceLocation professionOf(Entity entity) {
        if (!(entity instanceof Villager villager)) return null;
        return BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession());
    }


    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (uuid == null) return false;
        return (obj instanceof Specialist other) && uuid.equals(other.uuid);
    }

    @Override
    public int hashCode() {
        return (uuid == null) ? System.identityHashCode(this) : uuid.hashCode();
    }

    @Override
    public String toString() {
        return profession + "[" + uuid + "]";
    }


    public JsonObject serialize() {
        JsonObject obj = new JsonObject();
        obj.addProperty(PROFESSION_KEY, profession.toString());
        ResourceStage.serializeStages(stages, obj);
        return obj;
    }

    @Nullable
    public static Specialist deserialize(JsonObject obj, Function<String, EconomyResource> resolver)
    {
        String rawProfession = obj.has(PROFESSION_KEY) ? obj.get(PROFESSION_KEY).getAsString() : "";
        ResourceLocation profession = ResourceLocation.tryParse(rawProfession);
        if (rawProfession.isBlank() || profession == null) {
            LoggerProject.logError(CLASS_ID + "001", "Specialist entry has a missing or invalid '" + PROFESSION_KEY
                + "' property: '" + rawProfession + "', entry will be pruned");
            return null;
        }

        Specialist specialist = new Specialist(profession);
        JsonObject stageEntries = obj.deepCopy();
        stageEntries.remove(PROFESSION_KEY);
        ResourceStage.deserializeStages(stageEntries, resolver, specialist::putStage, "specialist: " + profession);
        return specialist;
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString(NBT_PROFESSION, profession.toString());
        if (uuid != null) tag.putUUID(NBT_UUID, uuid);
        return tag;
    }

    @Nullable
    public static Specialist deserializeNBT(CompoundTag tag)
    {
        if (tag == null || !tag.hasUUID(NBT_UUID)) return null;
        ResourceLocation profession = ResourceLocation.tryParse(tag.getString(NBT_PROFESSION));
        if (profession == null) return null;

        VillageSpecialistJsonConfig config = ModConfig.getInstance().getSpecialistConfig();
        Specialist template = (config != null) ? config.getSpecialist(profession) : null;
        if (template == null) return null;
        return template.withUuid(tag.getUUID(NBT_UUID));
    }
}
