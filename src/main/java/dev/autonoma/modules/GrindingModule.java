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
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Auto Grinding & Farming module:
 * harvests target blocks/crops, picks up nearby dropped ItemEntities safely,
 * auto-replants saplings/seeds, and counts inventory + optionally cached chests.
 */
public final class GrindingModule implements AutomationModule {
    private int goalIndex = 0;
    private BlockPos activeTarget = null;
    private BlockPos pendingReplantPos = null;
    private String pendingReplantBlockId = null;
    private final Set<BlockPos> skipped = new HashSet<>();
    private boolean finished = false;

    @Override
    public String getId() {
        return "grinding";
    }

    @Override
    public BotState getPrimaryState() {
        return BotState.GRINDING;
    }

    @Override
    public void start(Minecraft client, BotConfig config, BotContext ctx) {
        goalIndex = 0;
        activeTarget = null;
        pendingReplantPos = null;
        pendingReplantBlockId = null;
        skipped.clear();
        finished = config.grindGoals.isEmpty();
        AutonomaLog.info("GrindingModule dimulai (" + config.grindGoals.size() + " target).");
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

        // Return to checkpoint after storage dump
        if (ctx.returnCheckpoint != null && config.autoReturnToCheckpoint) {
            double d = client.player.position().distanceTo(Vec3.atCenterOf(ctx.returnCheckpoint));
            if (d > 3.5) {
                ctx.state = BotState.WALKING;
                ctx.statusText = "Kembali ke area grinding";
                ctx.distanceToTarget = d;
                if (!ctx.returnCheckpoint.equals(follower.getActiveGoal())) {
                    follower.requestGoal(client, config, ctx.returnCheckpoint, 2.5, true, true);
                }
                follower.tick(client, config, camera, input);
                return true;
            }
            ctx.returnCheckpoint = null;
            follower.clear(client, input);
        }

        if (goalIndex >= config.grindGoals.size()) {
            finished = true;
            ctx.statusText = "Target selesai";
            return false;
        }

        BotConfig.GrindGoal goal = config.grindGoals.get(goalIndex);
        int currentCount = countProgress(client, config, ctx, goal.itemId);
        String niceName = goal.itemId.replace("minecraft:", "").replace("_", " ");
        ctx.progressText = niceName + ": " + currentCount + "/" + goal.targetAmount;
        ctx.state = BotState.GRINDING;

        if (currentCount >= goal.targetAmount) {
            SafeTickHelper.sendChat(client, "Target grinding tercapai: " + niceName + " (" + currentCount + ")", ChatFormatting.GREEN);
            goalIndex++;
            activeTarget = null;
            if (goalIndex >= config.grindGoals.size()) {
                finished = true;
            }
            return false;
        }

        // Step 1: Auto-replant sapling/seed if previous harvest left fertile ground
        if (config.autoReplant && pendingReplantPos != null && pendingReplantBlockId != null) {
            if (handleReplant(client, config, camera, input)) {
                ctx.statusText = "Menanam ulang";
                return false;
            }
        }

        // Step 2: Walk over nearby dropped ItemEntities matching goal within safe radius
        ItemEntity drop = findNearestMatchingDrop(client, goal.itemId, config.itemPickupRadius);
        if (drop != null && InventoryHelper.countEmptyMainSlots(client.player.getInventory()) > 0) {
            double dist = client.player.distanceTo(drop);
            if (dist > 1.2) {
                activeTarget = drop.blockPosition();
                ctx.statusText = "Mengambil drop";
                ctx.distanceToTarget = dist;
                follower.requestGoal(client, config, activeTarget, 1.0, false, false);
                follower.tick(client, config, camera, input);
                return true;
            }
        }

        // Step 3: Locate nearest source block / mature crop
        if (activeTarget == null || !isTargetSourceValid(client, goal.itemId, activeTarget)) {
            if (activeTarget != null && client.level.getBlockState(activeTarget).isAir()) {
                pendingReplantPos = activeTarget.immutable();
                pendingReplantBlockId = goal.itemId;
            }
            activeTarget = findNearestSource(client, goal.itemId);
            if (activeTarget == null) {
                ctx.statusText = "Mencari sumber " + niceName;
                SafeTickHelper.sendThrottledChat(client, "grind_none_" + goal.itemId, 8000L,
                        "Belum menemukan sumber blok untuk: " + niceName, ChatFormatting.YELLOW);
                return false;
            }
            input.triggerReactionDelay(config.naturalSpeed, 160.0, 60.0);
            follower.clear(client, input);
        }

        double dist = client.player.getEyePosition().distanceTo(Vec3.atCenterOf(activeTarget));
        ctx.distanceToTarget = dist;
        boolean hasLos = RaytraceTagger.hasLineOfSight(client, activeTarget);

        if (dist > 4.5 || !hasLos) {
            ctx.statusText = "Menuju " + niceName;
            if (!activeTarget.equals(follower.getActiveGoal())) {
                follower.requestGoal(client, config, activeTarget, 3.0, true, false);
            }
            PathFollower.FollowState fs = follower.tick(client, config, camera, input);
            if (fs == PathFollower.FollowState.FAILED) {
                skipped.add(activeTarget.immutable());
                activeTarget = null;
            }
            return fs == PathFollower.FollowState.WALKING;
        }

        // Break/harvest naturally
        follower.clear(client, input);
        input.stopMovement(client);
        BlockState st = client.level.getBlockState(activeTarget);
        int toolInv = InventoryHelper.findBestToolSlot(
                client.player.getInventory(), st, config.minDurabilityGuard, config.durabilityGuardEnabled);
        if (toolInv >= 0) {
            int hb = InventoryHelper.ensureInHotbar(client, toolInv, InventoryHelper.getSelectedHotbarSlot(client.player.getInventory()));
            input.trySelectHotbarSlot(client, hb, config.naturalSpeed);
        }
        Vec3 aim = Vec3.atCenterOf(activeTarget);
        camera.setTarget(client, aim, false);
        ctx.statusText = "Memanen " + niceName;
        if (input.isReactionReady() && camera.isLookingAt(client, aim, 18.0f)) {
            input.mineBlockTick(client, activeTarget, Direction.UP, true);
        } else {
            input.mineBlockTick(client, null, null, false);
        }
        return false;
    }

