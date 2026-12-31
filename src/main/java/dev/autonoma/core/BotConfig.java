package dev.autonoma.core;

import dev.autonoma.util.BlockPosKey;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent JSON configuration saved automatically per world/server.
 */
public final class BotConfig {
    public String language = "id_id";

    // Overlay & UX
    public boolean hudEnabled = true;
    public boolean worldOverlayEnabled = false;
    public boolean autoChainStorage = true;
    public boolean autoReturnToCheckpoint = true;

    // Humanization
    public double naturalSpeed = 0.55;         // 0.0 (Santai) .. 1.0 (Cepat)
    public double cameraSmoothness = 0.72;     // 0.0 .. 1.0
    public boolean cameraOvershoot = true;
    public boolean microLookAround = true;
    public boolean humanAllowSprint = true;
    public boolean manualOverrideEnabled = true;
    public boolean manualOverrideAutoResume = true;
    public int manualOverrideResumeSeconds = 5;

    // Survival Safeguard
    public boolean autoEatEnabled = true;
    public int eatHungerThreshold = 14;
    public boolean allowHarmfulFood = false;
    public boolean durabilityGuardEnabled = true;
    public int minDurabilityGuard = 12;
    public boolean autoTorchEnabled = true;
    public int torchLightThreshold = 5;
    public boolean plugLavaWater = true;
    public boolean pauseOnDamage = true;
    public boolean pauseOnHostileClose = true;
    public double hostileAlertRadius = 7.0;
    public boolean pauseOnNearbyPlayer = false;
    public double nearbyPlayerRadius = 24.0;
    public int astarMaxNodes = 2600;
    public int antiStuckMaxRetries = 5;

    // Mining & Quarry
    public MiningMode miningMode = MiningMode.VEIN_SEARCH;
    public List<String> miningTargets = new ArrayList<>(List.of(
            "minecraft:iron_ore", "minecraft:deepslate_iron_ore",
            "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
            "minecraft:gold_ore", "minecraft:deepslate_gold_ore",
            "minecraft:coal_ore", "minecraft:copper_ore",
            "minecraft:ancient_debris"
    ));
    public BlockPosKey areaPos1 = null;
    public BlockPosKey areaPos2 = null;
    public int stripSpacing = 3;
    public int stripBranchLength = 16;
    public int mineSearchRadius = 20;

    // Grinding & Farming
    public List<GrindGoal> grindGoals = new ArrayList<>(List.of(
            new GrindGoal("minecraft:oak_log", 64)
    ));
    public boolean autoReplant = true;
    public boolean countStoredInChests = false;
    public double itemPickupRadius = 10.0;

    // Storage & Auto-Dump
    public int emptySlotThreshold = 2;
    public boolean multiChestFallback = true;
    public List<BlockPosKey> storageChests = new ArrayList<>();
    public List<BlockPosKey> supplyChests = new ArrayList<>();
    public BlockPosKey dropZone = null;

    public List<String> keepItems = new ArrayList<>(List.of(
            "*_pickaxe", "*_axe", "*_shovel", "*_sword", "*_hoe",
            "minecraft:torch", "minecraft:soul_torch",
            "minecraft:cooked_beef", "minecraft:cooked_porkchop",
            "minecraft:bread", "minecraft:golden_carrot",
            "minecraft:bucket", "minecraft:water_bucket",
            "minecraft:emerald"
    ));
    public List<String> storeItems = new ArrayList<>(List.of(
            "*_ore", "raw_*", "*_ingot", "minecraft:diamond",
            "minecraft:ancient_debris", "minecraft:lapis_lazuli",
            "minecraft:redstone", "minecraft:coal", "minecraft:emerald",
            "*_log", "minecraft:wheat", "minecraft:enchanted_book"
    ));
    public List<String> dumpItems = new ArrayList<>(List.of(
            "minecraft:cobblestone", "minecraft:cobbled_deepslate",
            "minecraft:dirt", "minecraft:gravel", "minecraft:andesite",
            "minecraft:diorite", "minecraft:granite", "minecraft:tuff",
            "minecraft:rotten_flesh", "minecraft:poisonous_potato"
    ));

    // Villager Trading
    public List<VillagerRecord> registeredVillagers = new ArrayList<>();
    public List<TradeFilterRule> tradeRules = new ArrayList<>(List.of(
            new TradeFilterRule("minecraft:paper", "minecraft:emerald", 32),
            new TradeFilterRule("minecraft:emerald", "minecraft:enchanted_book", 4)
    ));
    public boolean tradeAutoRestock = true;
    public double villagerScanRadius = 18.0;

    public enum MiningMode {
        VEIN_SEARCH,
        AREA_QUARRY,
        STRIP_MINE
    }

    public static final class GrindGoal {
        public String itemId = "minecraft:oak_log";
        public int targetAmount = 64;

        public GrindGoal() {}

        public GrindGoal(String itemId, int targetAmount) {
            this.itemId = itemId;
            this.targetAmount = Math.max(1, targetAmount);
        }
    }

    public static final class VillagerRecord {
        public String uuid = "";
        public String label = "Villager";
        public BlockPosKey lastKnownPos;
    }

    public static final class TradeFilterRule {
        public String inputItem = "minecraft:paper";
        public String outputItem = "minecraft:emerald";
        public int maxTrades = 16;

        public TradeFilterRule() {}

        public TradeFilterRule(String inputItem, String outputItem, int maxTrades) {
            this.inputItem = inputItem;
            this.outputItem = outputItem;
            this.maxTrades = Math.max(1, maxTrades);
        }
    }
}
