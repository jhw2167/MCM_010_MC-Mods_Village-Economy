# Village Economy: Specialists, Stages and Villager Trade Hooks

Handoff spec for MCM_010 (hbs_village_econ). Implement exactly as written; items under "Open decisions" are not decided, so use the stated default and leave a clear hook.

Repo rules apply: no code comments, no emojis, prefer HBs Foundation utilities (EventRegistrar, HBUtil, ChunkUtil, FileIO) over direct Balm or vanilla calls.

## 1. Scope

In scope:
1. Stage algorithm redesign (production math).
2. New config file `HBVillageEconomySpecialistConfig.json` plus new economy resources.
3. Daily specialist scan, stored on the mayor.
4. Mixins: block job-site profession assignment, block trade-driven villager levelling.
5. Player trades with vanilla villagers credit the nearest village bank.

Out of scope (do not touch): interest replacement, growth pool changes, the investment decision itself (which specialist a village buys).

Hard constraint: vanilla villager trade offers stay exactly vanilla. Offer generation, prices, demand, restocking and the `VillagerTrades.TRADES` source are unchanged. Mixins only touch profession assignment, levelling, and post-trade notification.

## 2. Stage algorithm redesign

### Current behaviour (to replace)
- `Mayor.productionModifier()` multiplies personality x biome x cycle float factors. Stage values are converted to factors individually with `VillagePersonality.stageFactor()`.
- `dailyProcess` credits `round(productionAt(L) * modifier / cycleLengthDays)` per day, so small outputs get flattened. For example, iron at L5 to L10 always credits 16 per cycle.

### New model
All production modifiers are **additive stages**. One stage = half of one village level's production of that resource.

For resource j in a village at level Lv:

```
start_j  = resource.startProductionAtLevel
base_j   = p_j(Lv)                                   0 if Lv < start_j
S_j      = personalityStages_j + biomeStages_j + cycleStages_j
spec_j   = SUM over present specialists k of  0.5 * v_kj * p_j(start_j + tier_k - 1)
P_j      = max(0, base_j + 0.5 * base_j * S_j + spec_j)
```

- `p_j(L)` is the existing `EconomyResource.productionAt(L)`.
- Each stage source is the resource-specific stage plus the type stage (STAPLE/BASIC/LUXURY), summed.
- Biome, personality and cycle stages scale the **village base only**. Specialists add their own amount. The two never multiply.
- A specialist's tier is the villager's profession level (1 to 5). Tier 1 = half of the first level that offers the resource, and each tier moves to the next level.
- Negative stages are linear: -1 removes half of base, -2 removes all of it. This replaces the quarter-step `stageFactor` below zero. Total floors at 0.

### Config migration
- Production modifiers become stages (floats allowed, usually integers): `resourceProductionStages` and `typeProductionStages` on personalities and cycle modifiers.
- Convert existing float production factors with `stage = 2 * (factor - 1)`:
  - 0.5 becomes -1
  - 2.0 becomes +2
  - 1.2 becomes +0.4
  - 0.6 becomes -0.8
  - 0.4 becomes -1.2
- Existing `put*ProductionStage` calls store the stage directly instead of `stageFactor(stage)`.
- Demand modifiers are unchanged and stay multiplicative floats.

### Single production function
- Add one `Mayor` method returning `P_j` as a float per cycle. Use it everywhere production is read:
  - `dailyProcess`
  - `addStartingResources`
  - `hydrateTradedResources`
  - `forecastResourceWorth`
  - `forecastResourceBonus`
- Daily credit with no rounding drift and no extra state, where `d` is the 0-based day of cycle and `Lc` is the cycle length:

  `credit_d = floor(P_j * (d+1) / Lc) - floor(P_j * d / Lc)`

- `consumptionAt(Lv)` stays based on village level only.

### Active resources and quotas
- `getActiveResources()` gates each resource by its own `startProductionAtLevel` instead of the type-wide `basicResourceStartLevel`. It also includes any resource where `spec_j != 0`.
- In the quota checks in `cycleProcess`, a resource whose `quota(Lv, r) == 0` is **excluded**. It must not count as a failed quota. Today `quotaFraction` returns 0 and blocks level-ups.