    private boolean handleReplant(Minecraft client, BotConfig config,
                                  SpringCameraController camera, HumanInputDriver input) {
        BlockPos pos = pendingReplantPos;
        if (!SafeTickHelper.isChunkLoaded(client.level, pos) || !client.level.getBlockState(pos).isAir()) {
            pendingReplantPos = null;
            return false;
        }
        BlockPos ground = pos.below();
        if (!WorldUtils.isSolidStandable(client.level, ground)) {
            pendingReplantPos = null;
            return false;
        }
        int seedSlot = InventoryHelper.findReplantSlotForBlock(client.player.getInventory(), pendingReplantBlockId);
        if (seedSlot < 0) {
            pendingReplantPos = null;
            return false;
        }
        if (client.player.getEyePosition().distanceTo(Vec3.atCenterOf(ground)) > 4.6) {
            pendingReplantPos = null;
            return false;
        }
        int hb = InventoryHelper.ensureInHotbar(client, seedSlot, InventoryHelper.findBestSwapHotbarSlot(client.player.getInventory()));
        if (input.trySelectHotbarSlot(client, hb, config.naturalSpeed)) {
            Vec3 aim = Vec3.atCenterOf(ground).add(0, 0.5, 0);
            camera.setTarget(client, aim, false);
            if (camera.isLookingAt(client, aim, 20.0f)) {
                input.placeOrInteractBlock(client, new BlockHitResult(aim, Direction.UP, ground, false), config.naturalSpeed);
                pendingReplantPos = null;
            }
        }
        return true;
    }

    private int countProgress(Minecraft client, BotConfig config, BotContext ctx, String itemPattern) {
        int inv = InventoryHelper.countItemByPattern(client.player.getInventory(), itemPattern);
        int stored = config.countStoredInChests ? ctx.chestCachedCounts.getOrDefault(itemPattern, 0) : 0;
        return inv + stored;
    }

    private ItemEntity findNearestMatchingDrop(Minecraft client, String goalPattern, double radius) {
        AABB box = client.player.getBoundingBox().inflate(radius);
        List<ItemEntity> items = client.level.getEntitiesOfClass(ItemEntity.class, box,
                e -> e.isAlive() && ItemFilter.matchesPattern(ItemFilter.getItemId(e.getItem()), goalPattern));
        return items.stream().min(Comparator.comparingDouble(client.player::squaredDistanceTo)).orElse(null);
    }

    private BlockPos findNearestSource(Minecraft client, String itemId) {
        // Map common derived drops back to block IDs when appropriate
        String blockPattern = itemId;
        if (itemId.equals("minecraft:cobblestone")) blockPattern = "minecraft:stone";
        else if (itemId.equals("minecraft:cobbled_deepslate")) blockPattern = "minecraft:deepslate";

        List<BlockPos> matches = WorldUtils.findMatchingBlocks(
                client.level, client.player.blockPosition(), 24, 14, List.of(blockPattern, itemId), 20);
        for (BlockPos bp : matches) {
            if (skipped.contains(bp)) continue;
            BlockState st = client.level.getBlockState(bp);
            if (st.getBlock() instanceof CropBlock crop && !crop.isMaxAge(st)) {
                continue;
            }
            if (WorldUtils.isBreakable(client.level, bp)) {
                return bp;
            }
        }
        return null;
    }

    private boolean isTargetSourceValid(Minecraft client, String itemId, BlockPos pos) {
        if (!SafeTickHelper.isChunkLoaded(client.level, pos) || skipped.contains(pos)) return false;
        BlockState st = client.level.getBlockState(pos);
        if (st.isAir() || !WorldUtils.isBreakable(client.level, pos)) return false;
        String bid = WorldUtils.getBlockId(st);
        if (st.getBlock() instanceof CropBlock crop && !crop.isMaxAge(st)) return false;
        return ItemFilter.matchesPattern(bid, itemId)
                || (itemId.equals("minecraft:cobblestone") && bid.equals("minecraft:stone"))
                || (itemId.equals("minecraft:cobbled_deepslate") && bid.equals("minecraft:deepslate"));
    }
}
