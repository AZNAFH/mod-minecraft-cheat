package dev.autonoma.modules;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotState;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.pathfinding.PathFollower;
import dev.autonoma.util.BlockPosKey;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.ItemFilter;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Full Auto Storage, Multi-Chest Fallback, Drop-Zone Dumping, and Supply Restocking.
 */
public final class StorageDumpModule implements AutomationModule {
    public enum Mode {
        STORE_AND_DUMP,
        RESTOCK
    }

    private enum Phase {
        STORE_WALK,
        STORE_OPEN_DELAY,
        STORE_TRANSFER,
        DUMP_WALK,
        DUMP_AIM_DELAY,
        DUMP_THROW,
        RESTOCK_WALK,
        RESTOCK_TRANSFER,
        DONE
    }

    private Mode mode = Mode.STORE_AND_DUMP;
    private Phase phase = Phase.STORE_WALK;
    private String restockPattern = null;
    private BlockPos activeTarget = null;
    private boolean finished = false;
    private int storedStacks = 0;
    private int dumpedStacks = 0;
    private int restockedCount = 0;

    public void configureMode(Mode mode, String restockPattern) {
        this.mode = mode;
        this.restockPattern = restockPattern;
    }

    @Override
    public String getId() {
        return "storage";
    }

    @Override
    public BotState getPrimaryState() {
        return mode == Mode.RESTOCK ? BotState.RESTOCKING : BotState.DUMPING;
    }

    @Override
    public void start(MinecraftClient client, BotConfig config, BotContext ctx) {
        finished = false;
        activeTarget = null;
        storedStacks = 0;
        dumpedStacks = 0;
        restockedCount = 0;
        if (mode == Mode.RESTOCK) {
            phase = Phase.RESTOCK_WALK;
        } else {
            boolean hasStore = !config.storageChests.isEmpty()
                    && InventoryHelper.countCategoryInInventory(client.player.getInventory(), config, ItemFilter.Category.STORE) > 0;
            phase = hasStore ? Phase.STORE_WALK : Phase.DUMP_WALK;
        }
        AutonomaLog.info("StorageDumpModule dimulai (" + mode + ")");
    }

    @Override
    public void stop(MinecraftClient client, BotContext ctx, HumanInputDriver input) {
        activeTarget = null;
        if (client != null && client.currentScreen instanceof GenericContainerScreen) {
            client.player.closeHandledScreen();
        }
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
    public boolean tick(MinecraftClient client, BotConfig config, BotContext ctx,
                        PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client) || finished) return false;

