package com.holybuckets.villageecon.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.holybuckets.foundation.GeneralConfig;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.HBUtil.ChunkUtil;
import com.holybuckets.foundation.HBUtil.LevelUtil;
import com.holybuckets.foundation.datastore.DataStore;
import com.holybuckets.foundation.datastore.WorldSaveData;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.DatastoreSaveEvent;
import com.holybuckets.foundation.event.custom.ServerTickEvent;
import com.holybuckets.foundation.event.custom.StructureLoadedEvent;
import com.holybuckets.foundation.event.custom.TickType;
import com.holybuckets.foundation.model.ManagedChunkUtility;
import com.holybuckets.foundation.structure.StructureInfo;
import com.holybuckets.villageecon.Constants;
import com.holybuckets.villageecon.LoggerProject;
import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.VillageSpecialistConfig;
import com.holybuckets.villageecon.config.model.EconomyResource;
import com.holybuckets.villageecon.core.model.ActiveSpecialist;
import com.holybuckets.villageecon.core.model.Mayor;
import com.holybuckets.villageecon.core.model.Specialist;
import com.holybuckets.villageecon.core.model.VillageEconomyChunk;
import com.holybuckets.villageecon.core.trade.Bazaar;
import com.holybuckets.villageecon.core.trade.Market;
import com.holybuckets.villageecon.core.trade.TransactionLog;
import com.holybuckets.villageecon.menu.MayorTradeMenu;
import com.holybuckets.villageecon.menu.MayorTradeOffer;
import com.holybuckets.villageecon.networking.LedgerSalesSync;
import com.holybuckets.villageecon.entity.MayorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.blay09.mods.balm.api.event.ChunkLoadingEvent;
import net.blay09.mods.balm.api.event.EventPriority;
import net.blay09.mods.balm.api.event.LevelLoadingEvent;
import net.blay09.mods.balm.api.event.server.ServerStartingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manager class for all virtual villages, tethered to overworld for now
 * VillageManager has access to all VillageChunks and Mayors
 *
 * Mayors are virtual instance which process daily trades,
 * chunks are only used for initializing and saving static data too like village level.
 *
 * Mayors save their data to MayorEntities.
 */
public class VillageManager {

    public static final String CLASS_ID = "012";

    private static final String KEY_DAY_OF_CYCLE = "dayOfCycle";
    private static final String KEY_CYCLE_INDEX = "cycleIndex";
    private static final String KEY_MAYORS_TO_RELOAD = "mayorsToReload";
    private static final String KEY_VILLAGE_CHUNKS = "villageChunks";
    private static final String KEY_MARKET_RATES = "marketRates";
    private static final String KEY_PENDING_SPECIALIST_LOADS = "pendingSpecialistLoads";

    /** Times a restored rate is re-applied, so it fully saturates the moving average **/
    private static final int MARKET_RATE_SEED_SAMPLES = 20;

    //** STATICS
    /** One manager instance per level **/
    static final Map<LevelAccessor, VillageManager> MANAGERS = new HashMap<>();

    static ModConfig MOD_CONFIG;
    static GeneralConfig GENERAL_CONFIG;
    public static Random RANDOM;
    public static Mayor INDEPENDENT_MAYOR;

    //** VARIABLES
    private final ServerLevel level;
    private final Map<ChunkPos, VillageEconomyChunk> villages;
    private final ManagedChunkUtility chunkUtil;

    private final Map<ChunkPos, Mayor> mayors;
    private final Set<ChunkPos> villagesWithDeadOrLostMayors;
    private final Map<MayorEntity, BlockPos> mayorEntities;
    private final Set<ChunkPos> persistedMayorChunkpos;

    /** resourceId to market rate, read at load and applied once the Bazaar exists **/
    private final Map<String, Float> persistedMarketRates = new LinkedHashMap<>();
    private final Map<ChunkPos, List<ActiveSpecialist>> persistedPendingSpecialists = new LinkedHashMap<>();

    private boolean initialSyncDone;
    private int syncIndex;

