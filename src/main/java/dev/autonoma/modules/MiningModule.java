package dev.autonoma.modules;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotState;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.pathfinding.PathFollower;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.ItemFilter;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import dev.autonoma.util.WorldUtils;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Full Auto Mining, Area Quarry (Pos1-Pos2), Vein BFS Search, and Branch Strip-Mining.
 * Checks lava/water behind blocks, auto-plugs hazards, uses LOS + Gaussian reaction delay,
 * and auto-selects the fastest safe tool.
 */
public final class MiningModule implements AutomationModule {
    private final SurvivalSafeguardModule safeguard;

    private BlockPos activeTarget = null;
    private final Deque<BlockPos> veinQueue = new ArrayDeque<>();
    private final Set<BlockPos> skippedTargets = new HashSet<>();
    private boolean finished = false;
    private int minedTotal = 0;

    // Strip-mining state
    private BlockPos stripOrigin = null;
    private Direction stripMainDir = Direction.NORTH;
    private int stripMainStep = 0;
    private int stripBranchIndex = 0;
    private int stripBranchStep = 0;
    private boolean inBranch = false;

    public MiningModule(SurvivalSafeguardModule safeguard) {
        this.safeguard = safeguard;
    }

    @Override
    public String getId() {
        return "mining";
    }

    @Override
    public BotState getPrimaryState() {
        return BotState.MINING;
    }

    @Override
    public void start(Minecraft client, BotConfig config, BotContext ctx) {
        activeTarget = null;
        veinQueue.clear();
        skippedTargets.clear();
        finished = false;
        minedTotal = ctx.minedCounters.getOrDefault("mining_blocks", 0);

        if (SafeTickHelper.isInWorld(client)) {
            stripOrigin = client.player.blockPosition().immutable();
            stripMainDir = client.player.getDirection();
            stripMainStep = 1;
            stripBranchIndex = 0;
            stripBranchStep = 0;
            inBranch = false;
        }
        AutonomaLog.info("MiningModule dimulai (" + config.miningMode + ")");
    }

    @Override
    public void stop(Minecraft client, BotContext ctx, HumanInputDriver input) {
        activeTarget = null;
        input.mineBlockTick(client, null, null, false);
    }

    @Override
    public boolean isFinished() {
        return finished;
    }

    @Override
    public BlockPos getActiveTargetPos() {
        return activeTarget;
    }

