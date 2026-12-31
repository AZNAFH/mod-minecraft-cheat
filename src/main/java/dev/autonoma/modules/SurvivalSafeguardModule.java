package dev.autonoma.modules;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotState;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.SafeTickHelper;
import dev.autonoma.util.WorldUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Priority 1 EMERGENCY_SAFETY safeguard:
 * auto-eat nutritious food, lava/fire emergency plug & retreat, durability guard,
 * auto-torch in low light, auto-pause on damage / hostile mob / nearby player.
 */
public final class SurvivalSafeguardModule {
    private boolean eatingActive = false;
    private int eatingTicks = 0;
    private int previousHotbarSlot = 0;
    private long lastTorchPlaceMs = 0L;

    public void reset(HumanInputDriver input, Minecraft client) {
        if (eatingActive && client != null && client.options != null) {
            client.options.keyUse.setDown(false);
        }
        eatingActive = false;
        eatingTicks = 0;
    }

    /**
     * Runs every active tick BEFORE inventory or task modules.
     * @return true if EMERGENCY_SAFETY hijacked this tick (either handling eat/hazard or pausing).
     */
    public boolean checkAndProtect(Minecraft client, BotConfig config, BotContext ctx,
                                   SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client)) return false;

        float hp = client.player.getHealth();
        if (ctx.lastKnownHealth < 0.0f) {
            ctx.lastKnownHealth = hp;
        }

        // 1. Auto-pause on incoming damage
        if (config.pauseOnDamage && hp < ctx.lastKnownHealth - 0.1f) {
            ctx.lastKnownHealth = hp;
            pauseWithAlert(client, ctx, input, "Menerima serangan/damage! Bot dijeda otomatis.", "Terkena Damage");
            return true;
        }
        ctx.lastKnownHealth = hp;

        // 2. Auto-pause on nearby player
        if (config.pauseOnNearbyPlayer) {
            Player nearby = WorldUtils.findNearbyOtherPlayer(client.level, client.player, config.nearbyPlayerRadius);
            if (nearby != null) {
                String msg = "Pemain lain (" + nearby.getName().getString() + ") dalam radius "
                        + Math.round(config.nearbyPlayerRadius) + " blok! Bot dijeda.";
                pauseWithAlert(client, ctx, input, msg, "Pemain Dekat");
                return true;
            }
        }

        // 3. Auto-pause on hostile mob close
        if (config.pauseOnHostileClose) {
            Monster threat = WorldUtils.findNearestThreat(client.level, client.player, config.hostileAlertRadius);
            if (threat != null) {
                pauseWithAlert(client, ctx, input,
                        "Mob agresif (" + threat.getName().getString() + ") terlalu dekat! Dijeda aman.",
                        "Ancaman Mob");
                return true;
            }
        }

        // 4. Armor durability guard
        if (config.durabilityGuardEnabled && InventoryHelper.isArmorAtRisk(client.player, config.minDurabilityGuard)) {
            pauseWithAlert(client, ctx, input, "Durabilitas armor hampir habis! Bot dijeda aman.", "Armor Hampir Pecah");
            return true;
        }

        // 5. Held tool durability guard (only alert if player actively holds a damaged tool)
        if (config.durabilityGuardEnabled && InventoryHelper.isToolOrWeapon(client.player.getMainHandItem())
                && InventoryHelper.isToolAtRisk(client.player.getMainHandItem(), config.minDurabilityGuard)) {
            // Let modules switch tool if another healthy one exists; only warn if none
            if (!hasAnyHealthySimilarTool(client, config.minDurabilityGuard)) {
                pauseWithAlert(client, ctx, input, "Durabilitas alat rendah! Bot dijeda demi keamanan alat.", "Alat Hampir Pecah");
                return true;
            }
        }

        // 6. Immediate lava/fire contact or adjacent hazard plugging
        BlockPos feet = client.player.blockPosition();
        if (client.player.isOnFire() || WorldUtils.isLava(client.level, feet) || WorldUtils.isLava(client.level, feet.below())) {
            ctx.state = BotState.EMERGENCY_SAFETY;
            ctx.safetyText = "Bahaya Lava/Api!";
            if (config.plugLavaWater) {
                BlockPos lavaPos = WorldUtils.findAdjacentFluid(client.level, feet, true);
                if (lavaPos != null && tryPlugBlock(client, config, camera, input, lavaPos)) {
                    return true;
                }
            }
            // Step backward & jump to escape fire/lava
            input.applyMovement(client, false, true, false, false, true, false, false);
            return true;
        }

        // 7. Auto-Eat when hungry or low health
        if (eatingActive) {
            return handleEatingTick(client, config, ctx, input);
        }

        int foodLevel = client.player.getFoodData().getFoodLevel();
        if (config.autoEatEnabled && (foodLevel <= config.eatHungerThreshold || hp <= 12.0f && foodLevel < 20)) {
            int foodInv = InventoryHelper.findBestFoodSlot(client.player.getInventory(), config.allowHarmfulFood);
            if (foodInv >= 0) {
                previousHotbarSlot = InventoryHelper.getSelectedHotbarSlot(client.player.getInventory());
                int hb = InventoryHelper.ensureInHotbar(client, foodInv, InventoryHelper.findBestSwapHotbarSlot(client.player.getInventory()));
                if (hb >= 0) {
                    input.stopMovement(client);
                    input.mineBlockTick(client, null, null, false);
                    if (input.trySelectHotbarSlot(client, hb, config.naturalSpeed)) {
                        eatingActive = true;
                        eatingTicks = 0;
                        ctx.state = BotState.EATING;
                        ctx.safetyText = "Sedang Makan";
                        client.options.keyUse.setDown(true);
                    }
                    return true;
                }
            }
        }

        // 8. Passive Auto-Torch in dark caves/tunnels
        if (config.autoTorchEnabled && (System.currentTimeMillis() - lastTorchPlaceMs) > 2600L) {
            if (WorldUtils.getBlockLightLevel(client.level, feet) <= config.torchLightThreshold
                    && WorldUtils.isSolidStandable(client.level, feet.below())
                    && client.level.getBlockState(feet).isAir()) {
                int torchInv = InventoryHelper.findTorchSlot(client.player.getInventory());
                if (torchInv >= 0) {
                    int prev = InventoryHelper.getSelectedHotbarSlot(client.player.getInventory());
                    int hb = InventoryHelper.ensureInHotbar(client, torchInv, InventoryHelper.findBestSwapHotbarSlot(client.player.getInventory()));
                    if (input.trySelectHotbarSlot(client, hb, config.naturalSpeed)) {
                        Vec3 floorCenter = Vec3.atCenterOf(feet.below()).add(0, 0.5, 0);
                        camera.setTarget(client, floorCenter, false);
                        if (camera.isLookingAt(client, floorCenter, 26.0f)) {
                            input.placeOrInteractBlock(client,
                                    new BlockHitResult(floorCenter, Direction.UP, feet.below(), false), config.naturalSpeed);
                            lastTorchPlaceMs = System.currentTimeMillis();
                            input.trySelectHotbarSlot(client, prev, config.naturalSpeed);
                        }
                        return true;
                    }
                }
            }
        }

        ctx.safetyText = "Aman";
        return false;
    }

    public boolean tryPlugBlock(Minecraft client, BotConfig config,
                                SpringCameraController camera, HumanInputDriver input, BlockPos targetPos) {
        int blockInv = InventoryHelper.findBridgeBlockSlot(client.player.getInventory());
        if (blockInv < 0) return false;
        Direction face = WorldUtils.bestPlacementFace(client.level, targetPos);
        if (face == null) return false;
        int hb = InventoryHelper.ensureInHotbar(client, blockInv, InventoryHelper.findBestSwapHotbarSlot(client.player.getInventory()));
        if (!input.trySelectHotbarSlot(client, hb, config.naturalSpeed)) return true;

        BlockPos support = targetPos.relative(face);
        Vec3 aim = Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(face.getOpposite().getUnitVec3i()).scale(0.5));
        camera.setTarget(client, aim, false);
        input.stopMovement(client);
        if (camera.isLookingAt(client, aim, 22.0f)) {
            input.placeOrInteractBlock(client,
                    new BlockHitResult(aim, face.getOpposite(), support, false), config.naturalSpeed);
        }
        return true;
    }

    private boolean handleEatingTick(Minecraft client, BotConfig config, BotContext ctx, HumanInputDriver input) {
        ctx.state = BotState.EATING;
        input.stopMovement(client);
        client.options.keyUse.setDown(true);
        eatingTicks++;
        if (eatingTicks >= 42 || client.player.getFoodData().getFoodLevel() >= 20
                || !InventoryHelper.isFood(client.player.getMainHandItem())) {
            client.options.keyUse.setDown(false);
            eatingActive = false;
            eatingTicks = 0;
            input.trySelectHotbarSlot(client, previousHotbarSlot, config.naturalSpeed);
            return false;
        }
        return true;
    }

    private boolean hasAnyHealthySimilarTool(Minecraft client, int minDur) {
        var held = client.player.getMainHandItem();
        var inv = client.player.getInventory();
        for (int i = 0; i < 36; i++) {
            var st = inv.getItem(i);
            if (!st.isEmpty() && st.getItem() == held.getItem() && !InventoryHelper.isToolAtRisk(st, minDur)) {
                return true;
            }
        }
        return false;
    }

    private void pauseWithAlert(Minecraft client, BotContext ctx, HumanInputDriver input,
                                String chatMsg, String hudText) {
        ctx.paused = true;
        ctx.state = BotState.PAUSED;
        ctx.safetyText = hudText;
        input.releaseAll(client);
        SafeTickHelper.sendChat(client, chatMsg, ChatFormatting.RED);
        AutonomaLog.warn(chatMsg);
    }
}
