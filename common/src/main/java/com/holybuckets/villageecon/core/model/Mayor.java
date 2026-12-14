package com.holybuckets.villageecon.core.model;

import com.holybuckets.foundation.HBUtil.ChunkUtil;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.VillageEconConfig;
import com.holybuckets.villageecon.config.VillageEconomyJsonConfig;
import com.holybuckets.villageecon.config.VillageSpecialistConfig;
import com.holybuckets.villageecon.config.model.BiasModifier;
import com.holybuckets.villageecon.config.model.CycleModifier;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.config.model.EconomyResource.ResourceType;
import com.holybuckets.villageecon.config.model.ResourceStage;
import com.holybuckets.villageecon.config.model.VillagePersonality;
import com.holybuckets.villageecon.core.EconomyMath;
import com.holybuckets.villageecon.core.MarketState;
import com.holybuckets.villageecon.core.TradeEngine;
import com.holybuckets.villageecon.core.VillageManager;
import com.holybuckets.villageecon.core.VillageSpecialists;
import com.holybuckets.villageecon.core.trade.Bazaar;
import com.holybuckets.villageecon.core.trade.Post;
import com.holybuckets.villageecon.entity.MayorEntity;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.world.item.Item;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.*;

/**
    Mayor class handles all dynamic transactions for the village,
    the data is written to its compound tag

    The Mayor object is held in RAM by the VillageManager for the lifetime of the
    server, so a village keeps trading while its entity is unloaded. The entity is
    attached and detached as it loads; it persists this object to its compound tag.
**/
public class Mayor {

    public static final String CLASS_ID = "015";

    //Buffer below which a trade is not worth posting, in units of currency
    public static final float NEGLIGIBLE_DEMAND = 1f;

    private final ServerLevel level;
    private MayorEntity entity;
    private UUID villagerId;
    private boolean alive = true;
    private CompoundTag cachedNbt;

    private String villageChunkId;
    private int villageLevel;
    private String personalityId;
    private String biomeId;
    private List<String> luxuryResourceIds = new ArrayList<>();
    private static ModConfig modConfig;

    private VillagePersonality personalityModifier = VillageEconomyChunk.NEUTRAL;
    private VillagePersonality biomeModifier = VillageEconomyChunk.NEUTRAL;

    //Dynamic economy state
    private final ResourceLedger staticLedger = new ResourceLedger();
    private final ResourceLedger theoLedger = new ResourceLedger();
    private CycleModifier currentCycleModifier;
    private final Map<EconomyResource, Float> demand = new LinkedHashMap<>();
    private final Map<UUID, Specialist> specialists = new HashMap<>();
    private final Set<EconomyResource> tradedResources = new HashSet<>();
    private final BiasModifier biasModifier = new BiasModifier();
    private transient int interactingPlayers = 0;

    //simulation variables
    Object2IntOpenHashMap[] adjustedProduction;

    public static String DUMMY_ID = new ChunkPos(Integer.MAX_VALUE, Integer.MAX_VALUE).toString();
    public static Mayor dummyMayor(ServerLevel level) {
        Mayor mayor = new Mayor(level);
        mayor.villageChunkId = DUMMY_ID;
        mayor.villageLevel = 1;
        mayor.personalityModifier = VillageEconomyChunk.NEUTRAL;
        mayor.biomeModifier = VillageEconomyChunk.NEUTRAL;
        return mayor;
    }

    //** Constructors **//
    private Mayor(ServerLevel level) {
        this.level = level;
    }

    public Mayor(ServerLevel level, CompoundTag tag) {
        this(level);
        deserializeNBT(tag);
        this.hydrateTradedResources();
        if (tag != null && !tag.isEmpty()) this.cachedNbt = tag.copy();
    }

    public Mayor(ServerLevel level, VillageEconomyChunk village) {
        this(level, (CompoundTag) null);
        this.villageChunkId = village.getId();
        this.villageLevel = village.getVillageLevel();
        this.personalityId = village.getPersonalityModifier().getId();
        this.biomeId = village.getBiomeModifier().getId();
        this.luxuryResourceIds = new ArrayList<>(village.getLuxuryResourceIds());
        setModifiers();

        modConfig = ModConfig.getInstance();
        float startingReserve = modConfig.getStartingReserveCurrency(villageLevel);
        this.staticLedger.setCurrency(startingReserve);
        this.theoLedger.setCurrency(startingReserve);

        this.addStartingResources();
        this.cachedNbt = serializeNBT();
    }