    //FLAG - is this the best way to do this?
    private static final int REPLAY_GRACE_ATTEMPTS = 5;
    private boolean transactionsReplayed;
    private int replayAttempts;

    private int dayOfCycle;
    private long cycleIndex;

    //** CONSTRUCTORS
    private VillageManager(ServerLevel level) {
        this.level = level;
        this.villages = new HashMap<>();
        this.mayors = new HashMap<>();
        this.mayorEntities = new HashMap<>();
        this.villagesWithDeadOrLostMayors = new LinkedHashSet<>();
        this.persistedMayorChunkpos = new LinkedHashSet<>();
        this.chunkUtil = ManagedChunkUtility.getInstance(level);
        this.dayOfCycle = 0;
        this.cycleIndex = 0;
        MANAGERS.put(level, this);
        LoggerProject.logInit("012000", VillageManager.class.getName());
    }


    //** GETTERS **//

    @Nullable
    public static VillageManager get(LevelAccessor level) {
        if (level == null) return null;
        return MANAGERS.get(level);
    }

    @Nullable
    public static VillageManager getInstance() {
        if (GENERAL_CONFIG == null) return null;
        return MANAGERS.get(GENERAL_CONFIG.OVERWORLD);
    }

    private static Set<Entity.RemovalReason> DEATHS = Set.of(
        Entity.RemovalReason.DISCARDED,
        Entity.RemovalReason.KILLED
    );
    public static void mayorEntityRemoved(Level level, String villageChunkId, Entity.RemovalReason reason, MayorEntity mayorEntity)
    {
        if(!DEATHS.contains(reason)) return;
        if (level == null || villageChunkId == null) return;
        VillageManager manager = get(level);
        if (manager == null) return;

        ChunkPos pos = ChunkUtil.getChunkPos(villageChunkId);
        Mayor mayor = manager.mayors.get(pos);
        if (mayor != null && mayor.getEntity()==mayorEntity) {
            mayor.setDead();
            manager.villagesWithDeadOrLostMayors.add(pos);
        }
    }

    public ServerLevel getLevel() {
        return level;
    }

    public Map<ChunkPos, VillageEconomyChunk> getVillages() {
        return Collections.unmodifiableMap(villages);
    }

    @Nullable
    public VillageEconomyChunk getVillage(ChunkPos pos) {
        return villages.get(pos);
    }

    public int getVillageCount() {
        return villages.size();
    }

    public int getDayOfCycle() {
        return dayOfCycle;
    }

    public long getCycleIndex() {
        return cycleIndex;
    }

    public Set<ChunkPos> getVillagesWithDeadOrLostMayors() {
        return Collections.unmodifiableSet(villagesWithDeadOrLostMayors);
    }

    public Map<ChunkPos, Mayor> getMayors() {
        return mayors;
    }

    public List<Mayor> getMayorList() {
        return new ArrayList<>(mayors.values());
    }

    @Nullable
    public Mayor getMayor(String villageChunkId) {
        ChunkPos pos = ChunkUtil.getChunkPos(villageChunkId);
        return getMayor(pos);
    }

    public Set<EconomyResource> getAllTradedResources() {
        Set<EconomyResource> allResources = new HashSet<>();
        for(Mayor mayor : mayors.values()) {
            allResources.addAll(mayor.getTradedResources());
        }
        return allResources;
    }

    public int countTradedResources() {
        int sum = 0;
        for(Mayor mayor : mayors.values()) {
            sum += mayor.getTradedResources().size();
        }
        return sum;
    }

    @Nullable
    public Mayor getMayor(ChunkPos pos) {
        return mayors.get(pos);
    }

    public static void addVillage(ServerLevel level, VillageEconomyChunk village) {
        VillageManager manager = get(level);
        if (manager == null || village == null) return;
        manager.villages.put(village.getChunkPos(), village);
    }


    //** MAYOR LIFECYCLE **//

