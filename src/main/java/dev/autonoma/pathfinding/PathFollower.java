package dev.autonoma.pathfinding;

import dev.autonoma.core.BotConfig;
import dev.autonoma.human.GcdRotationHelper;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.SafeTickHelper;
import dev.autonoma.util.WorldUtils;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.List;

/**
 * Executes async A* paths via KeyBindings and Spring-Damper camera:
 * smooth corner strafing, straight-only jump-sprint, automatic ledge sneak,
 * bridging, breaking obstacles, door opening, and live world-mutation re-pathing.
 */
public final class PathFollower {
    private final AsyncAStarPathfinder pathfinder = new AsyncAStarPathfinder();

    private BlockPos activeGoal = null;
    private double activeGoalRadius = 1.6;
    private boolean allowBreak = true;
    private boolean allowPlace = true;
    private List<PathNode> currentPath = Collections.emptyList();
    private int currentIndex = 0;
    private long lastRepathMs = 0L;
    private int failedAttempts = 0;
    private int validationTickCounter = 0;

    public boolean requestGoal(MinecraftClient client, BotConfig config, BlockPos goal,
                               double radius, boolean allowBreak, boolean allowPlace) {
        if (!SafeTickHelper.isInWorld(client) || goal == null) return false;
        this.activeGoal = goal.toImmutable();
        this.activeGoalRadius = Math.max(0.8, radius);
        this.allowBreak = allowBreak;
        this.allowPlace = allowPlace;

        long now = System.currentTimeMillis();
        if (now - lastRepathMs < 350L && pathfinder.isComputing()) {
            return false;
        }
        lastRepathMs = now;
        dispatchSearch(client, config);
        return true;
    }

    private void dispatchSearch(MinecraftClient client, BotConfig config) {
        BlockPos start = client.player.getBlockPos();
        WorldSnapshot snap = WorldSnapshot.capture(client.world, start, activeGoal, 18, 12);
        double digSpeed = 1.0 + config.naturalSpeed * 0.5;
        pathfinder.submit(snap, start, activeGoal, activeGoalRadius,
                allowBreak, allowPlace, config.humanAllowSprint,
                config.astarMaxNodes, 3, 220L, digSpeed);
    }

    public enum FollowState {
        IDLE,
        COMPUTING,
        WALKING,
        ARRIVED,
        FAILED
    }