    @Nullable
    private static VillageEconomyJsonConfig config() {
        ModConfig c = ModConfig.getInstance();
        return (c != null) ? c.getEconomyConfig() : null;
    }

    private static final CycleModifier NO_CYCLE_MODIFIER = new CycleModifier(CycleModifier.NONE_ID);
    public CycleModifier cycleModifier() {
        if (currentCycleModifier != null) return currentCycleModifier;
        VillageEconomyJsonConfig c = config();
        if (c != null) {
            CycleModifier m = c.getCycleModifier(CycleModifier.NONE_ID);
            if (m != null) return this.currentCycleModifier = m;
        }
        return NO_CYCLE_MODIFIER;
    }

    private void setModifiers() {
        VillageEconomyJsonConfig c = config();
        if (c == null) return;

        VillagePersonality p = c.getPersonality(personalityId);
        this.personalityModifier = (p != null) ? p : VillageEconomyChunk.NEUTRAL;

        VillagePersonality b = c.getPersonality(biomeId);
        this.biomeModifier = (b != null) ? b : VillageEconomyChunk.NEUTRAL;
    }


    //** Getters / Setters **//

    public MayorEntity getEntity() { return entity; }


    public boolean isEntityLoaded() { return entity != null && entity.isAlive(); }

    public void attachEntity(MayorEntity entity) {
        this.entity = entity;
        this.villagerId = (entity != null) ? entity.getUUID() : this.villagerId;
        this.alive = true;
    }

    public void setDead() {
        this.alive = false;
        this.entity = null;
    }

    public String getName() {
        VillageEconomyChunk village = getVillage();
        if (village != null) return village.getName();
        return (villageChunkId != null) ? villageChunkId : "";
    }

    public String getVillageChunkId() { return villageChunkId; }

    public void setVillageChunkId(String villageChunkId) { this.villageChunkId = villageChunkId; }

    public int getVillageLevel() { return villageLevel; }

    public ResourceLedger getStaticLedger() { return staticLedger; }

    public ResourceLedger getTheoLedger() { return theoLedger; }

    public Map<EconomyResource, Float> getDemand() { return demand; }

    public BiasModifier getBiasModifier() { return biasModifier; }

    public int getAvailable(EconomyResource resource) {
        return staticLedger.get(resource);
    }

    //** Player interaction lock **//

    public void beginInteraction() { this.interactingPlayers++; }

    public void endInteraction() { this.interactingPlayers = Math.max(0, this.interactingPlayers - 1); }

    //detects when a player is interacting with a mayor
    public boolean isBusy() { return this.interactingPlayers > 0; }

    public int getQuota(EconomyResource resource) {
        return EconomyMath.quota(villageLevel, resource);
    }

    public int getTradeDiff(EconomyResource resource) {
        if (resource == null) return 0;
        return theoLedger.get(resource) - staticLedger.get(resource);
    }

    public float currencyDiff() {
        return theoLedger.getCurrency() - staticLedger.getCurrency();
    }

    @Nullable
    public ServerLevel getLevel() {
        return level;
    }

    @Nullable
    public ChunkPos getChunkPos() {
        if (villageChunkId == null) return null;
        return ChunkUtil.getChunkPos(villageChunkId);
    }

    public int getBuyRadius() {
        int perLevel = ModConfig.getBalmConfig().tradeConfigs.buyRadiusPerLevelChunks;
        return Math.max(1, villageLevel) * perLevel;
    }

    @Nullable
    public VillageEconomyChunk getVillage() {
        ChunkPos pos = getChunkPos();
        if (pos == null) return null;
        VillageManager manager = VillageManager.get(getLevel());
        return (manager != null) ? manager.getVillage(pos) : null;
    }

    public List<EconomyResource> getActiveResources()
    {
        VillageEconomyJsonConfig cfg = config();
        if (cfg == null) return new ArrayList<>();

        ModConfig c = ModConfig.getInstance();
        List<EconomyResource> active = new ArrayList<>(c.getResources(ResourceType.STAPLE));

        if (villageLevel >= ModConfig.getDefaults().basicResourceStartLevel)
            active.addAll(c.getResources(ResourceType.BASIC));

        if (villageLevel >= ModConfig.getDefaults().luxuryResourceStartLevel) {
            for (String luxuryId : luxuryResourceIds) {
                EconomyResource luxury = c.getResource(luxuryId);
                if (luxury != null) active.add(luxury);
            }
        }
        return active;
    }

