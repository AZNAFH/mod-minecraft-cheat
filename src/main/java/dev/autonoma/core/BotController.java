package dev.autonoma.core;

import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.ManualOverrideDetector;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.modules.AutomationModule;
import dev.autonoma.modules.GrindingModule;
import dev.autonoma.modules.MiningModule;
import dev.autonoma.modules.StorageDumpModule;
import dev.autonoma.modules.SurvivalSafeguardModule;
import dev.autonoma.modules.VillagerTradingModule;
import dev.autonoma.pathfinding.PathFollower;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Central Hierarchical Finite State Machine (HFSM):
 * Priority 1: EMERGENCY_SAFETY (SurvivalSafeguardModule)
 * Priority 2: INVENTORY_MANAGEMENT (TaskChainController -> StorageDumpModule)
 * Priority 3: TASK_CHAIN_CONTROLLER (resume suspended task / return checkpoint)
 * Priority 4: ACTIVE_TASK (Mining, Grinding, Villager Trading, Storage)
 * Priority 5: NAVIGATION & IDLE
 */
public final class BotController {
    private final BotContext ctx = new BotContext();
    private final SpringCameraController camera = new SpringCameraController();
    private final HumanInputDriver input = new HumanInputDriver();
    private final ManualOverrideDetector overrideDetector = new ManualOverrideDetector();
    private final PathFollower pathFollower = new PathFollower();
    private final AntiStuckManager antiStuck = new AntiStuckManager();
    private final TaskChainController taskChain = new TaskChainController();
    private final SurvivalSafeguardModule safeguard = new SurvivalSafeguardModule();

    private final MiningModule miningModule = new MiningModule(safeguard);
    private final GrindingModule grindingModule = new GrindingModule();
    private final StorageDumpModule storageModule = new StorageDumpModule();
    private final VillagerTradingModule tradingModule = new VillagerTradingModule();

    private final Map<String, AutomationModule> modules = new HashMap<>();
    private AutomationModule activeModule = null;
    private RaytraceTagger.TagMode currentTagMode = RaytraceTagger.TagMode.STORAGE_CHEST;

    public BotController() {
        modules.put(miningModule.getId(), miningModule);
        modules.put(grindingModule.getId(), grindingModule);
        modules.put(storageModule.getId(), storageModule);
        modules.put(tradingModule.getId(), tradingModule);
    }

    public void startModule(MinecraftClient client, String moduleId) {
        if (!SafeTickHelper.isInWorld(client)) return;
        AutomationModule mod = modules.get(moduleId);
        if (mod == null) return;

        panicStopInternal(client, false);
        ctx.resetSession();
        activeModule = mod;
        ctx.state = mod.getPrimaryState();
        ctx.paused = false;
        ctx.lastKnownHealth = client.player.getHealth();
        camera.syncFromPlayer(client);
        mod.start(client, ConfigManager.getInstance().getConfig(), ctx);
        AutonomaLog.info("Modul aktif: " + moduleId);
    }

    public void startStorageManual(MinecraftClient client) {
        storageModule.configureMode(StorageDumpModule.Mode.STORE_AND_DUMP, null);
        startModule(client, "storage");
    }

    public void togglePause(MinecraftClient client) {
        if (activeModule == null) return;
        ctx.paused = !ctx.paused;
        if (ctx.paused) {
            ctx.state = BotState.PAUSED;
            input.releaseAll(client);
            SafeTickHelper.sendChat(client, "Autonoma dijeda.", Formatting.YELLOW);
        } else {
            overrideDetector.clearOverride(client, camera);
            ctx.state = activeModule.getPrimaryState();
            antiStuck.reset();
            SafeTickHelper.sendChat(client, "Autonoma dilanjutkan.", Formatting.GREEN);
        }
    }

    public void panicStop(MinecraftClient client) {
        panicStopInternal(client, true);
    }

    private void panicStopInternal(MinecraftClient client, boolean announce) {
        pathFollower.clear(client, input);
        if (activeModule != null) {
            activeModule.stop(client, ctx, input);
            activeModule = null;
        }
        safeguard.reset(input, client);
        antiStuck.reset();
        overrideDetector.clearOverride(client, camera);
        camera.clearTarget();
        input.releaseAll(client);
        ctx.state = BotState.IDLE;
        ctx.paused = false;
        ctx.statusText = "-";
        ctx.distanceToTarget = 0.0;
        if (announce && SafeTickHelper.isInWorld(client)) {
            SafeTickHelper.sendChat(client, "PANIC STOP! Semua kontrol dikembalikan ke pemain.", Formatting.RED);
            AutonomaLog.warn("PANIC STOP triggered.");
        }
    }