    public void resolveMayorEntity(@NotNull String villageChunkId, @Nullable CompoundTag tag, MayorEntity entity)
    {
        ChunkPos pos = ChunkUtil.getChunkPos(villageChunkId);
        Mayor existing = mayors.get(pos);
        persistedMayorChunkpos.remove(pos);
        if (existing != null) {
            existing.attachEntity(entity);
            claimPendingSpecialists(existing, pos);
            return;
        }

        Mayor mayor = new Mayor(level, tag);
        mayor.setVillageChunkId(villageChunkId);
        mayor.attachEntity(entity);
        claimPendingSpecialists(mayor, pos);
        mayor.syncLedgers(entity);
        mayors.put(pos, mayor);
    }

    public void registerMayor(Mayor mayor) {
        if (mayor == null || mayor.getChunkPos() == null) return;
        mayors.put(mayor.getChunkPos(), mayor);
        villagesWithDeadOrLostMayors.remove(mayor.getChunkPos());
        claimPendingSpecialists(mayor, mayor.getChunkPos());
    }

    private void claimPendingSpecialists(Mayor mayor, ChunkPos pos)
    {
        List<ActiveSpecialist> pending = persistedPendingSpecialists.remove(pos);
        if (pending == null) return;
        for (ActiveSpecialist specialist : pending)
            mayor.enqueueSpecialist(specialist);
    }

    public static void markMayorDead(ServerLevel level, ChunkPos pos) {
        VillageManager manager = get(level);
        if (manager == null || pos == null) return;

        Mayor mayor = manager.mayors.get(pos);
        if (mayor != null) mayor.setDead();
        manager.villagesWithDeadOrLostMayors.add(pos);
    }

    public boolean needsMayor(ChunkPos pos) {
        return villagesWithDeadOrLostMayors.contains(pos);
    }


    private void handleChunkLoad(ChunkLoadingEvent.Load event)
    {
        ChunkPos pos = event.getChunkPos();
        if (!villagesWithDeadOrLostMayors.contains(pos)) return;
        respawnMayor(pos);
    }

    private void respawnMayor(ChunkPos pos)
    {
        VillageEconomyChunk village = villages.get(pos);
        if (village == null) return;

        village.createMayor();
        villagesWithDeadOrLostMayors.remove(pos);
        LoggerProject.logInfo("012004", "Respawned mayor for village " + village.getId());
    }


    //** CORE

    /**
     * Checks structure loads for villages and assigns a mayor
     */
    private void handleStructureLoaded(StructureLoadedEvent event)
    {
        StructureInfo info = event.getStructureInfo();
        if (info == null || info.getOrigin() == null) return;
        if (!MOD_CONFIG.isMayorSpawnStructure(info.getStructureLocation())) return;

        ChunkPos pos = new ChunkPos(info.getOrigin());
        if (villages.containsKey(pos) || mayors.containsKey(pos)) return;

        if (event.isFirstTimeLoaded())
        {
            VillageEconomyChunk village = new VillageEconomyChunk(level, info);
            villages.put(pos, village);
            village.createMayor();
            LoggerProject.logInfo("012001", "New village economy registered at " + pos
                + " for structure " + info.getStructureLocation());
        }
        //else: existing villages are restored from chunk NBT via VillageEconomy::resolveSubData
    }

    private void tickProcess()
    {
        if (!initialSyncDone) {
            syncVillageChunks();
            initialSyncDone = true;
        }

        if(mayors.isEmpty()) return;
        attemptTransactionReplay();
        simulationProcess();

        //calculate demand for all villages, proccess trades by flushing markets
        for (Mayor mayor : mayors.values()) {
            mayor.tickProcess();
        }
        Bazaar bazaar = Bazaar.get(level);
        if (bazaar != null) bazaar.flushMarkets();

        syncOpenTradeScreens(bazaar);
    }





    private void syncOpenTradeScreens(Bazaar bazaar)
    {
        if (bazaar == null) return;

        for (ServerPlayer player : level.players())
        {
            if (!(player.containerMenu instanceof MayorTradeMenu menu)) continue;

            MayorTradeOffer offer = menu.getSelected();
            if (offer == null || offer.getItem() == null) continue;

            Market market = bazaar.getMarket(offer.getItem());
            if (market == null) continue;

            LedgerSalesSync message = new LedgerSalesSync(
                offer.getResourceId(), market.rate(), market.getRecentSalePricesRounded(), market.getRecentSaleQuantities());
            HBUtil.NetworkUtil.serverSendToPlayer(player, message);
        }
    }

