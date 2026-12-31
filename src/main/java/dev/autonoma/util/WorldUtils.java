package dev.autonoma.util;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LightLayer;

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
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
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
        return fs.is(Fluids.LAVA) || fs.is(Fluids.FLOWING_LAVA);
    }

    public static boolean isLava(ClientLevel world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return false;
        FluidState fs = world.getFluidState(pos);
        return fs.is(Fluids.LAVA) || fs.is(Fluids.FLOWING_LAVA) || world.getBlockState(pos).is(Blocks.LAVA);
    }

    public static boolean isWater(ClientLevel world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return false;
        FluidState fs = world.getFluidState(pos);
        return fs.is(Fluids.WATER) || fs.is(Fluids.FLOWING_WATER);
    }

    public static boolean isDangerousAdjacentFluid(ClientLevel world, BlockPos pos) {
        for (Direction d : ALL_DIRS) {
            if (d == Direction.DOWN) continue;
            BlockPos n = pos.relative(d);
            if (isLava(world, n) || isWater(world, n)) {
                return true;
            }
        }
        return false;
    }

    public static BlockPos findAdjacentFluid(ClientLevel world, BlockPos pos, boolean lavaOnly) {
        for (Direction d : ALL_DIRS) {
            BlockPos n = pos.relative(d);
            if (!SafeTickHelper.isChunkLoaded(world, n)) continue;
            if (isLava(world, n)) return n;
            if (!lavaOnly && isWater(world, n)) return n;
        }
        return null;
    }

    public static boolean isSolidStandable(ClientLevel world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || isHazardBlock(state)) return false;
        if (state.getBlock() instanceof LiquidBlock) return false;
        return !state.getCollisionShape(world, pos).isEmpty();
    }

    public static boolean isPassable(ClientLevel world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (isHazardBlock(state)) return false;
        if (state.isAir()) return true;
        if (isWater(world, pos)) return true;
        return state.getCollisionShape(world, pos).isEmpty();
    }

    public static int getDropDepth(ClientLevel world, BlockPos feetPos, int maxCheck) {
        int drop = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(feetPos.getX(), feetPos.getY() - 1, feetPos.getZ());
        while (drop <= maxCheck && m.getY() >= world.getMinY()) {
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

    public static boolean isNearLedge(ClientLevel world, Vec3 playerPos) {
        BlockPos feet = BlockPos.containing(playerPos);
        if (!isSolidStandable(world, feet.below())) {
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

    public static int getBlockLightLevel(ClientLevel world, BlockPos pos) {
        if (world == null || !SafeTickHelper.isChunkLoaded(world, pos)) return 15;
        return world.getBrightness(LightLayer.BLOCK, pos);
    }

    public static boolean isBreakable(ClientLevel world, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(world, pos)) return false;
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof LiquidBlock) return false;
        float hardness = state.getDestroySpeed(world, pos);
        return hardness >= 0.0f && hardness < 45.0f;
    }

    public static boolean isMatureCrop(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        return state.is(Blocks.NETHER_WART)
                || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.MELON)
                || state.is(Blocks.PUMPKIN);
    }

    public static List<BlockPos> findMatchingBlocks(ClientLevel world, BlockPos center, int radiusH, int radiusV,
                                                    List<String> targetPatterns, int maxResults) {
        List<BlockPos> found = new ArrayList<>();
        if (world == null || targetPatterns == null || targetPatterns.isEmpty()) return found;

        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int minY = Math.max(world.getMinY() + 1, center.getY() - radiusV);
        int maxY = Math.min(world.getMaxY() - 2, center.getY() + radiusV);

        for (int dx = -radiusH; dx <= radiusH; dx++) {
            for (int dz = -radiusH; dz <= radiusH; dz++) {
                if (!world.hasChunk((center.getX() + dx) >> 4, (center.getZ() + dz) >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    m.set(center.getX() + dx, y, center.getZ() + dz);
                    BlockState state = world.getBlockState(m);
                    if (state.isAir()) continue;
                    String id = getBlockId(state);
                    if (ItemFilter.matchesAny(id, targetPatterns)) {
                        found.add(m.immutable());
                        if (found.size() >= maxResults * 4) {
                            break;
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
        if (found.size() > maxResults) {
            return found.subList(0, maxResults);
        }
        return found;
    }

    public static Monster findNearestThreat(ClientLevel world, Player self, double radius) {
        if (world == null || self == null) return null;
        AABB box = self.getBoundingBox().inflate(radius);
        List<Monster> list = world.getEntitiesOfClass(Monster.class, box,
                e -> e.isAlive() && e.distanceTo(self) <= radius && self.hasLineOfSight(e));
        return list.stream().min(Comparator.comparingDouble(self::distanceToSqr)).orElse(null);
    }

    public static Player findNearbyOtherPlayer(ClientLevel world, Player self, double radius) {
        if (world == null || self == null) return null;
        for (Player p : world.players()) {
            if (p != self && p.isAlive() && !p.isSpectator() && p.distanceTo(self) <= radius) {
                return p;
            }
        }
        return null;
    }

    public static boolean isEntityWithin(Entity entity, Vec3 origin, double radius) {
        return entity != null && entity.isAlive() && entity.position().distanceToSqr(origin) <= radius * radius;
    }

    public static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public static Direction bestPlacementFace(ClientLevel world, BlockPos placePos) {
        for (Direction d : ALL_DIRS) {
            BlockPos neighbor = placePos.relative(d);
            if (isSolidStandable(world, neighbor)) {
                return d;
            }
        }
        return null;
    }
}
