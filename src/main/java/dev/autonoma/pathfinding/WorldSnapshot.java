package dev.autonoma.pathfinding;

import dev.autonoma.util.SafeTickHelper;
import dev.autonoma.util.WorldUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;

/**
 * Thread-safe bounded snapshot of block navigation metadata captured on the main client thread.
 * Prevents off-thread reads of mutable Minecraft chunk containers and eliminates ConcurrentModificationException.
 */
public final class WorldSnapshot {
    public static final byte FLAG_SOLID = 1;
    public static final byte FLAG_PASSABLE = 2;
    public static final byte FLAG_HAZARD = 4;
    public static final byte FLAG_WATER = 8;
    public static final byte FLAG_CLIMBABLE = 16;
    public static final byte FLAG_DOOR = 32;
    public static final byte FLAG_BREAKABLE = 64;
    public static final byte FLAG_LOADED = (byte) 128;

    public final int minX, minY, minZ;
    public final int maxX, maxY, maxZ;
    public final int sizeX, sizeY, sizeZ;
    public final int worldBottomY;
    public final long capturedAtMs;

    private final byte[] flags;
    private final float[] hardness;
    private final byte[] light;

    private WorldSnapshot(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int worldBottomY) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        this.sizeX = (maxX - minX) + 1;
        this.sizeY = (maxY - minY) + 1;
        this.sizeZ = (maxZ - minZ) + 1;
        this.worldBottomY = worldBottomY;
        this.capturedAtMs = System.currentTimeMillis();