    /**
     * Replays journal from the previous day, since each day the mayor's transactions are synced
     * with the entitity's theo ledger.
     */
    private void attemptTransactionReplay()
    {
        if (transactionsReplayed) return;

        TransactionLog log = TransactionLog.get(level);
        if (log == null) { transactionsReplayed = true; return; }

        boolean allResolved = mayors.keySet().containsAll(persistedMayorChunkpos);
        replayAttempts++;

        if (!allResolved && replayAttempts < REPLAY_GRACE_ATTEMPTS) return;
        
        log.replay(this);
        transactionsReplayed = true;
        EconomyMath.snapshotGrowthPool();
    }


    private void snapshotLedgersToEntities()
    {
        for (Mayor mayor : mayors.values()) {
            MayorEntity entity = mayor.getEntity();
            if (entity != null) mayor.syncLedgers(entity);
        }
    }


    //Daily process involves reconciling the ledgers for each village
    public void dailyProcess()
    {
        for (Mayor mayor : mayors.values()) {
            VillageSpecialists.sweep(mayor);
            mayor.dailyProcess();
        }

        Bazaar bazaar = Bazaar.get(level);
        if (bazaar != null) bazaar.clearDummyTrades();

        dayOfCycle++;
        int cycleLength = ModConfig.getDefaults().cycleLengthDays;
        if (dayOfCycle >= cycleLength) {
            cycleProcess();
            dayOfCycle = 0;
            cycleIndex++;
        }

        //Snapshot last: the entities now hold everything the journal was covering
        snapshotLedgersToEntities();
        TransactionLog log = TransactionLog.get(level);
        if (log != null) log.clearPendingOnDailyCycle();
    }

    public void cycleProcess()
    {
        LoggerProject.logInfo("012002", "Processing economy cycle " + cycleIndex
            + " for " + mayors.size() + " village(s)");

        for (Mayor mayor : mayors.values()) {
            mayor.cycleProcess();
        }
        InvestmentEngine.runInvestments(mayors.values());
        for (Mayor mayor : mayors.values()) {
            mayor.completeCycle();
        }

        TradeEngine.executeScheduledTrades();
        syncVillageChunks();
        enterpriser=null;
    }


    /**
     * Chooses a Mayor at random and simulates village earnings and production
     * over the course of a few cycles to determine profitability. Then tweaks
     * demand and sell tendencies to maximize expectation.
     */
    private static final int SIMS_PER_CYCLE = 20;
    private int simsCount=0;
    private Iterator<Mayor> enterpriser;
    private void simulationProcess()
    {
        if(mayors.isEmpty()) return;
        if(simsCount >= SIMS_PER_CYCLE) return;


        if(enterpriser==null || !enterpriser.hasNext()) {
            simsCount++;
            enterpriser = mayors.values().stream().toList().iterator();
            return;
        }

        Mayor mayor = enterpriser.next();
        MayorSimulator simulator = new MayorSimulator(mayor, RANDOM);
        simulator.processEnterpriser();
    }


    /**
     * Force loads every village chunk so immutable village state stays in step with
     * its mayor, and any village owed a mayor gets one.
     */
    private void syncVillageChunks()
    {
        if( chunkUtil != null) return;
        for(ChunkPos pos : persistedMayorChunkpos) {
            if(chunkUtil.isLoaded(pos)) continue;
            if(HBUtil.ChunkUtil.isChunkForceLoaded(level, pos)) continue;
            HBUtil.ChunkUtil.forceLoadChunk(level, pos, Constants.MOD_ID);
        }
    }


    //** DATA WRITING
    //Keys are namespaced by level id so each level's manager keeps its own state

    private String key(String property) {
        return property + "_" + LevelUtil.toLevelId(level);
    }