    public FollowState tick(MinecraftClient client, BotConfig config,
                            SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client) || activeGoal == null) {
            return FollowState.IDLE;
        }

        // Check arrival immediately
        Vec3d playerPos = client.player.getPos();
        if (playerPos.distanceTo(Vec3d.ofCenter(activeGoal)) <= activeGoalRadius + 0.35) {
            input.stopMovement(client);
            input.mineBlockTick(client, null, null, false);
            return FollowState.ARRIVED;
        }

        // Poll async path result
        PathResult result = pathfinder.pollResult();
        if (result != null) {
            if (result.isUsable()) {
                this.currentPath = result.nodes;
                this.currentIndex = Math.min(1, currentPath.size() - 1);
                this.failedAttempts = 0;
            } else if (result.status == PathResult.Status.FAILED) {
                failedAttempts++;
                if (failedAttempts >= 3) {
                    input.stopMovement(client);
                    return FollowState.FAILED;
                }
                dispatchSearch(client, config);
                return FollowState.COMPUTING;
            }
        }

        if (currentPath.isEmpty()) {
            if (!pathfinder.isComputing()) {
                dispatchSearch(client, config);
            }
            input.stopMovement(client);
            return FollowState.COMPUTING;
        }

        // Periodic live world check for falling sand/gravel/doors/new lava
        validationTickCounter++;
        if (validationTickCounter >= 12) {
            validationTickCounter = 0;
            if (!WorldSnapshot.isPathStillValid(client.world, currentPath, currentIndex)) {
                dispatchSearch(client, config);
            }
        }

        if (currentIndex >= currentPath.size()) {
            dispatchSearch(client, config);
            return FollowState.COMPUTING;
        }

        PathNode node = currentPath.get(currentIndex);
        Vec3d nodeCenter = new Vec3d(node.x + 0.5, node.y, node.z + 0.5);
        double hDist = WorldUtils.horizontalDistance(playerPos, nodeCenter);
        double vDiff = node.y - playerPos.y;

        if (hDist < 0.58 && Math.abs(vDiff) < 0.9) {
            currentIndex++;
            if (currentIndex >= currentPath.size()) {
                if (playerPos.distanceTo(Vec3d.ofCenter(activeGoal)) <= activeGoalRadius + 1.1) {
                    input.stopMovement(client);
                    return FollowState.ARRIVED;
                }
                dispatchSearch(client, config);
                return FollowState.COMPUTING;
            }
            node = currentPath.get(currentIndex);
            nodeCenter = new Vec3d(node.x + 0.5, node.y, node.z + 0.5);
            vDiff = node.y - playerPos.y;
        }

        // Open closed wooden doors along route naturally
        BlockPos feetBlock = node.toBlockPos();
        BlockState feetState = client.world.getBlockState(feetBlock);
        if (feetState.getBlock() instanceof DoorBlock && !feetState.get(DoorBlock.OPEN)) {
            Vec3d doorTarget = Vec3d.ofCenter(feetBlock);
            camera.setTarget(client, doorTarget, false);
            if (camera.isLookingAt(client, doorTarget, 18.0f)) {
                input.placeOrInteractBlock(client,
                        new BlockHitResult(doorTarget, Direction.UP, feetBlock, false), config.naturalSpeed);
            }
            input.stopMovement(client);
            return FollowState.WALKING;
        }

        // Handle BREAK_THROUGH obstacles
        if (node.moveType == MoveType.BREAK_THROUGH && node.blocksToBreak != null && !node.blocksToBreak.isEmpty()) {
            for (BlockPos bp : node.blocksToBreak) {
                BlockState st = client.world.getBlockState(bp);
                if (!st.isAir() && WorldUtils.isBreakable(client.world, bp)) {
                    int toolInv = InventoryHelper.findBestToolSlot(
                            client.player.getInventory(), st, config.minDurabilityGuard, config.durabilityGuardEnabled);
                    if (toolInv >= 0) {
                        int hb = InventoryHelper.ensureInHotbar(client, toolInv, InventoryHelper.getSelectedHotbarSlot(client.player.getInventory()));
                        input.trySelectHotbarSlot(client, hb, config.naturalSpeed);
                    }
                    Vec3d targetCenter = Vec3d.ofCenter(bp);
                    camera.setTarget(client, targetCenter, false);
                    if (camera.isLookingAt(client, targetCenter, 18.0f)) {
                        input.mineBlockTick(client, bp, Direction.UP, true);
                    }
                    input.stopMovement(client);
                    return FollowState.WALKING;
                }
            }
            input.mineBlockTick(client, null, null, false);
        } else {
            input.mineBlockTick(client, null, null, false);
        }

        // Handle BRIDGE / PILLAR block placement with sneak safety
        if ((node.moveType == MoveType.BRIDGE || node.moveType == MoveType.PILLAR) && node.bridgePos != null) {
            if (!WorldUtils.isSolidStandable(client.world, node.bridgePos)) {
                int blockInv = InventoryHelper.findBridgeBlockSlot(client.player.getInventory());
                if (blockInv >= 0) {
                    int hb = InventoryHelper.ensureInHotbar(client, blockInv, InventoryHelper.findBestSwapHotbarSlot(client.player.getInventory()));
                    if (input.trySelectHotbarSlot(client, hb, config.naturalSpeed)) {
                        Direction face = WorldUtils.bestPlacementFace(client.world, node.bridgePos);
                        if (face != null) {
                            BlockPos support = node.bridgePos.offset(face);
                            Vec3d aim = Vec3d.ofCenter(support).add(Vec3d.of(face.getOpposite().getVector()).multiply(0.5));
                            camera.setTarget(client, aim, false);
                            input.applyMovement(client, false, false, false, false,
                                    node.moveType == MoveType.PILLAR, false, true);
                            if (camera.isLookingAt(client, aim, 22.0f)) {
                                input.placeOrInteractBlock(client,
                                        new BlockHitResult(aim, face.getOpposite(), support, false), config.naturalSpeed);
                            }
                            return FollowState.WALKING;
                        }
                    }
                }
            }
        }

        // Smooth camera orientation toward look-ahead point (2 nodes ahead for natural arcs)
        Vec3d lookPoint = getLookAheadPoint(nodeCenter);
        camera.setTarget(client, lookPoint, true);

        // Compute relative movement vectors (supports smooth strafing around corners)
        float[] targetAngles = GcdRotationHelper.computeLookAngles(playerPos, nodeCenter);
        float yawDiff = MathHelper.wrapDegrees(targetAngles[0] - client.player.getYaw());

        boolean forward = Math.abs(yawDiff) < 75.0f;
        boolean back = Math.abs(yawDiff) > 130.0f;
        boolean left = yawDiff < -24.0f && yawDiff > -135.0f;
        boolean right = yawDiff > 24.0f && yawDiff < 135.0f;

        boolean isStraightSafe = isStraightSafeAhead(client);
        boolean nearLedge = WorldUtils.isNearLedge(client.world, playerPos);
        boolean inWater = client.player.isTouchingWater();

        boolean jump = (node.moveType == MoveType.JUMP_UP && vDiff > 0.35 && hDist < 1.35)
                || (inWater && vDiff >= -0.2)
                || (client.player.horizontalCollision && !nearLedge)
                || (config.humanAllowSprint && isStraightSafe && Math.abs(yawDiff) < 12.0f && hDist > 1.8 && client.player.isOnGround() && client.player.getHungerManager().getFoodLevel() > 6 && !nearLedge);

        boolean sprint = config.humanAllowSprint && forward && !nearLedge && isStraightSafe
                && client.player.getHungerManager().getFoodLevel() > 6 && Math.abs(yawDiff) < 22.0f;

        boolean sneak = nearLedge && vDiff >= -0.5 && !inWater;

        input.applyMovement(client, forward, back, left, right, jump, sprint, sneak);
        return FollowState.WALKING;
    }

    private Vec3d getLookAheadPoint(Vec3d fallback) {
        int lookIdx = Math.min(currentPath.size() - 1, currentIndex + 2);
        if (lookIdx >= 0 && lookIdx < currentPath.size()) {
            PathNode n = currentPath.get(lookIdx);
            return new Vec3d(n.x + 0.5, n.y + 1.35, n.z + 0.5);
        }
        return fallback.add(0.0, 1.35, 0.0);
    }

    private boolean isStraightSafeAhead(MinecraftClient client) {
        if (currentPath.size() - currentIndex < 4) return false;
        PathNode a = currentPath.get(currentIndex);
        PathNode b = currentPath.get(currentIndex + 1);
        PathNode c = currentPath.get(currentIndex + 2);
        if (a.moveType != MoveType.WALK || b.moveType != MoveType.WALK || c.moveType != MoveType.WALK) {
            return false;
        }
        int dx1 = b.x - a.x, dz1 = b.z - a.z;
        int dx2 = c.x - b.x, dz2 = c.z - b.z;
        return dx1 == dx2 && dz1 == dz2 && !WorldUtils.isNearLedge(client.world, Vec3d.ofCenter(b.toBlockPos()));
    }

    public void forceRepath(MinecraftClient client, BotConfig config) {
        if (activeGoal != null && SafeTickHelper.isInWorld(client)) {
            dispatchSearch(client, config);
        }
    }

    public void clear(MinecraftClient client, HumanInputDriver input) {
        pathfinder.cancelActive();
        currentPath = Collections.emptyList();
        currentIndex = 0;
        activeGoal = null;
        failedAttempts = 0;
        if (input != null) {
            input.stopMovement(client);
            input.mineBlockTick(client, null, null, false);
        }
    }

    public void shutdown() {
        pathfinder.shutdown();
    }

    public List<PathNode> getCurrentPath() {
        return currentPath;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public BlockPos getActiveGoal() {
        return activeGoal;
    }

    public double getRemainingDistance(MinecraftClient client) {
        if (activeGoal == null || !SafeTickHelper.isInWorld(client)) return 0.0;
        return client.player.getPos().distanceTo(Vec3d.ofCenter(activeGoal));
    }

    public boolean hasActivePath() {
        return activeGoal != null;
    }
}