    public float getTotalCurrency() {
        return staticLedger.getCurrency();
    }

    public Set<EconomyResource> getTradedResources() {
        return tradedResources;
    }


    //** Modifiers **//

    public float favoribility(EconomyResource resource) {
        ResourceStage stage = personalityModifier.getDemandStage(resource)
            .add(biomeModifier.getDemandStage(resource))
            .add(cycleModifier().getDemandStage(resource));
        return Math.max(0f, Math.min(2f, stage.getModifier()));
    }

    public ResourceStage production(EconomyResource resource) {
        return personalityModifier.getProductionStage(resource)
            .add(biomeModifier.getProductionStage(resource))
            .add(cycleModifier().getProductionStage(resource))
            .add(VillageSpecialists.calculateBonus(resource, getSpecialistTypes()));
    }

    public int productionPerCycle(EconomyResource resource) {
        return Math.round(resource.productionAt(villageLevel) * production(resource).getModifier());
    }

    public float interestRate() {
        return personalityModifier.getInterestModifier();
    }

    public float playerPrice(EconomyResource resource) {
        return MarketState.marketRate(resource) * personalityModifier.getMarkup();
    }


    public Map<UUID, Specialist> getSpecialists() {
        return Collections.unmodifiableMap(specialists);
    }

    public Set<Specialist> getSpecialistTypes() {
        return new HashSet<>(specialists.values());
    }

    public void clearSpecialists() {
        specialists.clear();
    }

    public boolean addSpecialist(Entity entity) {
        Specialist specialist = Specialist.of(entity);
        if (specialist == null) return false;
        specialists.put(entity.getUUID(), specialist);
        return true;
    }


    public static String printLedger(ResourceLedger ledger)
    {
        if (ledger == null) return System.lineSeparator() + "    <no ledger>";

        StringBuilder sb = new StringBuilder();
        Map<String, Integer> resources = ledger.getResources();

        if (resources.isEmpty()) {
            sb.append("No Resources");
        } else {
            for (Map.Entry<String, Integer> entry : resources.entrySet())
                sb.append(entry.getKey() + ": " + entry.getValue() + ", ");
        }
        sb.append("\nCurrency: " + String.format("%.2f", ledger.getCurrency()));
        return sb.toString();
    }


    //** PROCESSES **//

    /**
     * Determine demand based on ledger
     */
    public void tickProcess() {
        recalculateDemand();
        submitTrades();
    }

    //Calculates marginal demand for each resource
    private void recalculateDemand()
    {
        demand.clear();
        for (EconomyResource resource : getActiveResources())
        {
            int supply = theoLedger.get(resource);
            float q = EconomyMath.quotaFraction(villageLevel, supply, resource);
            float b = favoribility(resource);

            //this village's current demand for one more unit of resource j
            int overSupply = Math.max(0, supply - EconomyMath.quota(villageLevel, resource));
            float d = EconomyMath.margDemBuy(villageLevel, 1, interestRate(),
            q, b, resource, overSupply);
            float sell = EconomyMath.margDemSale(villageLevel, 1, interestRate(),
             q, b, resource, overSupply);
            float tradeDemand = d;
            if(sell >= 0 && sell > d) tradeDemand = -sell;

            //apply bias modifier
            float bias = biasModifier.getBias(resource);
            tradeDemand *= (bias>0f) ? bias : -bias;
            demand.put(resource, tradeDemand);
        }
    }


    private void submitTrades()
    {
        ServerLevel level = getLevel();
        if (level == null) return;

        //A player is mid-transaction; posting now would commit stock they can already see
        if (isBusy()) return;

        for (EconomyResource resource : getActiveResources())
        {
            Item item = resource.getItem();
            if (item == null) continue;

            float d = demand.getOrDefault(resource, 0f);
            if (Math.abs(d) < NEGLIGIBLE_DEMAND) continue;

            float D = MarketState.marketRate(resource);
            float m = Math.abs(d);
            float dReserve = calcDemandReserve(m, tryAgreeableness());

            int quantity = 1;

            if (d > 0)
            {
                float reserveBuy = Math.max(0f, D + m - dReserve);
                Post post = new Post(this, d, quantity, reserveBuy, theoLedger);
                Bazaar.buyOffer(level, item, post);
            }
            else
            {
                if (theoLedger.get(resource) < quantity) continue;
                float reserveSell = Math.max(0f, D - m + dReserve);
                Post post = new Post(this, d, quantity, reserveSell, theoLedger);
                Bazaar.sellOffer(level, item, post);
            }
        }
    }

