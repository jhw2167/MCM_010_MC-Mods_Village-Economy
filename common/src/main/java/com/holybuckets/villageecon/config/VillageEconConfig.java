package com.holybuckets.villageecon.config;

import com.holybuckets.villageecon.Constants;
import net.blay09.mods.balm.api.config.reflection.Comment;
import net.blay09.mods.balm.api.config.reflection.Config;
import net.blay09.mods.balm.api.config.reflection.NestedType;

import java.util.List;


@Config(Constants.MOD_ID)
public class VillageEconConfig {

    //** DEFAULTS **//

    public static final String DEF_VILLAGE_ECONOMY_CONFIG_PATH = "config/HBVillageEconomyConfig.json";
    public static final String DEF_VILLAGE_SPECIALIST_CONFIG_PATH = "config/HBVillageEconomySpecialists.json";
    public static final int SPECIALIST_SCAN_RADIUS_CHUNKS = 5;
    public static final int INVESTMENT_PAYBACK_CYCLES = 2;
    public static final int INVESTMENT_HORIZON_CYCLES = 4;
    public static final float INVESTMENT_TIER_MULTIPLIER = 1.5f;
    public static final float INVESTMENT_BASE_RETURN = 0.25f;
    public static final float INVESTMENT_STOCKPILE_INTEREST_DISCOUNT = 0.05f;
    public static final int INVESTMENT_MIN_BID_HALF_CYCLES = 2;

    public static final int MAX_VILLAGE_LEVEL = 10;
    public static final float DEF_STARTING_RESERVE_CURRENCY = 100f;

    public static final float DEF_GROWTH_FACTOR = 2f;
    public static final float DEF_DEMAND_DAMPENING_FACTOR = 0.5f;
    public static final float DEF_GLOBAL_INTEREST_RATE = 1.1f;
    public static final int STAPLE_RESOURCE_START_LEVEL = 1;
    public static final int BASIC_RESOURCE_START_LEVEL = 4;
    public static final int INDUSTRIAL_RESOURCE_START_LEVEL = 6;
    public static final int LUXURY_RESOURCE_START_LEVEL = 8;
    public static final int ASSIGNED_LUXURY_RESOURCE_COUNT = 2;
    public static final int DEF_CYCLE_LENGTH_DAYS = 16;
    public static final float DEF_MARKUP = 1f;
    public static final int STARTING_VILLAGE_LEVEL = 2;
    public static final int DEF_START_PRODUCTION = 16;
    public static final float DEF_PRODUCTION_MULTIPLIER = 1f;
    public static final float DEF_CONSUMPTION_FRACTION = 1f;
    public static final float DEF_INTEREST_MODIFIER = 1f;
    public static final int DEF_WEIGHT = 10;
    public static final float DEF_AGREEABLENESS = 0.5f;
    public static final String DEF_CURRENCY_ITEM = "minecraft:emerald";
    public static final String DEF_GRAPH_MARKER_ITEM = "hbs_village_econ:dot";


    //** CONFIG FIELDS **//

    @Comment("devMode==true enables extra logging and debug commands for testing village economies")
    public boolean devMode = false;

    @Comment("File path to the .json file where the economy is configured: resources (staples, basics, industrials, luxuries), village personality modifiers and cycle modifiers")
    public String villageEconomyConfig = DEF_VILLAGE_ECONOMY_CONFIG_PATH;

    @Comment("File path to the .json file where village specialists are configured: each villager profession and the resource stages it adds to its village")
    public String villageEconomySpecialistConfig = DEF_VILLAGE_SPECIALIST_CONFIG_PATH;

    @Comment("Structures that will be treated as villages and assigned a VillageEconomy when loaded. Add any vanilla or modded structure id here to include it in the economy")
    @NestedType(String.class)
    public List<String> villageStructures = List.of(
        "minecraft:village_plains",
        "minecraft:village_desert",
        "minecraft:village_savanna",
        "minecraft:village_snowy",
        "minecraft:village_taiga"
    );

    @Comment("Names of structures from other mods which a Mayor will spawn at and will be considered a village. Use the full structure id, e.g. modid:structure_name")
    @NestedType(String.class)
    public List<String> customMayorSpawnStructures = List.of();

    public static class DefaultEconomyConfigs {

        @Comment("Default growthFactor: 2. Economic growth factor, scales the bonus reward granted to each village per cycle it meets its quota. At least 1, less than 10")
        public float growthFactor = DEF_GROWTH_FACTOR;

        @Comment("Default demandDampeningFactor: 2. Rate at which demand falls off as a village's needs are met. Higher values slow down village to village trades.")
        public float demandDampeningFactor = DEF_DEMAND_DAMPENING_FACTOR;

        @Comment("Default globalInterestRate: 1.1. Base daily interest rate applied to each village's reserve currency, before personality modifiers")
        public float globalInterestRate = DEF_GLOBAL_INTEREST_RATE;


        @Comment("Default markup: 1. Markup rate applied when a village sells goods to a player, before personality modifiers")
        public float markup = DEF_MARKUP;

        @Comment("Default cycleLengthDays: 16. Number of in-game days per economic cycle. Interest accrues daily; quotas, rewards and cycle modifiers are evaluated at each cycle end")
        public int cycleLengthDays = DEF_CYCLE_LENGTH_DAYS;


        @Comment("Default startingReserveCurrency: 100. Reserve currency granted to a village the moment its mayor is created, awarded in full at village level index 2 (village level 3). The amount is multiplied by growthFactor once for each level index above 2 and divided by growthFactor once for each level index below")
        public float startingReserveCurrency = DEF_STARTING_RESERVE_CURRENCY;
    }

    public DefaultEconomyConfigs defaultEconomyConfigs = new DefaultEconomyConfigs();

    public static class TradeConfigs {

        @Comment("N - number of most recent trades used in the volume-weighted moving average that sets each resource's market rate")
        public int marketRateTradeWindow = 16;

        @Comment("Small random chance (0 to 1) that a matched trade simply doesn't occur during haggling")
        public float tradeFallthroughChance = 0.05f;

        @Comment("Standard deviation of the normal distribution used to roll a village's agreeableness each trade tick, centered on its personality's agreeableness")
        public float agreeablenessStdDev = 0.15f;

        @Comment("Chunk radius per village level in which a buying village can reach sellers: radius = villageLevel * this value")
        public int buyRadiusPerLevelChunks = 32;

        @Comment("Item used as currency when a player trades resources with a village Mayor")
        public String currencyItem = DEF_CURRENCY_ITEM;

        @Comment("Maximum stack size accepted by the Mayor trade screen submission slot")
        public int mayorTradeSlotCapacity = 999;
    }

    public TradeConfigs tradeConfigs = new TradeConfigs();
}