## 3. HBVillageEconomySpecialistConfig

- Path comes from a new toml field `villageEconomySpecialistConfig`, default `config/HBVillageEconomySpecialistConfig.json`.
- Load it the same way as `VillageEconomyJsonConfig`: `HBUtil.FileIO.loadJsonConfigs` with a built default, hydrated in `ModConfig.onBeforeServerStarted`, with unknown resource ids warned about and ignored.

### Schema

```json
{
  "specialists": [
    {
      "id": "blacksmith",
      "displayName": "Blacksmith",
      "profession": "minecraft:weaponsmith",
      "resourceStages": { "iron_ingot": 2, "oak_log": -1 }
    },
    {
      "id": "toolsmith",
      "displayName": "Toolsmith",
      "profession": "minecraft:toolsmith",
      "resourceStages": { "*": 1, "iron_ingot": -1 }
    }
  ]
}
```

- `profession` is a villager profession registry id. One specialist entry per profession.
- `resourceStages` keys are economy resource ids. `"*"` applies to every resource, and an explicit key **overrides** the wildcard for that resource.

### Default specialists
The 13 specialists map exactly onto the 13 vanilla professions.

| Specialist | Profession | Stages | Net |
|---|---|---|---|
| Blacksmith | weaponsmith | iron +2, wood -1 | +1 |
| Lumberjack | fletcher | wood +2, bread -1 | +1 |
| General | mason | muscle +2, mob parts +1, meat -1, bread -1 | +1 |
| Cartographer | cartographer | iron +1, wood +1, books +1 | +3 |
| Farmer | farmer | bread +2, books +1 | +3 |
| Librarian | librarian | books +2 | +2 |
| Fisherman | fisherman | meat +1, mob parts +1 | +2 |
| Butcher | butcher | meat +2, bread -1 | +1 |
| Cleric | cleric | books +1, mob parts +1 | +2 |
| Shepherd | shepherd | wool +1, meat +1 | +2 |
| Leatherworker | leatherworker | armor +1, books +1, meat -1 | +1 |
| Armorer | armorer | armor +1, muscle +1, mob parts +1, iron -1 | +2 |
| Toolsmith | toolsmith | all +1, iron -1 (override) | high |

### New economy resources
Add these to `VillageEconomyJsonConfig.buildDefaultConfig()`:

| Logical | Resource id | Type | startProductionAtLevel |
|---|---|---|---|
| wood | oak_log (existing) | STAPLE | 1 |
| bread | bread (existing) | STAPLE | 1 |
| wool | white_wool, useTags `#minecraft:wool` | STAPLE | 1 |
| mob parts | hbs_village_econ:mob_parts (new item) | BASIC | 2 |
| books | book | BASIC | 3 |
| meat | beef, with a raw-meat tag | BASIC | 3 |
| iron | iron_ingot (existing) | BASIC | 5 |
| muscle | TBD | BASIC | 5 |
| armor | TBD | BASIC | 7 |

- New staples: start production 16, multiplier 1.35, consumption 0.6.
- New basics: start production 8, multiplier 1.2, consumption 0.5.
- Register a new item `mob_parts` (represents flesh, string, gunpowder, bone, ender shard, slime ball) in `ModItems`, with a lang entry and a model.

## 4. Specialist scan

### Village bounds
- At village creation, capture the structure bounding box from the structure start at the origin (`level.structureManager()`, structure from `structureLoc`).
- Store it on `VillageEconomyChunk` as min/max chunk coords and persist it with the chunk data.
- Villages without a structure (placed mayor) use origin +- `defaultVillageRadiusChunks` (new toml field, default 3).

### When
- Once per day, at the start of `Mayor.dailyProcess`, before production is credited.