    @Override
    public boolean tick(Minecraft client, BotConfig config, BotContext ctx,
                        PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client) || finished) return false;

        // If returning from storage chain, navigate back to checkpoint first
        if (ctx.returnCheckpoint != null && config.autoReturnToCheckpoint) {
            double dist = client.player.position().distanceTo(Vec3.atCenterOf(ctx.returnCheckpoint));
            if (dist > 3.2) {
                ctx.state = BotState.WALKING;
                ctx.statusText = "Kembali ke titik mining";
                ctx.distanceToTarget = dist;
                if (!ctx.returnCheckpoint.equals(follower.getActiveGoal())) {
                    follower.requestGoal(client, config, ctx.returnCheckpoint, 2.5, true, true);
                }
                follower.tick(client, config, camera, input);
                return true;
            }
            ctx.returnCheckpoint = null;
            follower.clear(client, input);
        }

        // Select next target if none or already mined
        if (activeTarget == null || !isStillValidTarget(client, config, activeTarget)) {
            if (activeTarget != null && client.level.getBlockState(activeTarget).isAir()) {
                minedTotal++;
                ctx.incrementMined("mining_blocks");
                if (config.miningMode == BotConfig.MiningMode.VEIN_SEARCH || config.miningMode == BotConfig.MiningMode.STRIP_MINE) {
                    enqueueAdjacentMatchingOres(client, config, activeTarget);
                }
            }
            activeTarget = pickNextTarget(client, config);
            if (activeTarget != null) {
                input.triggerReactionDelay(config.naturalSpeed, 180.0, 65.0);
                follower.clear(client, input);
            } else {
                finished = true;
                ctx.statusText = "Selesai";
                SafeTickHelper.sendChat(client, "Area / target mining selesai. Total blok: " + minedTotal, ChatFormatting.GREEN);
                return false;
            }
        }

        ctx.state = BotState.MINING;
        ctx.progressText = "Ditambang: " + minedTotal + " blok";
        double dist = client.player.getEyePosition().distanceTo(Vec3.atCenterOf(activeTarget));
        ctx.distanceToTarget = dist;

        // Hazard protection behind block BEFORE breaking it
        if (config.plugLavaWater && WorldUtils.isDangerousAdjacentFluid(client.level, activeTarget)) {
            BlockPos fluidPos = WorldUtils.findAdjacentFluid(client.level, activeTarget, false);
            if (fluidPos != null && WorldUtils.isLava(client.level, fluidPos)) {
                skippedTargets.add(activeTarget.immutable());
                AutonomaLog.warn("Melewati blok bersebelahan lava di " + activeTarget.toShortString());
                activeTarget = null;
                return false;
            }
            if (fluidPos != null && safeguard.tryPlugBlock(client, config, camera, input, fluidPos)) {
                ctx.statusText = "Menutup cairan";
                return false;
            }
        }

        // Walk closer if out of reach or lacking line-of-sight
        boolean hasLos = RaytraceTagger.hasLineOfSight(client, activeTarget);
        if (dist > 4.6 || !hasLos) {
            ctx.statusText = "Menuju " + WorldUtils.getBlockId(client.level.getBlockState(activeTarget)).replace("minecraft:", "");
            if (!activeTarget.equals(follower.getActiveGoal())) {
                follower.requestGoal(client, config, activeTarget, 3.2, true, true);
            }
            PathFollower.FollowState fs = follower.tick(client, config, camera, input);
            if (fs == PathFollower.FollowState.FAILED) {
                skippedTargets.add(activeTarget.immutable());
                activeTarget = null;
            }
            return fs == PathFollower.FollowState.WALKING;
        }

        // In reach & LOS confirmed: stop moving, switch best tool, smoothly aim & mine
        follower.clear(client, input);
        input.stopMovement(client);
        BlockState state = client.level.getBlockState(activeTarget);
        int toolInv = InventoryHelper.findBestToolSlot(
                client.player.getInventory(), state, config.minDurabilityGuard, config.durabilityGuardEnabled);
        if (toolInv >= 0) {
            int hb = InventoryHelper.ensureInHotbar(client, toolInv, InventoryHelper.getSelectedHotbarSlot(client.player.getInventory()));
            input.trySelectHotbarSlot(client, hb, config.naturalSpeed);
        }

        Vec3 aim = Vec3.atCenterOf(activeTarget);
        camera.setTarget(client, aim, false);
        ctx.statusText = "Menambang " + WorldUtils.getBlockId(state).replace("minecraft:", "");

        if (input.isReactionReady() && camera.isLookingAt(client, aim, 16.0f)) {
            Direction face = Direction.getNearest(
                    (int) Math.round(client.player.getEyePosition().x - aim.x),
                    (int) Math.round(client.player.getEyePosition().y - aim.y),
                    (int) Math.round(client.player.getEyePosition().z - aim.z),
                    Direction.UP
            );
            input.mineBlockTick(client, activeTarget, face, true);
        } else {
            input.mineBlockTick(client, null, null, false);
        }
        return false;
    }

    private BlockPos pickNextTarget(Minecraft client, BotConfig config) {
        // 1. Drain vein BFS queue first
        while (!veinQueue.isEmpty()) {
            BlockPos next = veinQueue.poll();
            if (isStillValidTarget(client, config, next)) {
                return next;
            }
        }

        return switch (config.miningMode) {
            case VEIN_SEARCH -> {
                List<BlockPos> found = WorldUtils.findMatchingBlocks(
                        client.level, client.player.blockPosition(),
                        config.mineSearchRadius, Math.min(18, config.mineSearchRadius),
                        config.miningTargets, 24);
                for (BlockPos bp : found) {
                    if (!skippedTargets.contains(bp) && WorldUtils.isBreakable(client.level, bp)) {
                        yield bp;
                    }
                }
                yield null;
            }
            case AREA_QUARRY -> pickNextQuarryBlock(client, config);
            case STRIP_MINE -> pickNextStripMineBlock(client, config);
        };
    }

    private BlockPos pickNextQuarryBlock(Minecraft client, BotConfig config) {
        if (config.areaPos1 == null || config.areaPos2 == null) {
            SafeTickHelper.sendThrottledChat(client, "quarry_nopos", 5000L,
                    "Area Pos1 & Pos2 belum ditandai dengan crosshair [G]!", ChatFormatting.YELLOW);
            return null;
        }
        int minX = Math.min(config.areaPos1.x, config.areaPos2.x);
        int maxX = Math.max(config.areaPos1.x, config.areaPos2.x);
        int minY = Math.min(config.areaPos1.y, config.areaPos2.y);
        int maxY = Math.max(config.areaPos1.y, config.areaPos2.y);
        int minZ = Math.min(config.areaPos1.z, config.areaPos2.z);
        int maxZ = Math.max(config.areaPos1.z, config.areaPos2.z);

        BlockPos playerPos = client.player.blockPosition();
        // Top-down layer scan keeps player standing solidly
        for (int y = maxY; y >= minY; y--) {
            BlockPos closest = null;
            double bestSq = Double.MAX_VALUE;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos bp = new BlockPos(x, y, z);
                    if (skippedTargets.contains(bp)) continue;
                    if (!SafeTickHelper.isChunkLoaded(client.level, bp)) continue;
                    BlockState st = client.level.getBlockState(bp);
                    if (st.isAir() || WorldUtils.isHazardBlock(st) || !WorldUtils.isBreakable(client.level, bp)) continue;
                    double sq = bp.distSqr(playerPos);
                    if (sq < bestSq) {
                        bestSq = sq;
                        closest = bp;
                    }
                }
            }
            if (closest != null) return closest;
        }
        return null;
    }

    private BlockPos pickNextStripMineBlock(Minecraft client, BotConfig config) {
        if (stripOrigin == null) return null;
        // Opportunistic visible ore vein scan near tunnel
        List<BlockPos> nearbyOres = WorldUtils.findMatchingBlocks(
                client.level, client.player.blockPosition(), 5, 4, config.miningTargets, 8);
        for (BlockPos ore : nearbyOres) {
            if (!skippedTargets.contains(ore) && WorldUtils.isBreakable(client.level, ore)) {
                return ore;
            }
        }

        int spacing = Math.max(2, config.stripSpacing);
        int branchLen = Math.max(4, config.stripBranchLength);

        for (int guard = 0; guard < 200; guard++) {
            BlockPos base;
            if (!inBranch) {
                base = stripOrigin.relative(stripMainDir, stripMainStep);
            } else {
                Direction side = (stripBranchIndex % 2 == 0) ? stripMainDir.getClockWise() : stripMainDir.getCounterClockWise();
                int mainAnchor = ((stripBranchIndex / 2) + 1) * spacing;
                base = stripOrigin.relative(stripMainDir, mainAnchor).relative(side, stripBranchStep);
            }

            BlockPos head = base.above();
            if (!skippedTargets.contains(head) && WorldUtils.isBreakable(client.level, head)) {
                return head;
            }
            if (!skippedTargets.contains(base) && WorldUtils.isBreakable(client.level, base)) {
                return base;
            }

            if (!inBranch) {
                if (stripMainStep % spacing == 0 && stripMainStep > 0) {
                    inBranch = true;
                    stripBranchStep = 1;
                } else {
                    stripMainStep++;
                }
            } else {
                stripBranchStep++;
                if (stripBranchStep > branchLen) {
                    inBranch = false;
                    stripBranchIndex++;
                    if (stripBranchIndex % 2 == 0) {
                        stripMainStep++;
                    }
                }
            }
        }
        return null;
    }

    private void enqueueAdjacentMatchingOres(Minecraft client, BotConfig config, BlockPos origin) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (skippedTargets.contains(p) || veinQueue.contains(p)) continue;
                    if (!SafeTickHelper.isChunkLoaded(client.level, p)) continue;
                    String id = WorldUtils.getBlockId(client.level.getBlockState(p));
                    if (ItemFilter.matchesAny(id, config.miningTargets)) {
                        veinQueue.add(p);
                    }
                }
            }
        }
    }

    private boolean isStillValidTarget(Minecraft client, BotConfig config, BlockPos pos) {
        if (pos == null || skippedTargets.contains(pos) || !SafeTickHelper.isChunkLoaded(client.level, pos)) {
            return false;
        }
        BlockState st = client.level.getBlockState(pos);
        if (st.isAir() || WorldUtils.isHazardBlock(st) || !WorldUtils.isBreakable(client.level, pos)) {
            return false;
        }
        if (config.miningMode == BotConfig.MiningMode.VEIN_SEARCH) {
            return ItemFilter.matchesAny(WorldUtils.getBlockId(st), config.miningTargets);
        }
        return true;
    }
}
