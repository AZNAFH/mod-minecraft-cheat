package dev.autonoma.util;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Objects;

/**
 * Immutable serializable coordinate DTO used in JSON configs and cross-thread snapshots.
 */
public final class BlockPosKey {
    public int x;
    public int y;
    public int z;
    public String dimension;

    public BlockPosKey() {
        this.dimension = "minecraft:overworld";
    }

    public BlockPosKey(int x, int y, int z, String dimension) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dimension = dimension == null || dimension.isEmpty() ? "minecraft:overworld" : dimension;
    }

    public static BlockPosKey of(BlockPos pos, String dimension) {
        return new BlockPosKey(pos.getX(), pos.getY(), pos.getZ(), dimension);
    }

    public BlockPos toBlockPos() {
        return new BlockPos(x, y, z);
    }

    public Vec3d toCenterVec() {
        return new Vec3d(x + 0.5, y + 0.5, z + 0.5);
    }

    public double distanceTo(BlockPos other) {
        double dx = (x + 0.5) - (other.getX() + 0.5);
        double dy = (y + 0.5) - (other.getY() + 0.5);
        double dz = (z + 0.5) - (other.getZ() + 0.5);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public double distanceTo(Vec3d pos) {
        double dx = (x + 0.5) - pos.x;
        double dy = (y + 0.5) - pos.y;
        double dz = (z + 0.5) - pos.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public boolean sameDimension(String otherDim) {
        return Objects.equals(this.dimension, otherDim);
    }

    public String toShortString() {
        return x + ", " + y + ", " + z;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BlockPosKey that)) return false;
        return x == that.x && y == that.y && z == that.z && Objects.equals(dimension, that.dimension);
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, z, dimension);
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ", " + z + ") [" + dimension + "]";
    }
}
