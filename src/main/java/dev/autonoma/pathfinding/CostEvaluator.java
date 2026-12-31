package dev.autonoma.pathfinding;

/**
 * Dynamic weighted cost evaluator for human-like 3D A* navigation.
 * Penalizes turns, jumps, hard digging, darkness, near-lava corridors, and hazardous falls.
 */
public final class CostEvaluator {
    public static final double BASE_STEP = 1.0;
    public static final double DIAGONAL_STEP = 1.4142;
    public static final double JUMP_PENALTY = 0.85;
    public static final double TURN_PENALTY = 0.22;
    public static final double DROP_PER_BLOCK = 0.55;
    public static final double WATER_COST = 1.9;
    public static final double BRIDGE_COST = 3.6;
    public static final double PILLAR_COST = 4.2;
    public static final double LOW_LIGHT_PENALTY = 0.18;
    public static final double ADJACENT_HAZARD_PENALTY = 28.0;
    public static final double HARD_FALL_PENALTY = 120.0;
    public static final double IMPOSSIBLE = 1e9;

    private CostEvaluator() {}

    public static double heuristic(int x, int y, int z, int gx, int gy, int gz) {
        double dx = Math.abs(x - gx);
        double dy = Math.abs(y - gy);
        double dz = Math.abs(z - gz);
        double diag = Math.min(dx, dz);
        double straight = Math.abs(dx - dz);
        return (diag * DIAGONAL_STEP + straight) + dy * 1.15;
    }

    public static double turnPenalty(PathNode current, int nx, int nz) {
        if (current.parent == null) return 0.0;
        int pdx = current.x - current.parent.x;
        int pdz = current.z - current.parent.z;
        int cdx = nx - current.x;
        int cdz = nz - current.z;
        if (pdx == cdx && pdz == cdz) return 0.0;
        double dot = pdx * cdx + pdz * cdz;
        return dot <= 0 ? TURN_PENALTY * 2.1 : TURN_PENALTY;
    }

    public static double miningCost(WorldSnapshot snap, int x, int y, int z, double digSpeedFactor) {
        if (!snap.isBreakable(x, y, z)) return IMPOSSIBLE;
        // Avoid digging straight into lava/water pocket behind block
        if (snap.hasAdjacentHazard(x, y, z)) return ADJACENT_HAZARD_PENALTY * 10.0;
        float h = snap.getHardness(x, y, z);
        if (h <= 0.1f) return 0.4;
        return 1.8 + (h * 2.1) / digSpeedFactor;
    }

    public static double safetyPenalty(WorldSnapshot snap, int x, int y, int z) {
        double penalty = 0.0;
        if (snap.isHazard(x, y, z) || snap.isHazard(x, y + 1, z) || snap.isHazard(x, y - 1, z)) {
            return IMPOSSIBLE;
        }
        if (y <= snap.worldBottomY + 1) {
            return IMPOSSIBLE;
        }
        if (snap.hasAdjacentHazard(x, y, z) || snap.hasAdjacentHazard(x, y - 1, z)) {
            penalty += ADJACENT_HAZARD_PENALTY;
        }
        if (snap.getBlockLight(x, y, z) < 4) {
            penalty += LOW_LIGHT_PENALTY;
        }
        return penalty;
    }

    public static double dropPenalty(int dropBlocks, boolean landingWater) {
        if (landingWater) return 0.6 + dropBlocks * 0.1;
        if (dropBlocks <= 2) return dropBlocks * DROP_PER_BLOCK;
        if (dropBlocks == 3) return dropBlocks * DROP_PER_BLOCK + 1.4;
        return HARD_FALL_PENALTY + dropBlocks * 40.0;
    }
}
