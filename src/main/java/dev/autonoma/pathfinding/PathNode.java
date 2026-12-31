package dev.autonoma.pathfinding;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * Compact A* graph node representing a player feet position and transition metadata.
 */
public final class PathNode implements Comparable<PathNode> {
    public final int x;
    public final int y;
    public final int z;
    public final long key;

    public double gCost;
    public double fCost;
    public PathNode parent;
    public MoveType moveType;
    public List<BlockPos> blocksToBreak;
    public BlockPos bridgePos;
    public boolean closed;

    public PathNode(int x, int y, int z, double gCost, double fCost, PathNode parent, MoveType moveType) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.key = packPos(x, y, z);
        this.gCost = gCost;
        this.fCost = fCost;
        this.parent = parent;
        this.moveType = moveType;
    }

    public BlockPos toBlockPos() {
        return new BlockPos(x, y, z);
    }

    public static long packPos(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    @Override
    public int compareTo(PathNode other) {
        int cmp = Double.compare(this.fCost, other.fCost);
        if (cmp != 0) return cmp;
        return Double.compare(other.gCost, this.gCost);
    }
}