        return switch (phase) {
            case STORE_WALK -> tickStoreWalk(client, config, ctx, follower, camera, input);
            case STORE_OPEN_DELAY -> tickOpenContainerDelay(client, config, ctx, camera, input, Phase.STORE_TRANSFER);
            case STORE_TRANSFER -> tickStoreTransfer(client, config, ctx, input);
            case DUMP_WALK -> tickDumpWalk(client, config, ctx, follower, camera, input);
            case DUMP_AIM_DELAY -> {
                ctx.state = BotState.DUMPING;
                if (input.isReactionReady()) phase = Phase.DUMP_THROW;
                yield false;
            }
            case DUMP_THROW -> tickDumpThrow(client, config, ctx, camera, input);
            case RESTOCK_WALK -> tickRestockWalk(client, config, ctx, follower, camera, input);
            case RESTOCK_TRANSFER -> tickRestockTransfer(client, config, ctx, input);
            case DONE -> {
                finished = true;
                yield false;
            }
        };
    }

    private boolean tickStoreWalk(MinecraftClient client, BotConfig config, BotContext ctx,
                                  PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (config.storageChests.isEmpty()
                || InventoryHelper.countCategoryInInventory(client.player.getInventory(), config, ItemFilter.Category.STORE) == 0) {
            phase = Phase.DUMP_WALK;
            return false;
        }
        if (ctx.storageChestCursor >= config.storageChests.size()) {
            ctx.storageChestCursor = 0;
            SafeTickHelper.sendChat(client, "Semua Chest Penyimpanan penuh! Bot dijeda aman.", Formatting.RED);
            ctx.paused = true;
            ctx.state = BotState.PAUSED;
            return false;
        }

        BlockPosKey chestKey = config.storageChests.get(ctx.storageChestCursor);
        activeTarget = chestKey.toBlockPos();
        double dist = client.player.getEyePos().distanceTo(Vec3d.ofCenter(activeTarget));
        ctx.state = BotState.INVENTORY_MANAGEMENT;
        ctx.statusText = "Ke Chest Simpan #" + (ctx.storageChestCursor + 1);
        ctx.distanceToTarget = dist;

        if (dist > 3.8) {
            if (!activeTarget.equals(follower.getActiveGoal())) {
                follower.requestGoal(client, config, activeTarget, 2.5, false, false);
            }
            follower.tick(client, config, camera, input);
            return true;
        }

        follower.clear(client, input);
        input.stopMovement(client);
        Vec3d aim = Vec3d.ofCenter(activeTarget);
        camera.setTarget(client, aim, false);
        if (camera.isLookingAt(client, aim, 16.0f)) {
            input.triggerReactionDelay(config.naturalSpeed, 260.0, 110.0);
            phase = Phase.STORE_OPEN_DELAY;
        }
        return false;
    }

    private boolean tickOpenContainerDelay(MinecraftClient client, BotConfig config, BotContext ctx,
                                           SpringCameraController camera, HumanInputDriver input, Phase nextPhase) {
        if (!input.isReactionReady() || activeTarget == null) return false;
        if (client.player.currentScreenHandler instanceof GenericContainerScreenHandler) {
            input.scheduleNextGuiClick(config.naturalSpeed);
            phase = nextPhase;
            return false;
        }
        Vec3d aim = Vec3d.ofCenter(activeTarget);
        camera.setTarget(client, aim, false);
        if (input.isClickReady()) {
            input.placeOrInteractBlock(client, new BlockHitResult(aim, Direction.UP, activeTarget, false), config.naturalSpeed);
        }
        return false;
    }

    private boolean tickStoreTransfer(MinecraftClient client, BotConfig config, BotContext ctx, HumanInputDriver input) {
        if (!(client.player.currentScreenHandler instanceof GenericContainerScreenHandler handler)) {
            phase = Phase.STORE_WALK;
            return false;
        }
        if (!input.isClickReady()) return false;

        int containerSlots = handler.getRows() * 9;
        int totalSlots = handler.slots.size();

        // Refresh chest cache snapshot count for grinding goals
        for (BotConfig.GrindGoal g : config.grindGoals) {
            int found = 0;
            for (int i = 0; i < containerSlots; i++) {
                ItemStack st = handler.getSlot(i).getStack();
                if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), g.itemId)) {
                    found += st.getCount();
                }
            }
            ctx.chestCachedCounts.put(g.itemId, found);
        }

        // Move matching STORE items with non-uniform Gaussian timing
        for (int i = containerSlots; i < totalSlots; i++) {
            ItemStack st = handler.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            if (ItemFilter.classify(st, config) == ItemFilter.Category.STORE) {
                if (!InventoryHelper.hasSpaceInContainer(handler, containerSlots, st)) {
                    client.player.closeHandledScreen();
                    if (config.multiChestFallback) {
                        ctx.storageChestCursor++;
                        AutonomaLog.info("Chest penuh, pindah ke Chest Simpan #" + (ctx.storageChestCursor + 1));
                        phase = Phase.STORE_WALK;
                    } else {
                        SafeTickHelper.sendChat(client, "Chest Penyimpanan penuh!", Formatting.RED);
                        phase = Phase.DONE;
                    }
                    return false;
                }
                client.interactionManager.clickSlot(handler.syncId, i, 0, SlotActionType.QUICK_MOVE, client.player);
                storedStacks++;
                ctx.progressText = "Disimpan: " + storedStacks + " stack";
                input.scheduleNextGuiClick(config.naturalSpeed);
                return false;
            }
        }

        client.player.closeHandledScreen();
        ctx.storageChestCursor = 0;
        phase = Phase.DUMP_WALK;
        return false;
    }

    private boolean tickDumpWalk(MinecraftClient client, BotConfig config, BotContext ctx,
                                 PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (InventoryHelper.countCategoryInInventory(client.player.getInventory(), config, ItemFilter.Category.DUMP) == 0) {
            phase = Phase.DONE;
            finished = true;
            SafeTickHelper.sendChat(client, "Storage selesai (Simpan: " + storedStacks + " stack, Buang: " + dumpedStacks + " stack).", Formatting.GREEN);
            return false;
        }
        if (config.dropZone != null) {
            activeTarget = config.dropZone.toBlockPos();
            double dist = client.player.getEyePos().distanceTo(Vec3d.ofCenter(activeTarget));
            ctx.state = BotState.DUMPING;
            ctx.statusText = "Ke Titik Buang";
            ctx.distanceToTarget = dist;
            if (dist > 3.6) {
                if (!activeTarget.equals(follower.getActiveGoal())) {
                    follower.requestGoal(client, config, activeTarget, 2.5, false, false);
                }
                follower.tick(client, config, camera, input);
                return true;
            }
            follower.clear(client, input);
            input.stopMovement(client);
            camera.setTarget(client, Vec3d.ofCenter(activeTarget), false);
            if (!camera.isLookingAt(client, Vec3d.ofCenter(activeTarget), 18.0f)) {
                return false;
            }
        }
        input.triggerReactionDelay(config.naturalSpeed, 250.0, 100.0);
        phase = Phase.DUMP_AIM_DELAY;
        return false;
    }

    private boolean tickDumpThrow(MinecraftClient client, BotConfig config, BotContext ctx,
                                  SpringCameraController camera, HumanInputDriver input) {
        if (!input.isClickReady()) return false;
        var handler = client.player.playerScreenHandler;
        for (int i = 9; i <= 44; i++) {
            ItemStack st = handler.getSlot(i).getStack();
            if (!st.isEmpty() && ItemFilter.classify(st, config) == ItemFilter.Category.DUMP) {
                // button 1 = drop full stack cleanly
                client.interactionManager.clickSlot(handler.syncId, i, 1, SlotActionType.THROW, client.player);
                dumpedStacks++;
                ctx.progressText = "Dibuang: " + dumpedStacks + " stack";
                input.scheduleNextGuiClick(config.naturalSpeed);
                return false;
            }
        }
        finished = true;
        phase = Phase.DONE;
        SafeTickHelper.sendChat(client, "Storage/Dump selesai (Simpan: " + storedStacks + ", Buang: " + dumpedStacks + ").", Formatting.GREEN);
        return false;
    }

    private boolean tickRestockWalk(MinecraftClient client, BotConfig config, BotContext ctx,
                                    PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (restockPattern == null || config.supplyChests.isEmpty()) {
            finished = true;
            phase = Phase.DONE;
            return false;
        }
        if (ctx.supplyChestCursor >= config.supplyChests.size()) {
            ctx.supplyChestCursor = 0;
            SafeTickHelper.sendChat(client, "Bahan suplai habis di semua Chest Suplai: " + restockPattern, Formatting.YELLOW);
            finished = true;
            phase = Phase.DONE;
            return false;
        }

        activeTarget = config.supplyChests.get(ctx.supplyChestCursor).toBlockPos();
        double dist = client.player.getEyePos().distanceTo(Vec3d.ofCenter(activeTarget));
        ctx.state = BotState.RESTOCKING;
        ctx.statusText = "Ke Chest Suplai #" + (ctx.supplyChestCursor + 1);
        ctx.distanceToTarget = dist;

        if (dist > 3.8) {
            if (!activeTarget.equals(follower.getActiveGoal())) {
                follower.requestGoal(client, config, activeTarget, 2.5, false, false);
            }
            follower.tick(client, config, camera, input);
            return true;
        }

        follower.clear(client, input);
        input.stopMovement(client);
        Vec3d aim = Vec3d.ofCenter(activeTarget);
        camera.setTarget(client, aim, false);
        if (camera.isLookingAt(client, aim, 16.0f)) {
            if (client.player.currentScreenHandler instanceof GenericContainerScreenHandler) {
                input.scheduleNextGuiClick(config.naturalSpeed);
                phase = Phase.RESTOCK_TRANSFER;
            } else if (input.isClickReady()) {
                input.placeOrInteractBlock(client, new BlockHitResult(aim, Direction.UP, activeTarget, false), config.naturalSpeed);
            }
        }
        return false;
    }

    private boolean tickRestockTransfer(MinecraftClient client, BotConfig config, BotContext ctx, HumanInputDriver input) {
        if (!(client.player.currentScreenHandler instanceof GenericContainerScreenHandler handler)) {
            phase = Phase.RESTOCK_WALK;
            return false;
        }
        if (!input.isClickReady()) return false;

        int containerSlots = handler.getRows() * 9;
        int match = InventoryHelper.findFirstMatchingSlot(handler, 0, containerSlots, restockPattern);
        if (match >= 0 && InventoryHelper.countEmptyMainSlots(client.player.getInventory()) > 1) {
            int taken = handler.getSlot(match).getStack().getCount();
            client.interactionManager.clickSlot(handler.syncId, match, 0, SlotActionType.QUICK_MOVE, client.player);
            restockedCount += taken;
            ctx.progressText = "Diambil: " + restockedCount;
            input.scheduleNextGuiClick(config.naturalSpeed);
            return false;
        }

        client.player.closeHandledScreen();
        if (restockedCount == 0) {
            ctx.supplyChestCursor++;
            phase = Phase.RESTOCK_WALK;
            return false;
        }
        ctx.supplyChestCursor = 0;
        finished = true;
        phase = Phase.DONE;
        return false;
    }
}
