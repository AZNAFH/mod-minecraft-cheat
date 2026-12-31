package dev.autonoma.core;

import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.List;

/**
 * 1-Click Presets making automation accessible with zero commands.
 */
public final class PresetManager {
    public enum Preset {
        MINE_ORE("autonoma.preset.mine_ore"),
        WOOD_STACK("autonoma.preset.wood_stack"),
        VILLAGER_TRADE("autonoma.preset.villager_trade"),
        SORT_DUMP("autonoma.preset.sort_dump"),
        QUARRY_AREA("autonoma.preset.quarry_area"),
        STRIP_DIAMOND("autonoma.preset.strip_diamond");

        public final String translationKey;

        Preset(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    private PresetManager() {}

    public static void applyAndStart(Minecraft client, BotController controller, Preset preset) {
        BotConfig cfg = ConfigManager.getInstance().getConfig();
        switch (preset) {
            case MINE_ORE -> {
                cfg.miningMode = BotConfig.MiningMode.VEIN_SEARCH;
                cfg.miningTargets = new ArrayList<>(List.of(
                        "minecraft:iron_ore", "minecraft:deepslate_iron_ore",
                        "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
                        "minecraft:gold_ore", "minecraft:deepslate_gold_ore",
                        "minecraft:coal_ore", "minecraft:copper_ore"
                ));
                cfg.autoTorchEnabled = true;
                cfg.plugLavaWater = true;
                cfg.autoChainStorage = true;
                ConfigManager.getInstance().markDirty();
                controller.startModule(client, "mining");
                SafeTickHelper.sendChat(client, "Preset aktif: Tambang Ore (Vein + Auto-Store).", ChatFormatting.GREEN);
            }
            case WOOD_STACK -> {
                cfg.grindGoals = new ArrayList<>(List.of(new BotConfig.GrindGoal("minecraft:oak_log", 64)));
                cfg.autoReplant = true;
                cfg.autoChainStorage = true;
                ConfigManager.getInstance().markDirty();
                controller.startModule(client, "grinding");
                SafeTickHelper.sendChat(client, "Preset aktif: Cari Kayu 1 Stack + Auto-Replant.", ChatFormatting.GREEN);
            }
            case VILLAGER_TRADE -> {
                cfg.tradeAutoRestock = true;
                ConfigManager.getInstance().markDirty();
                controller.startModule(client, "trading");
                SafeTickHelper.sendChat(client, "Preset aktif: Trading Villager Otomatis.", ChatFormatting.LIGHT_PURPLE);
            }
            case SORT_DUMP -> {
                controller.startStorageManual(client);
                SafeTickHelper.sendChat(client, "Preset aktif: Rapikan & Buang Item.", ChatFormatting.GOLD);
            }
            case QUARRY_AREA -> {
                cfg.miningMode = BotConfig.MiningMode.AREA_QUARRY;
                if (cfg.areaPos1 == null || cfg.areaPos2 == null) {
                    SafeTickHelper.sendChat(client, "Tandai Pos1 & Pos2 dulu dengan crosshair [G]!", ChatFormatting.YELLOW);
                    return;
                }
                ConfigManager.getInstance().markDirty();
                controller.startModule(client, "mining");
                SafeTickHelper.sendChat(client, "Preset aktif: Quarry Area Pos1–Pos2.", ChatFormatting.AQUA);
            }
            case STRIP_DIAMOND -> {
                cfg.miningMode = BotConfig.MiningMode.STRIP_MINE;
                cfg.miningTargets = new ArrayList<>(List.of(
                        "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
                        "minecraft:iron_ore", "minecraft:deepslate_iron_ore"
                ));
                cfg.stripSpacing = 3;
                cfg.stripBranchLength = 18;
                cfg.autoTorchEnabled = true;
                cfg.plugLavaWater = true;
                ConfigManager.getInstance().markDirty();
                controller.startModule(client, "mining");
                SafeTickHelper.sendChat(client, "Preset aktif: Strip-Mining Berlian Bercabang.", ChatFormatting.AQUA);
            }
        }
    }
}