    private void load(DataStore ds)
    {
        WorldSaveData worldData = ds.getOrCreateWorldSaveData(Constants.MOD_ID);

        JsonElement dayEl = worldData.get(key(KEY_DAY_OF_CYCLE));
        this.dayOfCycle = (dayEl != null) ? dayEl.getAsInt() : 0;

        JsonElement cycleEl = worldData.get(key(KEY_CYCLE_INDEX));
        this.cycleIndex = (cycleEl != null) ? cycleEl.getAsLong() : 0;

        villagesWithDeadOrLostMayors.clear();
        loadChunkPosSet(worldData, KEY_MAYORS_TO_RELOAD, villagesWithDeadOrLostMayors);

        persistedMayorChunkpos.clear();
        loadChunkPosSet(worldData, KEY_VILLAGE_CHUNKS, persistedMayorChunkpos);

        loadMarketRates(worldData);
        loadPendingSpecialists(worldData);

        LoggerProject.logDebug("012003", "Loaded cycle state: day " + dayOfCycle
            + " of cycle " + cycleIndex + "; " + villagesWithDeadOrLostMayors.size() + " mayor(s) queued for respawn");
    }

    private void save(DataStore ds)
    {
        WorldSaveData worldData = ds.getOrCreateWorldSaveData(Constants.MOD_ID);
        worldData.addProperty(key(KEY_DAY_OF_CYCLE), new JsonPrimitive(dayOfCycle));
        worldData.addProperty(key(KEY_CYCLE_INDEX), new JsonPrimitive(cycleIndex));

        worldData.addProperty(key(KEY_MAYORS_TO_RELOAD), toChunkIdArray(villagesWithDeadOrLostMayors));

        Set<ChunkPos> known = mayorEntities.values().stream()
            .map(ChunkPos::new)
            .collect(Collectors.toSet());
        worldData.addProperty(key(KEY_VILLAGE_CHUNKS), toChunkIdArray(known));

        worldData.addProperty(key(KEY_MARKET_RATES), marketRatesToJson());
        worldData.addProperty(key(KEY_PENDING_SPECIALIST_LOADS), pendingSpecialistsToJson());

        TransactionLog log = TransactionLog.get(level);
        if (log != null) log.save(ds);
    }


    private void loadChunkPosSet(WorldSaveData worldData, String property, Set<ChunkPos> target)
        {
            JsonElement el = worldData.get(key(property));
            if (el == null || !el.isJsonArray()) return;

            for (JsonElement entry : el.getAsJsonArray()) {
                try {
                    target.add(ChunkUtil.getChunkPos(entry.getAsString()));
                } catch (Exception e) {
                    LoggerProject.logWarning("012005", "Could not parse chunk id in " + property
                        + ": " + entry + ". " + e.getMessage());
                }
            }
        }

        private JsonObject marketRatesToJson()
        {
            JsonObject rates = new JsonObject();
            Bazaar bazaar = Bazaar.get(level);
            if (bazaar == null) return rates;

            for (Market market : bazaar.getMarkets()) {
                float rate = market.rate();
                if (rate > 0f) rates.addProperty(market.getResourceId(), rate);
            }
            return rates;
        }

        private void loadMarketRates(WorldSaveData worldData)
        {
            persistedMarketRates.clear();

            JsonElement el = worldData.get(key(KEY_MARKET_RATES));
            if (el == null || !el.isJsonObject()) return;

            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
                try {
                    persistedMarketRates.put(entry.getKey(), entry.getValue().getAsFloat());
                } catch (Exception e) {
                    LoggerProject.logWarning("012007", "Could not parse market rate for "
                        + entry.getKey() + ": " + entry.getValue() + ". " + e.getMessage());
                }
            }