    private float tryAgreeableness() {
        double gaussian = VillageManager.RANDOM.nextGaussian();
        double sigma = ModConfig.getBalmConfig().tradeConfigs.agreeablenessStdDev;
        double rolled = gaussian*sigma + personalityModifier.getAgreeableness();
        return (float) Math.max(0d, Math.min(1d, rolled));
    }

    private float calcDemandReserve(float m, float a) {
        double mean = m * (1.5d - a);
        double vari = m / 6d;
        double rolled = VillageManager.RANDOM.nextGaussian() * vari + mean;
        return (float) Math.max(0d, rolled);
    }

    //Village receives pro-rated portion of cyclic resource amounts each day
    public void dailyProcess()
    {
        for (EconomyResource resource : getActiveResources()) {
            int produced = productionPerCycle(resource);
            int proRated = Math.round(produced / (float) ModConfig.getDefaults().cycleLengthDays);
            theoLedger.add(resource, proRated);
            staticLedger.add(resource, proRated);
        }

        int cycleLength = Math.max(1, ModConfig.getDefaults().cycleLengthDays);
        float dailyRate = (interestRate()-1)*theoLedger.getCurrency() / cycleLength;
        theoLedger.addCurrency(dailyRate);
        //serialize
        syncLedgers(entity);

        LoggerProject.logInfo("015005", getName() + printLedger(staticLedger) );
        LoggerProject.logInfo("015006", getName() + printLedger(theoLedger) );
    }

    /**
     * Each cycle we reconcile the static ledger with the theorhetical ledger which
     * processed all potential trades.
     * - If theoLedger > staticLedger, we schedule incoming trades
     * - If theoLedger < staticLedger, we schedule outgoing trades
     *
     * - reward the village for meeting quotas, and level up if all quotas are met
     * - draw next cycle modifier
     * - Add the next cycle's production to the theoLedger so it can work on trading new resources
     * in the market
     *
     * //runCycle, cycle
     */
    public void cycleProcess()
    {
        //0. Consume this level's share of production before reconciling
        for (EconomyResource resource : getActiveResources()) {
            int consumed = Math.round(resource.consumptionAt(villageLevel));
            if (consumed <= 0) continue;

            staticLedger.remove(resource, consumed);
            theoLedger.remove(resource, consumed);
        }

        //1. Reconcile ledgers and schedule trades
        Map<String, Integer> diff = theoLedger.diff(staticLedger);
        for (Map.Entry<String, Integer> entry : diff.entrySet()) {
            if (entry.getValue() > 0)
                TradeEngine.incomingTrade(this, entry.getKey(), entry.getValue(), staticLedger);
            else if (entry.getValue() < 0)
                TradeEngine.outgoingTrade(this, entry.getKey(), -entry.getValue(), staticLedger);
        }
        //sync the currency
        staticLedger.setCurrency(theoLedger.getCurrency());

        //2. Grant quota rewards: floored quota fractions only
        boolean metQ = true;
        int quotasFailed=0; //counts any resources at 0 or lower
        for (EconomyResource resource : getActiveResources())
        {
            float q = EconomyMath.quotaFraction(villageLevel, staticLedger.get(resource), resource);
            if (q < 1f) { metQ = false; quotasFailed++; }
            if(q<=0f) quotasFailed++;
        }

        //3. Grant growth reward or penalty
        float reward = EconomyMath.growthRewardPerResource();
        if(metQ) {
            staticLedger.addCurrency(EconomyMath.drawFromPool(reward * tradedResources.size()));
        } else if(quotasFailed>0) {
            float penalty = -reward*quotasFailed;
            if(penalty > staticLedger.getCurrency())
            {
                if(villageLevel > 1) {
                    villageLevel--;
                    VillageEconomyChunk village = getVillage();
                    if (village != null) village.setVillageLevel(villageLevel);
                }
                String msg = String.format("Village %s cannot afford quota penalty of %.2f, village level reduced to %d",
                    villageChunkId, penalty, villageLevel);
                LoggerProject.logWarning(CLASS_ID + "002", msg);
                staticLedger.addCurrency(EconomyMath.drawFromPool(reward));

            } else {
                staticLedger.addCurrency(penalty);
                EconomyMath.addToPool(-penalty);
            }

        }

        //4. Process level ups
        if (metQ && villageLevel < VillageEconConfig.MAX_VILLAGE_LEVEL)
        {
            for (EconomyResource resource : getActiveResources()){
                float q = EconomyMath.quotaFraction(villageLevel, staticLedger.get(resource), resource);
                staticLedger.remove(resource, (int) q);
            }


            villageLevel++;
            VillageEconomyChunk village = getVillage();
            if (village != null) village.setVillageLevel(villageLevel);
            LoggerProject.logInfo(CLASS_ID + "001", "Village " + villageChunkId + " leveled up to " + villageLevel);
            EconomyMath.snapshotGrowthPool();
        }


        //4. Rectify the theoLedger to the (post-trade) static ledger for the new cycle
        theoLedger.clear();
        theoLedger.deserializeNBT(staticLedger.serializeNBT());

        //5. Draw the cycle modifier for the next cycle
        this.currentCycleModifier = pickCycleModifier();

        //6. Refresh the snapshot source so the daily push captures this cycle's changes
        cachedNbt = serializeNBT();

        LoggerProject.logInfo("015005", getName() + printLedger(staticLedger));
        LoggerProject.logInfo("015006", getName() + printLedger(theoLedger));
    }