### Gate
- Expand the bounds by `specialistScanPaddingChunks` (new toml field, default 2).
- Run the scan only if **every** chunk in the expanded box has entities loaded: `ServerLevel.areEntitiesLoaded(ChunkPos.asLong(x, z))`. A chunk being loaded is not enough.
- If any chunk fails, skip the scan and keep the stored values. Generosity is intended: stale counts for a few cycles are acceptable.

### Count
- Query `level.getEntitiesOfClass(Villager.class, expandedAABB, predicate)`, where the predicate requires:
  - alive
  - not a baby
  - not a `MayorEntity` (it extends `Villager`)
  - profession is not `none` or `nitwit`
- Group by profession registry id. Record the count and the highest villager level per profession.

### Store (PUT semantics)
- Replace both maps completely on every successful scan. Professions not found are removed.
- Persist them in `Mayor.serializeNBT` / `deserializeNBT`, so they ride on the mayor entity through `pendingMayorData`:

```
"specialists":      { "minecraft:armorer": 1, "minecraft:farmer": 2 }
"specialistLevels": { "minecraft:armorer": 3, "minecraft:farmer": 1 }
```

- Call `syncLedgers(entity)` after a successful scan.

### Use
- A configured specialist is present if `specialists[profession] >= 1`.
- Its tier is `specialistLevels[profession]`.
- Extra villagers of the same profession add nothing: one specialist per type.

## 5. Mixins

Register these in `hbs_village_econ.mixins.json` (common). Mojang mappings for 1.20.1; verify the targets against the decompiled classes.

### 5a. Block job-site profession assignment
- Target: `net.minecraft.world.entity.ai.behavior.AssignProfessionFromJobSite`. Wrap or redirect the `Villager#setVillagerData` call inside its behavior lambda so an unemployed villager never takes a profession from a job block.
- Do not block `Villager#setVillagerData` globally. Save loading, zombie curing and the economy's own spawn path all use it.

### 5b. Keep economy specialists from losing their profession
- Target: `net.minecraft.world.entity.ai.behavior.ResetProfession`.
- Vanilla resets a level 1, 0 xp villager with no job site back to `none`. Every specialist would hit this, because job sites can no longer be claimed.
- Cancel the reset for villagers inside a known village. Simplest is to cancel it entirely.

### 5c. Block levelling from player trades
- `Villager#shouldIncreaseLevel`: inject at HEAD, cancellable, return false.
- XP can still accumulate; it is cosmetic.
- The economy's own upgrade path calls `Villager#increaseMerchantCareer` through an `@Invoker` accessor. That keeps tier trades generated by vanilla's `updateTrades`, exactly as on a vanilla level-up. Do not set the level directly without `updateTrades`.

### 5d. Player trade deposit
- `AbstractVillager#notifyTrade(MerchantOffer)`: inject at TAIL, server side only. It is called once per trade use, including shift-click repeats.
- Only apply it to `Villager` instances that are not `MayorEntity`. Skip `WanderingTrader`.
- Player: `getTradingPlayer()`.
- Village: the mayor whose village origin is closest to the player, from `VillageManager.get(level)`'s mayor list. Skip if there are none.
- Value: the count of currency item (`ModConfig.getCurrencyItem()`) in `offer.getCostA()` plus `offer.getCostB()`. These are the prices actually paid after vanilla adjustments.
- Credit: call `addCurrency(value)` on both `staticLedger` and `theoLedger`, then `TransactionLog.recordPlayerTrade(mayor, <profession id>, 0, value)`.

## 6. Open decisions (implement the default)

| Topic | Default |
|---|---|
| Item ids for muscle and armor | Leave the resources out of defaults until decided. Specialist stages that reference them are warned about and ignored. |
| Drains on a resource the village does not offer yet (e.g. General meat -1 at L2) | `P_j` floors at 0, so the drain is free. Alternative: turn the remainder into cycle-end consumption. |
| Villager trades where the villager pays emeralds | No bank change; vanilla still mints them. Alternative: debit the bank. |
| Overlapping padded boxes between nearby villages | Both villages count the villager. Alternative: count a villager only for the nearest village origin. |
| Toolsmith strength | Defaults as listed. Revisit when upgrade pricing is designed. |
