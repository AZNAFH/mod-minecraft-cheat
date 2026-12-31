package dev.autonoma.core;

import dev.autonoma.modules.StorageDumpModule;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.ItemFilter;
import net.minecraft.client.MinecraftClient;

/**
 * Coordinates automatic multi-step task chaining:
 * e.g. Mining -> Inventory Full -> Deposit Valuables -> Dump Trash -> Return to exact checkpoint & resume.
 */
public final class TaskChainController {
    public boolean shouldTriggerStorageChain(MinecraftClient client, BotConfig config, String activeModuleId) {
        if (!config.autoChainStorage) return false;
        if ("storage".equals(activeModuleId)) return false;
        if (config.storageChests.isEmpty() && config.dropZone == null) return false;

        if (!InventoryHelper.isInventoryNearFull(client.player.getInventory(), config.emptySlotThreshold)) {
            return false;
        }
        int storable = InventoryHelper.countCategoryInInventory(client.player.getInventory(), config, ItemFilter.Category.STORE);
        int dumpable = InventoryHelper.countCategoryInInventory(client.player.getInventory(), config, ItemFilter.Category.DUMP);
        return storable > 0 || dumpable > 0;
    }

    public void beginStorageChain(MinecraftClient client, BotContext ctx,
                                  String currentModuleId, StorageDumpModule storageModule) {
        ctx.suspendedModuleId = currentModuleId;
        ctx.returnCheckpoint = client.player.getBlockPos().toImmutable();
        storageModule.configureMode(StorageDumpModule.Mode.STORE_AND_DUMP, null);
        AutonomaLog.info("TaskChain: menyimpan checkpoint di " + ctx.returnCheckpoint.toShortString() + " -> Storage/Dump");
    }

    public void beginRestockChain(MinecraftClient client, BotContext ctx,
                                  String currentModuleId, StorageDumpModule storageModule, String itemPattern) {
        ctx.suspendedModuleId = currentModuleId;
        ctx.returnCheckpoint = client.player.getBlockPos().toImmutable();
        ctx.lastRestockPattern = itemPattern;
        storageModule.configureMode(StorageDumpModule.Mode.RESTOCK, itemPattern);
        AutonomaLog.info("TaskChain: restock '" + itemPattern + "' dari Chest Suplai");
    }

    public boolean hasSuspendedTask(BotContext ctx) {
        return ctx.suspendedModuleId != null && !ctx.suspendedModuleId.isEmpty();
    }

    public String consumeSuspendedModuleId(BotContext ctx) {
        String id = ctx.suspendedModuleId;
        ctx.suspendedModuleId = null;
        return id;
    }
}
