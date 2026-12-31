package dev.autonoma.pathfinding;

import net.minecraft.util.math.BlockPos;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Immutable pathfinding request passed to AsyncAStarPathfinder background workers.
 */
public final class PathRequest {
    public final long requestId;
    public final BlockPos start;
    public final BlockPos goal;
    public final double goalRadius;
    public final boolean allowBreak;
    public final boolean allowPlace;
    public final boolean allowSprint;
    public final int maxNodes;
    public final int maxDrop;
    public final long timeBudgetMs;
    public final double digSpeedFactor;
    public final AtomicBoolean cancelled = new AtomicBoolean(false);

    public PathRequest(long requestId, BlockPos start, BlockPos goal, double goalRadius,
                       boolean allowBreak, boolean allowPlace, boolean allowSprint,
                       int maxNodes, int maxDrop, long timeBudgetMs, double digSpeedFactor) {
        this.requestId = requestId;
        this.start = start.toImmutable();
        this.goal = goal.toImmutable();
        this.goalRadius = Math.max(0.5, goalRadius);
        this.allowBreak = allowBreak;
        this.allowPlace = allowPlace;
        this.allowSprint = allowSprint;
        this.maxNodes = Math.max(200, maxNodes);
        this.maxDrop = Math.max(1, maxDrop);
        this.timeBudgetMs = Math.max(20L, timeBudgetMs);
        this.digSpeedFactor = Math.max(0.3, digSpeedFactor);
    }

    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }
}