            LoggerProject.logDebug("012008",
                "Loaded " + persistedMarketRates.size() + " persisted market rate(s)");
        }


        public void restoreMarketRates(Bazaar bazaar)
        {
            if (bazaar == null || persistedMarketRates.isEmpty()) return;

            int restored = 0;
            for (Market market : bazaar.getMarkets()) {
                Float rate = persistedMarketRates.get(market.getResourceId());
                if (rate == null || rate <= 0f) continue;
                market.seed(rate, MARKET_RATE_SEED_SAMPLES);
                restored++;
            }

            LoggerProject.logInfo("012009", "Restored " + restored + " market rate(s) from the datastore");
        }

        private JsonObject pendingSpecialistsToJson()
        {
            JsonObject loads = new JsonObject();
            persistedPendingSpecialists.forEach((pos, pending) -> loads.add(ChunkUtil.getId(pos), toSpecialistArray(pending)));

            for (Mayor mayor : mayors.values()) {
                if (mayor.getChunkPos() == null || mayor.getPendingSpecialists().isEmpty()) continue;
                loads.add(ChunkUtil.getId(mayor.getChunkPos()), toSpecialistArray(mayor.getPendingSpecialists()));
            }
            return loads;
        }

        private static JsonArray toSpecialistArray(Collection<ActiveSpecialist> pending)
        {
            JsonArray arr = new JsonArray();
            for (ActiveSpecialist specialist : pending)
                arr.add(specialist.getProfession() + ":" + specialist.getTier());
            return arr;
        }

        private void loadPendingSpecialists(WorldSaveData worldData)
        {
            persistedPendingSpecialists.clear();

            JsonElement el = worldData.get(key(KEY_PENDING_SPECIALIST_LOADS));
            VillageSpecialistConfig specialistConfig = MOD_CONFIG.getSpecialistConfig();
            if (el == null || !el.isJsonObject() || specialistConfig == null) return;

            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet())
            {
                List<ActiveSpecialist> pending = new ArrayList<>();
                try {
                    for (JsonElement value : entry.getValue().getAsJsonArray()) {
                        String raw = value.getAsString();
                        int split = raw.lastIndexOf(':');
                        Specialist specialist = specialistConfig.getSpecialist(ResourceLocation.tryParse(raw.substring(0, split)));
                        if (specialist == null) {
                            LoggerProject.logWarning("012010", "Unknown pending specialist " + raw + " for village " + entry.getKey());
                            continue;
                        }
                        pending.add(new ActiveSpecialist(specialist, Integer.parseInt(raw.substring(split + 1))));
                    }
                    if (!pending.isEmpty()) persistedPendingSpecialists.put(ChunkUtil.getChunkPos(entry.getKey()), pending);
                } catch (Exception e) {
                    LoggerProject.logWarning("012011", "Could not parse pending specialists for village "
                        + entry.getKey() + ": " + entry.getValue() + ". " + e.getMessage());
                }
            }
        }

        private static JsonArray toChunkIdArray(Set<ChunkPos> positions)
        {
            JsonArray arr = new JsonArray();
            for (ChunkPos pos : positions)
                arr.add(ChunkUtil.getId(pos));
            return arr;
        }



    //** Statics

    public static void mayorEntityAdded(Level level, String villageChunkId, MayorEntity mayorEntity) {
        VillageManager manager = get(level);
        if (manager == null || mayorEntity == null) return;

        if(villageChunkId == null) return;

        if(manager.mayorEntities.containsKey(mayorEntity)) {
            manager.mayorEntities.put(mayorEntity, mayorEntity.blockPosition());
            Mayor mayor = manager.getMayor(villageChunkId);
            if (mayor != null) mayor.syncLedgers(mayorEntity);
            return;
        }

        manager.resolveMayorEntity(villageChunkId, mayorEntity.getPendingMayorData(), mayorEntity);
        manager.mayorEntities.put(mayorEntity, mayorEntity.blockPosition());
    }

    /**
     * Designates the chunk containing origin as a village chunk and spawns its Mayor.
     * Returns the village, or null if one already exists there or creation failed.
     */
    @Nullable
    public static VillageEconomyChunk designateVillage(ServerLevel level, BlockPos origin)
    {
        VillageManager manager = get(level);
        if (manager == null || origin == null) return null;

        ChunkPos pos = new ChunkPos(origin);
        if (manager.villages.containsKey(pos)) return null;

        VillageEconomyChunk village = new VillageEconomyChunk(level, origin);
        manager.villages.put(pos, village);

        Mayor mayor = village.createMayor();
        if (mayor == null) {
            manager.villages.remove(pos);
            return null;
        }

        manager.villagesWithDeadOrLostMayors.remove(pos);
        LoggerProject.logInfo("012008", "Designated village chunk " + village.getId() + " by command");
        return village;
    }


    //** EVENTS

    public static void init(EventRegistrar reg) {
        reg.registerOnBeforeServerStarted(VillageManager::onServerStart);
        reg.registerOnServerStopped(VillageManager::onServerStopped);
        reg.registerOnLevelLoad(VillageManager::onLevelLoad, EventPriority.High);
        reg.registerOnChunkLoad(VillageManager::onChunkLoad);
        reg.registerOnStructureLoaded(VillageManager::onStructureLoaded);
        reg.registerOnServerTick(TickType.ON_120_TICKS, VillageManager::on120Ticks);
        reg.registerOnDailyTick(GeneralConfig.OVERWORLD_LOC, VillageManager::onDailyTick);
        reg.registerOnDataSave(VillageManager::onDataSave);

        VillageEconomyChunk.registerManagedChunkData();
    }

    private static void onServerStart(ServerStartingEvent event) {
        MANAGERS.clear();
        TransactionLog.clearAll();
        EconomyMath.clearGrowthPool();
        GENERAL_CONFIG = GeneralConfig.getInstance();
        MOD_CONFIG = ModConfig.getInstance();
        VillageEconomyChunk.MOD_CONFIG = ModConfig.getInstance();
        RANDOM = new Random(GENERAL_CONFIG.getWorldSeed());
        INDEPENDENT_MAYOR=null;
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        for (VillageManager manager : MANAGERS.values()) {
            manager.villages.clear();
            manager.mayors.clear();
            manager.villagesWithDeadOrLostMayors.clear();
            manager.persistedMayorChunkpos.clear();
            manager.persistedPendingSpecialists.clear();
        }
        MANAGERS.clear();
        TransactionLog.clearAll();
        EconomyMath.clearGrowthPool();
    }

    private static void onLevelLoad(LevelLoadingEvent.Load event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getLevel() != GENERAL_CONFIG.OVERWORLD) return;   //TODO: support other dimensions
        if (MANAGERS.containsKey(event.getLevel())) return;

        VillageManager manager = new VillageManager((ServerLevel) event.getLevel());
        manager.load(GeneralConfig.getInstance().getDataStore());
        TransactionLog.init((ServerLevel) event.getLevel())
            .load(GeneralConfig.getInstance().getDataStore());
        Bazaar bazaar = new Bazaar((ServerLevel) event.getLevel());
        manager.restoreMarketRates(bazaar);
        MarketState.init(manager, bazaar);
        EconomyMath.snapshotGrowthPool();
        if(INDEPENDENT_MAYOR == null)
            INDEPENDENT_MAYOR = Mayor.dummyMayor(GeneralConfig.OVERWORLD);
    }

    private static void onChunkLoad(ChunkLoadingEvent.Load event) {
        if (event.getLevel().isClientSide()) return;
        VillageManager manager = get(event.getLevel());
        if (manager == null) return;
        manager.handleChunkLoad(event);
    }

    private static void onStructureLoaded(StructureLoadedEvent event) {
        for (VillageManager manager : MANAGERS.values())
            manager.handleStructureLoaded(event);
    }

    private static void on120Ticks(ServerTickEvent event) {
        for (VillageManager manager : MANAGERS.values())
            manager.tickProcess();
    }

    private static void onDailyTick(ServerTickEvent.DailyTickEvent event) {
        for (VillageManager manager : MANAGERS.values())
            manager.dailyProcess();
    }

    private static void onDataSave(DatastoreSaveEvent event) {
        for (VillageManager manager : MANAGERS.values())
            manager.save(event.getDataStore());
    }
}