    private void hydrateTradedResources() {
        for (EconomyResource resource : getActiveResources()) {
            if (resource.productionAt(villageLevel) > 0) tradedResources.add(resource);
        }
    }

    private void addStartingResources() {
        for (EconomyResource resource : getActiveResources()) {
            int produced = resource.productionAt(villageLevel);
            if(produced <=0) continue;
            theoLedger.add(resource, produced);
            staticLedger.add(resource, produced);
            tradedResources.add(resource);
        }
        //snapshot growthpool on startup
        EconomyMath.snapshotGrowthPool();
    }

    private CycleModifier pickCycleModifier()
    {
        var pool = ModConfig.getInstance().getCycleModifiers();
        int totalWeight = pool.stream().mapToInt(CycleModifier::getWeight).sum();
        if (totalWeight <= 0) return cycleModifier();

        int roll = VillageManager.RANDOM.nextInt(totalWeight);
        for (CycleModifier modifier : pool) {
            roll -= modifier.getWeight();
            if (roll < 0) return modifier;
        }
        return cycleModifier();
    }

    private void assessInvestments() {
        
    }


    //** Static
    public static Mayor getMayor(Level level, String villageChunkId) {
        return  getMayor(level, ChunkUtil.getChunkPos(villageChunkId));
    }

    public static Mayor getMayor(Level level, ChunkPos chunkPos) {
        VillageManager manager = VillageManager.get(level);
        if (manager == null) return null;
        return manager.getMayor(chunkPos);
    }

    //** Serialization **//

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        if (villageChunkId != null) tag.putString("villageChunkId", villageChunkId);
        tag.putBoolean("alive", alive);
        tag.putInt("villageLevel", villageLevel);
        if (personalityId != null) tag.putString("personalityModifier", personalityId);
        if (biomeId != null) tag.putString("biomeModifier", biomeId);
        tag.putString("luxuryResources", String.join(",", luxuryResourceIds));
        tag.put("staticLedger", staticLedger.serializeNBT());
        tag.put("theoLedger", theoLedger.serializeNBT());
        tag.putString("currentCycleModifier", cycleModifier().getId());