        int total = sizeX * sizeY * sizeZ;
        this.flags = new byte[total];
        this.hardness = new float[total];
        this.light = new byte[total];
    }

    /**
     * Captures a compact bounding volume covering start & goal plus padding on the main thread.
     * Volume is capped gracefully to prevent FPS spikes or excessive RAM allocation.
     */
    public static WorldSnapshot capture(ClientLevel world, BlockPos start, BlockPos goal, int padH, int padV) {
        int clampedPadH = Math.min(20, Math.max(8, padH));
        int clampedPadV = Math.min(14, Math.max(6, padV));

        int minX = Math.min(start.getX(), goal.getX()) - clampedPadH;
        int maxX = Math.max(start.getX(), goal.getX()) + clampedPadH;
        int minZ = Math.min(start.getZ(), goal.getZ()) - clampedPadH;
        int maxZ = Math.max(start.getZ(), goal.getZ()) + clampedPadH;
        int minY = Math.max(world.getMinY(), Math.min(start.getY(), goal.getY()) - clampedPadV);
        int maxY = Math.min(world.getMaxY() - 1, Math.max(start.getY(), goal.getY()) + clampedPadV);

        // Enforce maximum horizontal span (~96x96) to stay fast & bounded in memory
        int centerX = (start.getX() + goal.getX()) / 2;
        int centerZ = (start.getZ() + goal.getZ()) / 2;
        int maxSpan = 48;
        if (maxX - minX > maxSpan * 2) {
            minX = centerX - maxSpan;
            maxX = centerX + maxSpan;
        }
        if (maxZ - minZ > maxSpan * 2) {
            minZ = centerZ - maxSpan;
            maxZ = centerZ + maxSpan;
        }
        if (maxY - minY > 44) {
            int cy = (start.getY() + goal.getY()) / 2;
            minY = Math.max(world.getMinY(), cy - 22);
            maxY = Math.min(world.getMaxY() - 1, cy + 22);
        }

        WorldSnapshot snap = new WorldSnapshot(minX, minY, minZ, maxX, maxY, maxZ, world.getMinY());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                boolean loaded = world.hasChunk(x >> 4, z >> 4);
                if (!loaded) continue;
                for (int y = minY; y <= maxY; y++) {
                    m.set(x, y, z);
                    BlockState state = world.getBlockState(m);
                    int idx = snap.index(x, y, z);
                    byte f = FLAG_LOADED;

                    Block b = state.getBlock();
                    FluidState fs = state.getFluidState();
                    boolean isLava = fs.is(Fluids.LAVA) || fs.is(Fluids.FLOWING_LAVA) || b == Blocks.LAVA;
                    boolean isWater = fs.is(Fluids.WATER) || fs.is(Fluids.FLOWING_WATER);

                    if (isLava || WorldUtils.isHazardBlock(state)) {
                        f |= FLAG_HAZARD;
                    }
                    if (isWater) {
                        f |= FLAG_WATER | FLAG_PASSABLE;
                    }
                    if (b instanceof LadderBlock || b instanceof VineBlock || b == Blocks.SCAFFOLDING) {
                        f |= FLAG_CLIMBABLE | FLAG_PASSABLE;
                    }
                    if (b instanceof DoorBlock) {
                        f |= FLAG_DOOR | FLAG_PASSABLE;
                    }
                    if (state.isAir()) {
                        f |= FLAG_PASSABLE;
                    } else if (!(b instanceof LiquidBlock)) {
                        boolean hasCollision = !state.getCollisionShape(world, m).isEmpty();
                        if (hasCollision && (f & FLAG_HAZARD) == 0) {
                            f |= FLAG_SOLID;
                        } else if ((f & FLAG_HAZARD) == 0) {
                            f |= FLAG_PASSABLE;
                        }
                        float h = state.getDestroySpeed(world, m);
                        if (h >= 0.0f && h < 45.0f) {
                            f |= FLAG_BREAKABLE;
                            snap.hardness[idx] = h;
                        } else {
                            snap.hardness[idx] = 999.0f;
                        }
                    } else {
                        snap.hardness[idx] = 999.0f;
                    }

                    snap.flags[idx] = f;
                    snap.light[idx] = (byte) world.getBrightness(LightLayer.BLOCK, m);
                }
            }
        }
        return snap;
    }

    public boolean inBounds(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    private int index(int x, int y, int z) {
        return ((x - minX) * sizeZ + (z - minZ)) * sizeY + (y - minY);
    }

    public byte getFlags(int x, int y, int z) {
        if (!inBounds(x, y, z)) return 0;
        return flags[index(x, y, z)];
    }

    public boolean isLoaded(int x, int y, int z) {
        return (getFlags(x, y, z) & FLAG_LOADED) != 0;
    }

    public boolean isSolid(int x, int y, int z) {
        return (getFlags(x, y, z) & FLAG_SOLID) != 0;
    }

    public boolean isPassable(int x, int y, int z) {
        byte f = getFlags(x, y, z);
        return (f & FLAG_LOADED) != 0 && (f & FLAG_PASSABLE) != 0 && (f & FLAG_HAZARD) == 0;
    }

    public boolean isHazard(int x, int y, int z) {
        return (getFlags(x, y, z) & FLAG_HAZARD) != 0;
    }

    public boolean isWater(int x, int y, int z) {
        return (getFlags(x, y, z) & FLAG_WATER) != 0;
    }

    public boolean isClimbable(int x, int y, int z) {
        return (getFlags(x, y, z) & FLAG_CLIMBABLE) != 0;
    }

    public boolean isBreakable(int x, int y, int z) {
        byte f = getFlags(x, y, z);
        return (f & FLAG_BREAKABLE) != 0 && (f & FLAG_HAZARD) == 0;
    }

    public float getHardness(int x, int y, int z) {
        if (!inBounds(x, y, z)) return 999.0f;
        return hardness[index(x, y, z)];
    }

    public int getBlockLight(int x, int y, int z) {
        if (!inBounds(x, y, z)) return 8;
        return light[index(x, y, z)] & 0xFF;
    }

    public boolean hasAdjacentHazard(int x, int y, int z) {
        return isHazard(x + 1, y, z) || isHazard(x - 1, y, z)
                || isHazard(x, y, z + 1) || isHazard(x, y, z - 1)
                || isHazard(x, y + 1, z) || isHazard(x, y - 1, z);
    }

    /**
     * Checks whether a previously computed path still holds against live client world mutations
     * (falling gravel/sand, placed blocks, closed hazards, unloaded chunks).
     */
    public static boolean isPathStillValid(ClientLevel world, java.util.List<PathNode> nodes, int fromIndex) {
        if (world == null || nodes == null || fromIndex >= nodes.size()) return false;
        int end = Math.min(nodes.size(), fromIndex + 10);
        for (int i = fromIndex; i < end; i++) {
            PathNode n = nodes.get(i);
            BlockPos p = n.toBlockPos();
            if (!SafeTickHelper.isChunkLoaded(world, p)) return false;
            if (WorldUtils.isHazardBlock(world.getBlockState(p))
                    || WorldUtils.isHazardBlock(world.getBlockState(p.above()))
                    || WorldUtils.isHazardBlock(world.getBlockState(p.below()))) {
                return false;
            }
            if (n.moveType != MoveType.BREAK_THROUGH && n.moveType != MoveType.BRIDGE && n.moveType != MoveType.PILLAR) {
                if (!WorldUtils.isPassable(world, p) || !WorldUtils.isPassable(world, p.above())) {
                    return false;
                }
            }
        }
        return true;
    }
}
