package dev.autonoma.pathfinding;

import java.util.Collections;
import java.util.List;

/**
 * Result of an asynchronous A* search.
 */
public final class PathResult {
    public enum Status {
        SUCCESS,
        PARTIAL,
        FAILED,
        CANCELLED
    }

    public final long requestId;
    public final Status status;
    public final List<PathNode> nodes;
    public final int exploredNodes;
    public final long elapsedMs;
    public final String reason;

    public PathResult(long requestId, Status status, List<PathNode> nodes,
                      int exploredNodes, long elapsedMs, String reason) {
        this.requestId = requestId;
        this.status = status;
        this.nodes = nodes == null ? Collections.emptyList() : Collections.unmodifiableList(nodes);
        this.exploredNodes = exploredNodes;
        this.elapsedMs = elapsedMs;
        this.reason = reason == null ? "" : reason;
    }

    public boolean isUsable() {
        return (status == Status.SUCCESS || status == Status.PARTIAL) && !nodes.isEmpty();
    }
}