        CompoundTag specialistTag = new CompoundTag();
        specialists.forEach((uuid, specialist) -> specialistTag.putString(uuid.toString(), specialist.getProfession().toString()));
        tag.put("specialists", specialistTag);
        return tag;
    }

    public void deserializeNBT(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) return;

        if (tag.contains("villageChunkId")) this.villageChunkId = tag.getString("villageChunkId");
        if (tag.contains("alive")) this.alive = tag.getBoolean("alive");
        this.villageLevel = tag.getInt("villageLevel");
        this.personalityId = tag.getString("personalityModifier");
        this.biomeId = tag.getString("biomeModifier");

        this.luxuryResourceIds = new ArrayList<>();
        String luxuries = tag.getString("luxuryResources");
        if (!luxuries.isBlank()) {
            for (String luxuryId : luxuries.split(","))
                luxuryResourceIds.add(luxuryId.trim());
        }

        setModifiers();

        staticLedger.deserializeNBT(tag.getCompound("staticLedger"));
        theoLedger.deserializeNBT(tag.getCompound("theoLedger"));

        if (tag.contains("currentCycleModifier")) {
            VillageEconomyJsonConfig cfg = config();
            CycleModifier modifier = (cfg != null) ? cfg.getCycleModifier(tag.getString("currentCycleModifier")) : null;
            if (modifier != null) this.currentCycleModifier = modifier;
        }

        specialists.clear();
        VillageSpecialistConfig specialistConfig = ModConfig.getInstance().getSpecialistConfig();
        CompoundTag specialistTag = tag.getCompound("specialists");
        for (String key : specialistTag.getAllKeys()) {
            Specialist specialist = (specialistConfig != null)
                ? specialistConfig.getSpecialist(ResourceLocation.tryParse(specialistTag.getString(key))) : null;
            if (specialist == null) continue;
            try {
                specialists.put(UUID.fromString(key), specialist);
            } catch (IllegalArgumentException e) {
                LoggerProject.logWarning(CLASS_ID + "003", "Invalid specialist uuid '" + key + "' on mayor " + villageChunkId);
            }
        }
    }


    public void syncStaticLedger(MayorEntity mayorEntity) {
        if (mayorEntity == null) return;
        if (cachedNbt == null) cachedNbt = serializeNBT();

        cachedNbt.put("staticLedger", staticLedger.serializeNBT());
        mayorEntity.setPendingMayorData(cachedNbt);
    }

    public void syncLedgers(MayorEntity mayorEntity) {
        cachedNbt=serializeNBT();
        if (mayorEntity == null) return;
        mayorEntity.setPendingMayorData(cachedNbt);
    }


    //** FUTURE CYCLE FORCECASTS **//

    public void initSimulation(int cycles) {
        adjustedProduction = new Object2IntOpenHashMap[cycles];
        for (int i = 0; i < cycles; i++) {
            var map = new Object2IntOpenHashMap<>();
            map.put(EconomyResource.CURRENCY, 0);
            for(EconomyResource r : getTradedResources())
                map.put(r, 0);
            adjustedProduction[i] = map;
        }
    }

    public void adjustSimulation(EconomyResource resource, int cycle, int adjustment, int tradeDelta ) {
        int curr = adjustedProduction[cycle].get(EconomyResource.CURRENCY);
        adjustedProduction[cycle].put(EconomyResource.CURRENCY, curr + tradeDelta);
        adjustedProduction[cycle].put(resource, adjustment);
    }

    public int forecastReserve() {
        float rate = interestRate();
        float principal = theoLedger.getCurrency();
        int cycles = adjustedProduction.length;
        for (int i = 0; i < cycles; i++) {
            int adj = adjustedProduction[i].getInt(EconomyResource.CURRENCY);
            principal = (principal+adj)*rate;
        }
        return Math.round(principal);
    }

    public int forecastResourceWorth(EconomyResource r) {
        int current = theoLedger.get(r);
        float price = MarketState.marketRate(r);
        float total = current * price;
        int cycles = adjustedProduction.length;

        for (int i = 0; i < cycles; i++) {
            int produced = productionPerCycle(r);
            int consumed = Math.round(r.consumptionAt(villageLevel));
            int traded = adjustedProduction[i].getInt(r);
            current += produced - consumed + traded;
        }
        total += current * price;
        return Math.round(total);
    }


    public int forecastResourceBonus(EconomyResource r) {
        int current = theoLedger.get(r);
        int cycles = adjustedProduction.length;

        for (int i = 0; i < cycles; i++) {
            int produced = productionPerCycle(r);
            int consumed = Math.round(r.consumptionAt(villageLevel));
            int traded = adjustedProduction[i].getInt(r);
            current += produced - consumed + traded;
        }

        int prize = Math.round(EconomyMath.growthRewardPerResource());
        if(current<=0) return -prize;
        return EconomyMath.quotaFraction(villageLevel, current, r) >= 1f ? prize : 0;
    }


}