    public void onClientTick(MinecraftClient client) {
        ConfigManager.getInstance().tickAutoSave();
        if (!SafeTickHelper.isInWorld(client)) {
            return;
        }

        BotConfig config = ConfigManager.getInstance().getConfig();
        ctx.durabilityText = InventoryHelper.getCurrentToolDurabilitySummary(client.player);

        if (activeModule == null) {
            ctx.state = BotState.IDLE;
            return;
        }

        // Manual override detection (pause if real player moves mouse or keys)
        boolean botRunning = !ctx.paused && !overrideDetector.isOverrideActive();
        boolean triggeredNow = overrideDetector.pollUserIntervention(client, config, camera, input, botRunning);
        if (overrideDetector.isOverrideActive()) {
            if (triggeredNow) {
                input.releaseAll(client);
                camera.clearTarget();
                SafeTickHelper.sendActionBar(client, "Kontrol manual terdeteksi — bot dijeda sementara.", Formatting.GOLD);
            }
            ctx.state = BotState.MANUAL_OVERRIDE;
            long left = overrideDetector.getSecondsUntilResume(config);
            ctx.statusText = left > 0 ? "Lanjut otomatis: " + left + "d" : "Manual";
            if (!ctx.paused && overrideDetector.shouldAutoResume(config)) {
                overrideDetector.clearOverride(client, camera);
                antiStuck.reset();
                SafeTickHelper.sendActionBar(client, "Melanjutkan tugas otomatis.", Formatting.GREEN);
            }
            return;
        }

        if (ctx.paused) {
            ctx.state = BotState.PAUSED;
            return;
        }

        // Smooth camera tick (always runs smoothly during active automation)
        camera.tick(client, config, pathFollower.hasActivePath());

        // PRIORITY 1: EMERGENCY_SAFETY
        if (safeguard.checkAndProtect(client, config, ctx, camera, input)) {
            return;
        }

        // PRIORITY 2: INVENTORY_MANAGEMENT -> Task Chain to Storage/Dump
        if (taskChain.shouldTriggerStorageChain(client, config, activeModule.getId())) {
            String prev = activeModule.getId();
            activeModule.stop(client, ctx, input);
            taskChain.beginStorageChain(client, ctx, prev, storageModule);
            activeModule = storageModule;
            activeModule.start(client, config, ctx);
            ctx.state = BotState.INVENTORY_MANAGEMENT;
            return;
        }

        // PRIORITY 2B: Trading module requested supply restock
        if (activeModule == tradingModule) {
            String restockReq = tradingModule.consumeRestockRequest();
            if (restockReq != null) {
                tradingModule.stop(client, ctx, input);
                taskChain.beginRestockChain(client, ctx, "trading", storageModule, restockReq);
                activeModule = storageModule;
                activeModule.start(client, config, ctx);
                ctx.state = BotState.RESTOCKING;
                return;
            }
        }

        // PRIORITY 4: ACTIVE_TASK
        boolean expectsMovement = activeModule.tick(client, config, ctx, pathFollower, camera, input);

        // Multi-tier Anti-Stuck
        antiStuck.tick(client, config, ctx, pathFollower, camera, input, expectsMovement);

        // PRIORITY 3: TASK_CHAIN_CONTROLLER — resume suspended task upon storage/restock completion
        if (activeModule.isFinished()) {
            activeModule.stop(client, ctx, input);
            pathFollower.clear(client, input);
            if (taskChain.hasSuspendedTask(ctx)) {
                String resumeId = taskChain.consumeSuspendedModuleId(ctx);
                AutomationModule next = modules.get(resumeId);
                if (next != null) {
                    activeModule = next;
                    ctx.state = BotState.TASK_CHAIN;
                    activeModule.start(client, config, ctx);
                    AutonomaLog.info("TaskChain: melanjutkan tugas '" + resumeId + "'");
                    return;
                }
            }
            activeModule = null;
            ctx.state = BotState.IDLE;
            ctx.statusText = "Selesai";
            input.releaseAll(client);
        }
    }

    public void onDisconnect(MinecraftClient client) {
        ConfigManager.getInstance().saveNow();
        panicStopInternal(client, false);
        SafeTickHelper.clearThrottles();
    }

    public void shutdown() {
        ConfigManager.getInstance().saveNow();
        pathFollower.shutdown();
    }

    public void tagCurrentCrosshair(MinecraftClient client) {
        RaytraceTagger.tagCrosshairTarget(client, ConfigManager.getInstance().getConfig(), currentTagMode);
    }

    public void setTagMode(RaytraceTagger.TagMode mode) {
        if (mode != null) this.currentTagMode = mode;
    }

    public RaytraceTagger.TagMode getTagMode() {
        return currentTagMode;
    }

    public BotContext getContext() { return ctx; }
    public PathFollower getPathFollower() { return pathFollower; }
    public VillagerTradingModule getTradingModule() { return tradingModule; }
    public boolean isRunning() { return activeModule != null; }
    public String getActiveModuleId() { return activeModule != null ? activeModule.getId() : null; }
    public BlockPos getActiveTargetPos() { return activeModule != null ? activeModule.getActiveTargetPos() : null; }
}
