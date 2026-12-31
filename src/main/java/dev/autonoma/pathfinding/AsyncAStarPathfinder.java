package dev.autonoma.pathfinding;

import dev.autonoma.core.AutonomaLog;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Background daemon thread A* 3D pathfinder with node/time budgets, dynamic cancellation,
 * turn/jump/dig/hazard weighting, and zero main-thread frame stutter.
 */
public final class AsyncAStarPathfinder {
    private static final int[][] CARDINAL = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONAL = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private final ExecutorService executor;
    private final AtomicLong idCounter = new AtomicLong(0L);
    private final AtomicReference<PathRequest> activeRequest = new AtomicReference<>(null);
    private final AtomicReference<PathResult> latestResult = new AtomicReference<>(null);
    private volatile boolean computing = false;

    public AsyncAStarPathfinder() {
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Autonoma-AStar-Worker");
            t.setDaemon(true);
            t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
            return t;
        });
    }

    public long submit(WorldSnapshot snapshot, BlockPos start, BlockPos goal, double goalRadius,
                       boolean allowBreak, boolean allowPlace, boolean allowSprint,
                       int maxNodes, int maxDrop, long timeBudgetMs, double digSpeedFactor) {
        cancelActive();
        long id = idCounter.incrementAndGet();
        PathRequest req = new PathRequest(id, start, goal, goalRadius, allowBreak, allowPlace,
                allowSprint, maxNodes, maxDrop, timeBudgetMs, digSpeedFactor);
        activeRequest.set(req);
        latestResult.set(null);
        computing = true;

        executor.submit(() -> {
            try {
                PathResult res = compute(snapshot, req);
                if (!req.isCancelled() && activeRequest.get() == req) {
                    latestResult.set(res);
                }
            } catch (Throwable t) {
                AutonomaLog.warn("A* pathfinding exception: " + t.getMessage());
                latestResult.set(new PathResult(req.requestId, PathResult.Status.FAILED,
                        Collections.emptyList(), 0, 0, t.getMessage()));
            } finally {
                if (activeRequest.get() == req) {
                    computing = false;
                }
            }
        });
        return id;
    }

    public PathResult pollResult() {
        return latestResult.getAndSet(null);
    }

    public boolean isComputing() {
        return computing;
    }

    public void cancelActive() {
        PathRequest old = activeRequest.getAndSet(null);
        if (old != null) {
            old.cancel();
        }
        computing = false;
    }

    public void shutdown() {
        cancelActive();
        executor.shutdownNow();
    }

    private PathResult compute(WorldSnapshot snap, PathRequest req) {
        long startTime = System.currentTimeMillis();
        PriorityQueue<PathNode> open = new PriorityQueue<>();
        Map<Long, PathNode> visited = new HashMap<>(1024);

        int sx = req.start.getX(), sy = req.start.getY(), sz = req.start.getZ();
        int gx = req.goal.getX(), gy = req.goal.getY(), gz = req.goal.getZ();
        double goalRadSq = req.goalRadius * req.goalRadius;

        double h0 = CostEvaluator.heuristic(sx, sy, sz, gx, gy, gz);
        PathNode startNode = new PathNode(sx, sy, sz, 0.0, h0, null, MoveType.WALK);
        open.add(startNode);
        visited.put(startNode.key, startNode);

        PathNode bestNode = startNode;
        double bestH = h0;
        int explored = 0;

        while (!open.isEmpty()) {
            if (req.isCancelled()) {
                return new PathResult(req.requestId, PathResult.Status.CANCELLED,
                        Collections.emptyList(), explored, System.currentTimeMillis() - startTime, "cancelled");
            }
            if (explored >= req.maxNodes || (System.currentTimeMillis() - startTime) >= req.timeBudgetMs) {
                break;
            }

            PathNode cur = open.poll();
            if (cur.closed) continue;
            cur.closed = true;
            explored++;

            double distSq = sqDist(cur.x, cur.y, cur.z, gx, gy, gz);
            if (distSq <= goalRadSq) {
                return new PathResult(req.requestId, PathResult.Status.SUCCESS,
                        reconstruct(cur), explored, System.currentTimeMillis() - startTime, "ok");
            }

            double hCur = CostEvaluator.heuristic(cur.x, cur.y, cur.z, gx, gy, gz);
            if (hCur < bestH) {
                bestH = hCur;
                bestNode = cur;
            }

            // 1. Cardinal steps: flat walk, step up, drop down, break through, bridge
            for (int[] d : CARDINAL) {
                int nx = cur.x + d[0];
                int nz = cur.z + d[1];
                if (!snap.inBounds(nx, cur.y, nz) || !snap.isLoaded(nx, cur.y, nz)) continue;

                double turn = CostEvaluator.turnPenalty(cur, nx, nz);

                // Flat walk / swim / climb
                if (canStandAt(snap, nx, cur.y, nz)) {
                    double base = snap.isWater(nx, cur.y, nz) ? CostEvaluator.WATER_COST : CostEvaluator.BASE_STEP;
                    double extra = CostEvaluator.safetyPenalty(snap, nx, cur.y, nz) + turn;
                    if (extra < CostEvaluator.IMPOSSIBLE) {
                        MoveType mt = snap.isWater(nx, cur.y, nz) ? MoveType.SWIM :
                                (snap.isClimbable(nx, cur.y, nz) ? MoveType.LADDER : MoveType.WALK);
                        relax(open, visited, cur, nx, cur.y, nz, base + extra, mt, gx, gy, gz, null, null);
                    }
                } else if (snap.isSolid(nx, cur.y - 1, nz) && req.allowBreak
                        && (snap.isSolid(nx, cur.y, nz) || snap.isSolid(nx, cur.y + 1, nz))) {
                    // Horizontal break-through tunnel
                    List<BlockPos> breaks = new ArrayList<>(2);
                    double dig = 0.0;
                    boolean ok = true;
                    if (snap.isSolid(nx, cur.y, nz)) {
                        double c = CostEvaluator.miningCost(snap, nx, cur.y, nz, req.digSpeedFactor);
                        if (c >= CostEvaluator.IMPOSSIBLE) ok = false;
                        else { dig += c; breaks.add(new BlockPos(nx, cur.y, nz)); }
                    }
                    if (ok && snap.isSolid(nx, cur.y + 1, nz)) {
                        double c = CostEvaluator.miningCost(snap, nx, cur.y + 1, nz, req.digSpeedFactor);
                        if (c >= CostEvaluator.IMPOSSIBLE) ok = false;
                        else { dig += c; breaks.add(new BlockPos(nx, cur.y + 1, nz)); }
                    }
                    if (ok && !breaks.isEmpty()) {
                        double extra = CostEvaluator.safetyPenalty(snap, nx, cur.y, nz) + turn;
                        relax(open, visited, cur, nx, cur.y, nz,
                                CostEvaluator.BASE_STEP + dig + extra, MoveType.BREAK_THROUGH,
                                gx, gy, gz, breaks, null);
                    }
                } else if (req.allowPlace && snap.isPassable(nx, cur.y, nz) && snap.isPassable(nx, cur.y + 1, nz)
                        && !snap.isSolid(nx, cur.y - 1, nz) && !snap.isWater(nx, cur.y - 1, nz)) {
                    // Bridge over air gap / shallow gap
                    double extra = CostEvaluator.safetyPenalty(snap, nx, cur.y, nz) + turn;
                    if (extra < CostEvaluator.IMPOSSIBLE && !snap.isHazard(nx, cur.y - 1, nz)) {
                        relax(open, visited, cur, nx, cur.y, nz,
                                CostEvaluator.BASE_STEP + CostEvaluator.BRIDGE_COST + extra, MoveType.BRIDGE,
                                gx, gy, gz, null, new BlockPos(nx, cur.y - 1, nz));
                    }
                }

                // Jump up 1 block
                int upY = cur.y + 1;
                if (snap.inBounds(nx, upY + 1, nz)
                        && snap.isPassable(cur.x, cur.y + 2, cur.z)
                        && canStandAt(snap, nx, upY, nz)) {
                    double extra = CostEvaluator.safetyPenalty(snap, nx, upY, nz) + turn + CostEvaluator.JUMP_PENALTY;
                    if (extra < CostEvaluator.IMPOSSIBLE) {
                        relax(open, visited, cur, nx, upY, nz, CostEvaluator.BASE_STEP + extra,
                                MoveType.JUMP_UP, gx, gy, gz, null, null);
                    }
                }

                // Drop down up to req.maxDrop blocks safely
                if (snap.isPassable(nx, cur.y, nz) && snap.isPassable(nx, cur.y + 1, nz)) {
                    for (int drop = 1; drop <= req.maxDrop; drop++) {
                        int dy = cur.y - drop;
                        if (!snap.inBounds(nx, dy, nz)) break;
                        if (snap.isHazard(nx, dy, nz)) break;
                        if (canStandAt(snap, nx, dy, nz)) {
                            boolean waterLand = snap.isWater(nx, dy, nz);
                            double extra = CostEvaluator.safetyPenalty(snap, nx, dy, nz)
                                    + turn + CostEvaluator.dropPenalty(drop, waterLand);
                            if (extra < CostEvaluator.IMPOSSIBLE) {
                                relax(open, visited, cur, nx, dy, nz, CostEvaluator.BASE_STEP + extra,
                                        MoveType.DROP_DOWN, gx, gy, gz, null, null);
                            }
                            break;
                        }
                        if (!snap.isPassable(nx, dy, nz)) break;
                    }
                }
            }

            // 2. Diagonal flat steps (prevent corner clipping)
            for (int[] d : DIAGONAL) {
                int nx = cur.x + d[0];
                int nz = cur.z + d[1];
                if (!snap.inBounds(nx, cur.y, nz) || !snap.isLoaded(nx, cur.y, nz)) continue;
                boolean sideClearA = snap.isPassable(cur.x + d[0], cur.y, cur.z)
                        && snap.isPassable(cur.x + d[0], cur.y + 1, cur.z);
                boolean sideClearB = snap.isPassable(cur.x, cur.y, cur.z + d[1])
                        && snap.isPassable(cur.x, cur.y + 1, cur.z + d[1]);
                if (!sideClearA || !sideClearB) continue;

                if (canStandAt(snap, nx, cur.y, nz)) {
                    double extra = CostEvaluator.safetyPenalty(snap, nx, cur.y, nz)
                            + CostEvaluator.turnPenalty(cur, nx, nz);
                    if (extra < CostEvaluator.IMPOSSIBLE) {
                        relax(open, visited, cur, nx, cur.y, nz, CostEvaluator.DIAGONAL_STEP + extra,
                                MoveType.WALK, gx, gy, gz, null, null);
                    }
                }
            }

            // 3. Vertical ladder / swim / pillar ascent
            if (snap.isClimbable(cur.x, cur.y, cur.z) || snap.isWater(cur.x, cur.y, cur.z)) {
                int up = cur.y + 1;
                if (snap.inBounds(cur.x, up + 1, cur.z)
                        && snap.isPassable(cur.x, up, cur.z) && snap.isPassable(cur.x, up + 1, cur.z)) {
                    relax(open, visited, cur, cur.x, up, cur.z, 1.4,
                            snap.isWater(cur.x, up, cur.z) ? MoveType.SWIM : MoveType.LADDER,
                            gx, gy, gz, null, null);
                }
            } else if (req.allowPlace && snap.inBounds(cur.x, cur.y + 2, cur.z)
                    && snap.isPassable(cur.x, cur.y + 2, cur.z) && snap.isPassable(cur.x, cur.y + 1, cur.z)) {
                double extra = CostEvaluator.safetyPenalty(snap, cur.x, cur.y + 1, cur.z);
                if (extra < CostEvaluator.IMPOSSIBLE) {
                    relax(open, visited, cur, cur.x, cur.y + 1, cur.z,
                            CostEvaluator.PILLAR_COST + extra, MoveType.PILLAR,
                            gx, gy, gz, null, new BlockPos(cur.x, cur.y, cur.z));
                }
            }
        }

        // Return best partial progress if we moved closer to the goal
        if (bestNode != startNode && bestH < h0 - 0.5) {
            return new PathResult(req.requestId, PathResult.Status.PARTIAL,
                    reconstruct(bestNode), explored, System.currentTimeMillis() - startTime, "partial");
        }
        return new PathResult(req.requestId, PathResult.Status.FAILED,
                Collections.emptyList(), explored, System.currentTimeMillis() - startTime, "no_path");
    }

    private boolean canStandAt(WorldSnapshot snap, int x, int y, int z) {
        if (!snap.isPassable(x, y, z) || !snap.isPassable(x, y + 1, z)) return false;
        if (snap.isWater(x, y, z) || snap.isClimbable(x, y, z)) return true;
        return snap.isSolid(x, y - 1, z) || snap.isClimbable(x, y - 1, z);
    }

    private void relax(PriorityQueue<PathNode> open, Map<Long, PathNode> visited, PathNode cur,
                       int nx, int ny, int nz, double stepCost, MoveType mt,
                       int gx, int gy, int gz, List<BlockPos> breaks, BlockPos bridge) {
        long key = PathNode.packPos(nx, ny, nz);
        double newG = cur.gCost + stepCost;
        PathNode existing = visited.get(key);
        if (existing != null) {
            if (existing.closed || newG >= existing.gCost) return;
            existing.gCost = newG;
            existing.fCost = newG + CostEvaluator.heuristic(nx, ny, nz, gx, gy, gz);
            existing.parent = cur;
            existing.moveType = mt;
            existing.blocksToBreak = breaks;
            existing.bridgePos = bridge;
            open.add(existing);
            return;
        }
        double h = CostEvaluator.heuristic(nx, ny, nz, gx, gy, gz);
        PathNode node = new PathNode(nx, ny, nz, newG, newG + h, cur, mt);
        node.blocksToBreak = breaks;
        node.bridgePos = bridge;
        visited.put(key, node);
        open.add(node);
    }

    private List<PathNode> reconstruct(PathNode tail) {
        List<PathNode> list = new ArrayList<>();
        PathNode cur = tail;
        while (cur != null) {
            list.add(cur);
            cur = cur.parent;
        }
        Collections.reverse(list);
        return list;
    }

    private double sqDist(int x1, int y1, int z1, int x2, int y2, int z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }
}
