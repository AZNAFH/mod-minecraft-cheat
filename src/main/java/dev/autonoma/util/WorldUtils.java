package dev.autonoma.util;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Spatial queries, hazard inspection, block lighting, and entity threat scanning.
 */
public final class WorldUtils {
    private static final Direction[] ALL_DIRS = Direction.values();

    private WorldUtils() {}

    public static String getBlockId(BlockState state) {
        if (state == null) return "minecraft:air";
        return Registries.BLOCK.getId(state.getBlock()).toString();
    }

    public static boolean isHazardBlock(BlockState state) {
        if (state == null) return false;
        Block b = state.getBlock();
        if (b == Blocks.LAVA || b == Blocks.FIRE || b == Blocks.SOUL_FIRE
                || b == Blocks.MAGMA_BLOCK || b == Blocks.CACTUS
                || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.POWDER_SNOW
                || b == Blocks.WITHER_ROSE || b == Blocks.COBWEB) {
            return true;
        }
        FluidState fs = state.getFluidState();
        return fs.isOf(Fluids.LAVA) || fs.isOf(Fluids.FLOWING_LAVA);
    }

    public static boolean isLava(ClientWorld world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return false;
        FluidState fs = world.getFluidState(pos);
        return fs.isOf(Fluids.LAVA) || fs.isOf(Fluids.FLOWING_LAVA) || world.getBlockState(pos).isOf(Blocks.LAVA);
    }

    public static boolean isWater(ClientWorld world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return false;
        FluidState fs = world.getFluidState(pos);
        return fs.isOf(Fluids.WATER) || fs.isOf(Fluids.FLOWING_WATER);
    }

    public static boolean isDangerousAdjacentFluid(ClientWorld world, BlockPos pos) {
        for (Direction d : ALL_DIRS) {
            if (d == Direction.DOWN) continue;
            BlockPos n = pos.offset(d);
            if (isLava(world, n) || isWater(world, n)) {
                return true;
            }
        }
        return false;
    }

    public static BlockPos findAdjacentFluid(ClientWorld world, BlockPos pos, boolean lavaOnly) {
        for (Direction d : ALL_DIRS) {
            BlockPos n = pos.offset(d);
            if (!SafeTickHelper.isChunkLoaded(world, n)) continue;
            if (isLava(world, n)) return n;
            if (!lavaOnly && isWater(world, n)) return n;
        }
        return null;
    }

    public static boolean isSolidStandable(ClientWorld world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || isHazardBlock(state)) return false;
        if (state.getBlock() instanceof FluidBlock) return false;
        return !state.getCollisionShape(world, pos).isEmpty();
    }

    public static boolean isPassable(ClientWorld world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (isHazardBlock(state)) return false;
        if (state.isAir()) return true;
        if (isWater(world, pos)) return true;
        return state.getCollisionShape(world, pos).isEmpty();
    }

    public static int getDropDepth(ClientWorld world, BlockPos feetPos, int maxCheck) {
        int drop = 0;
        BlockPos.Mutable m = new BlockPos.Mutable(feetPos.getX(), feetPos.getY() - 1, feetPos.getZ());
        while (drop <= maxCheck && m.getY() >= world.getBottomY()) {
            if (isSolidStandable(world, m)) {
                return drop;
            }
            if (isWater(world, m)) {
                return drop;
            }
            if (isLava(world, m)) {
                return maxCheck + 5;
            }
            drop++;
            m.move(Direction.DOWN);
        }
        return maxCheck + 5;
    }

    public static boolean isNearLedge(ClientWorld world, Vec3d playerPos) {
        BlockPos feet = BlockPos.ofFloored(playerPos);
        if (!isSolidStandable(world, feet.down())) {
            return getDropDepth(world, feet, 4) >= 3;
        }
        double fx = playerPos.x - Math.floor(playerPos.x);
        double fz = playerPos.z - Math.floor(playerPos.z);
        if (fx < 0.28 && getDropDepth(world, feet.west(), 4) >= 3) return true;
        if (fx > 0.72 && getDropDepth(world, feet.east(), 4) >= 3) return true;
        if (fz < 0.28 && getDropDepth(world, feet.north(), 4) >= 3) return true;
        if (fz > 0.72 && getDropDepth(world, feet.south(), 4) >= 3) return true;
        return false;
    }

    public static int getBlockLightLevel(ClientWorld world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return 15;
        return world.getLightLevel(LightType.BLOCK, pos);
    }

    public static boolean isBreakable(ClientWorld world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof FluidBlock) return false;
        float hardness = state.getHardness(world, pos);
        return hardness >= 0.0f && hardness < 45.0f;
    }

    public static boolean isMatureCrop(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) {
            return crop.isMature(state);
        }
        return state.isOf(Blocks.NETHER_WART)
                || state.isOf(Blocks.SUGAR_CANE)
                || state.isOf(Blocks.MELON)
                || state.isOf(Blocks.PUMPKIN);
    }

    public static List<BlockPos> findMatchingBlocks(ClientWorld world, BlockPos center, int radiusH, int radiusV,
                                                    List<String> targetPatterns, int maxResults) {
        List<BlockPos> found = new ArrayList<>();
        if (world == null || targetPatterns == null || targetPatterns.isEmpty()) return found;

        BlockPos.Mutable m = new BlockPos.Mutable();
        int minY = Math.max(world.getBottomY() + 1, center.getY() - radiusV);
        int maxY = Math.min(world.getTopYInclusive() - 1, center.getY() + radiusV);

        for (int dx = -radiusH; dx <= radiusH; dx++) {
            for (int dz = -radiusH; dz <= radiusH; dz++) {
                if (!world.isChunkLoaded((center.getX() + dx) >> 4, (center.getZ() + dz) >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    m.set(center.getX() + dx, y, center.getZ() + dz);
                    BlockState state = world.getBlockState(m);
                    if (state.isAir()) continue;
                    String id = getBlockId(state);
                    if (ItemFilter.matchesAny(id, targetPatterns)) {
                        found.add(m.toImmutable());
                        if (found.size() >= maxResults * 4) {
                            break;
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(center)));
        if (found.size() > maxResults) {
            return found.subList(0, maxResults);
        }
        return found;
    }

    public static HostileEntity findNearestThreat(ClientWorld world, PlayerEntity self, double radius) {
        if (world == null || self == null) return null;
        Box box = self.getBoundingBox().expand(radius);
        List<HostileEntity> list = world.getEntitiesByClass(HostileEntity.class, box,
                e -> e.isAlive() && e.distanceTo(self) <= radius && self.canSee(e));
        return list.stream().min(Comparator.comparingDouble(self::squaredDistanceTo)).orElse(null);
    }

    public static PlayerEntity findNearbyOtherPlayer(ClientWorld world, PlayerEntity self, double radius) {
        if (world == null || self == null) return null;
        for (PlayerEntity p : world.getPlayers()) {
            if (p != self && p.isAlive() && !p.isSpectator() && p.distanceTo(self) <= radius) {
                return p;
            }
        }
        return null;
    }

    public static boolean isEntityWithin(Entity entity, Vec3d origin, double radius) {
        return entity != null && entity.isAlive() && entity.getPos().squaredDistanceTo(origin) <= radius * radius;
    }

    public static double horizontalDistance(Vec3d a, Vec3d b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public static Direction bestPlacementFace(ClientWorld world, BlockPos placePos) {
        for (Direction d : ALL_DIRS) {
            BlockPos neighbor = placePos.offset(d);
            if (isSolidStandable(world, neighbor)) {
                return d;
            }
        }
        return null;
    }
}
