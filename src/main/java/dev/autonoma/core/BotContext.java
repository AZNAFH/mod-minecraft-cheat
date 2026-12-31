package dev.autonoma.core;

import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared runtime state & telemetry snapshot used by HFSM modules, HUD overlay, and GUI.
 */
public final class BotContext {
    public volatile BotState state = BotState.IDLE;
    public volatile String statusText = "-";
    public volatile String progressText = "-";
    public volatile String safetyText = "Aman";
    public volatile String durabilityText = "OK";
    public volatile double distanceToTarget = 0.0;
    public volatile long sessionStartMs = 0L;
    public volatile boolean paused = false;

    // Seamless task chain resume checkpoint
    public BlockPos returnCheckpoint = null;
    public String suspendedModuleId = null;

    // Chest multi-fallback rotation cursor
    public int storageChestCursor = 0;
    public int supplyChestCursor = 0;

    // Trade session metrics
    public int totalTradesCompleted = 0;
    public String lastRestockPattern = null;

    // Accumulated grind counts persisted across storage trips
    public final Map<String, Integer> minedCounters = new HashMap<>();
    public final Map<String, Integer> chestCachedCounts = new HashMap<>();

    // Previous health tracker for auto-pause on damage
    public float lastKnownHealth = -1.0f;

    public void resetSession() {
        this.sessionStartMs = System.currentTimeMillis();
        this.paused = false;
        this.returnCheckpoint = null;
        this.suspendedModuleId = null;
        this.storageChestCursor = 0;
        this.supplyChestCursor = 0;
        this.totalTradesCompleted = 0;
        this.lastRestockPattern = null;
        this.progressText = "-";
        this.statusText = "-";
        this.distanceToTarget = 0.0;
        this.minedCounters.clear();
    }

    public long getElapsedSeconds() {
        if (sessionStartMs <= 0L) return 0L;
        return Math.max(0L, (System.currentTimeMillis() - sessionStartMs) / 1000L);
    }

    public void incrementMined(String key) {
        if (key == null) return;
        minedCounters.put(key, minedCounters.getOrDefault(key, 0) + 1);
    }
}
