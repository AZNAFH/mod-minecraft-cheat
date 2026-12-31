package dev.autonoma.core;

import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.pathfinding.PathFollower;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.SafeTickHelper;
import dev.autonoma.util.WorldUtils;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * Multi-tier Anti-Stuck recovery controller:
 * Tier 1: Jump + Strafe
 * Tier 2: Short Backstep + Side Angle
 * Tier 3: Clear light breakable obstacle directly ahead
 * Tier 4: Full Async Re-path
 * Stops safely with HUD/chat notice if max retries exhausted.
 */
public final class AntiStuckManager {
    private final Random random = new Random();
    private Vec3d anchorPos = null;
    private int stallTicks = 0;
    private int recoveryAttempt = 0;
    private int activeRecoveryTicks = 0;
    private int activeTier = 0;
    private boolean strafeLeft = true;

    public void reset() {
        anchorPos = null;
        stallTicks = 0;
        recoveryAttempt = 0;
        activeRecoveryTicks = 0;
        activeTier = 0;
    }

    /**
     * @return true if AntiStuck is actively handling recovery (or tripped pause).
     */
    public boolean tick(MinecraftClient client, BotConfig config, BotContext ctx,
                        PathFollower follower, SpringCameraController camera, HumanInputDriver input,
                        boolean expectingMovement) {
        if (!SafeTickHelper.isInWorld(client) || !expectingMovement) {
            stallTicks = 0;
            activeRecoveryTicks = 0;
            return false;
        }

        Vec3d pos = client.player.getPos();

        if (activeRecoveryTicks > 0) {
            activeRecoveryTicks--;
            executeRecoveryTick(client, config, camera, input);
            if (activeRecoveryTicks == 0) {
                input.mineBlockTick(client, null, null, false);
                if (activeTier == 4) {
                    follower.forceRepath(client, config);
                }
            }
            return true;
        }

        if (anchorPos == null || pos.squaredDistanceTo(anchorPos) > 0.36) {
            boolean movedSignificantly = anchorPos != null && pos.squaredDistanceTo(anchorPos) > 0.36;
            anchorPos = pos;
            stallTicks = 0;
            if (movedSignificantly) {
                recoveryAttempt = 0;
            }
            return false;
        }

        stallTicks++;
        if (stallTicks < 32) {
            return false;
        }

        stallTicks = 0;
        recoveryAttempt++;
        if (recoveryAttempt > Math.max(2, config.antiStuckMaxRetries)) {
            ctx.paused = true;
            ctx.state = BotState.PAUSED;
            ctx.safetyText = "Terjebak!";
            input.releaseAll(client);
            SafeTickHelper.sendChat(client,
                    "Bot terjebak setelah " + config.antiStuckMaxRetries + " percobaan pemulihan. Dijeda dengan aman.",
                    net.minecraft.util.Formatting.RED);
            AutonomaLog.warn("AntiStuck exhausted retries — safe pause.");
            reset();
            return true;
        }

        activeTier = Math.min(4, recoveryAttempt);
        activeRecoveryTicks = switch (activeTier) {
            case 1 -> 12;
            case 2 -> 16;
            case 3 -> 22;
            default -> 8;
        };
        strafeLeft = random.nextBoolean();
        AutonomaLog.info("AntiStuck Tier " + activeTier + " (percobaan " + recoveryAttempt + ")");
        return true;
    }

    private void executeRecoveryTick(MinecraftClient client, BotConfig config,
                                     SpringCameraController camera, HumanInputDriver input) {
        switch (activeTier) {
            case 1 -> input.applyMovement(client, true, false, strafeLeft, !strafeLeft, true, false, false);
            case 2 -> input.applyMovement(client, false, true, strafeLeft, !strafeLeft, false, false, false);
            case 3 -> {
                Direction facing = client.player.getHorizontalFacing();
                BlockPos headBlock = client.player.getBlockPos().up().offset(facing);
                BlockPos feetBlock = client.player.getBlockPos().offset(facing);
                BlockPos target = WorldUtils.isBreakable(client.world, headBlock) ? headBlock
                        : (WorldUtils.isBreakable(client.world, feetBlock) ? feetBlock : null);
                if (target != null && !WorldUtils.isDangerousAdjacentFluid(client.world, target)) {
                    BlockState st = client.world.getBlockState(target);
                    int toolInv = InventoryHelper.findBestToolSlot(
                            client.player.getInventory(), st, config.minDurabilityGuard, config.durabilityGuardEnabled);
                    if (toolInv >= 0) {
                        int hb = InventoryHelper.ensureInHotbar(client, toolInv, InventoryHelper.getSelectedHotbarSlot(client.player.getInventory()));
                        input.trySelectHotbarSlot(client, hb, config.naturalSpeed);
                    }
                    camera.setTarget(client, Vec3d.ofCenter(target), false);
                    input.stopMovement(client);
                    input.mineBlockTick(client, target, facing.getOpposite(), true);
                } else {
                    input.applyMovement(client, false, true, !strafeLeft, strafeLeft, true, false, false);
                }
            }
            default -> input.applyMovement(client, false, true, false, false, false, false, false);
        }
    }
}
