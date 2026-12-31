package dev.autonoma.human;

import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Drives Minecraft's genuine KeyBindings cleanly with synthetic state tracking
 * and natural Gaussian reaction delays.
 */
public final class HumanInputDriver {
    private boolean botForward;
    private boolean botBack;
    private boolean botLeft;
    private boolean botRight;
    private boolean botJump;
    private boolean botSprint;
    private boolean botSneak;
    private boolean botAttack;

    private final GaussianTimer hotbarTimer = new GaussianTimer();
    private final GaussianTimer clickTimer = new GaussianTimer();
    private final GaussianTimer reactionTimer = new GaussianTimer();

    public void applyMovement(MinecraftClient client, boolean forward, boolean back, boolean left, boolean right,
                              boolean jump, boolean sprint, boolean sneak) {
        if (client == null || client.options == null) return;
        this.botForward = forward;
        this.botBack = back;
        this.botLeft = left;
        this.botRight = right;
        this.botJump = jump;
        this.botSprint = sprint;
        this.botSneak = sneak;

        setKey(client.options.forwardKey, forward);
        setKey(client.options.backKey, back);
        setKey(client.options.leftKey, left);
        setKey(client.options.rightKey, right);
        setKey(client.options.jumpKey, jump);
        setKey(client.options.sprintKey, sprint && forward && !sneak);
        setKey(client.options.sneakKey, sneak);
    }

    public void stopMovement(MinecraftClient client) {
        applyMovement(client, false, false, false, false, false, false, false);
    }

    public void releaseAll(MinecraftClient client) {
        stopMovement(client);
        this.botAttack = false;
        if (client != null && client.options != null) {
            setKey(client.options.attackKey, false);
            setKey(client.options.useKey, false);
        }
        if (client != null && client.interactionManager != null) {
            client.interactionManager.cancelBlockBreaking();
        }
    }

    public boolean trySelectHotbarSlot(MinecraftClient client, int hotbarSlot, double naturalSpeed) {
        if (!SafeTickHelper.isInWorld(client) || hotbarSlot < 0 || hotbarSlot > 8) return false;
        int current = InventoryHelper.getSelectedHotbarSlot(client.player.getInventory());
        if (current == hotbarSlot) return true;
        if (!hotbarTimer.isReady()) return false;
        InventoryHelper.setSelectedHotbarSlot(client.player.getInventory(), hotbarSlot);
        hotbarTimer.scheduleBySpeed(naturalSpeed, 210.0, 75.0, 0.25);
        return true;
    }

    public void mineBlockTick(MinecraftClient client, BlockPos pos, Direction face, boolean shouldMine) {
        if (!SafeTickHelper.isInWorld(client)) return;
        if (!shouldMine || pos == null || face == null) {
            if (botAttack) {
                botAttack = false;
                client.interactionManager.cancelBlockBreaking();
            }
            return;
        }
        if (!botAttack) {
            botAttack = true;
            client.interactionManager.attackBlock(pos, face);
        } else {
            client.interactionManager.updateBlockBreakingProgress(pos, face);
        }
        client.player.swingHand(Hand.MAIN_HAND);
    }

    public boolean placeOrInteractBlock(MinecraftClient client, BlockHitResult hit, double naturalSpeed) {
        if (!SafeTickHelper.isInWorld(client) || hit == null) return false;
        if (!clickTimer.isReady()) return false;
        var res = client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        client.player.swingHand(Hand.MAIN_HAND);
        clickTimer.scheduleBySpeed(naturalSpeed, 340.0, 120.0, 0.28);
        return res.isAccepted();
    }

    public void triggerReactionDelay(double naturalSpeed, double slowMs, double fastMs) {
        reactionTimer.scheduleBySpeed(naturalSpeed, slowMs, fastMs, 0.30);
    }

    public boolean isReactionReady() {
        return reactionTimer.isReady();
    }

    public boolean isClickReady() {
        return clickTimer.isReady();
    }

    public void scheduleNextGuiClick(double naturalSpeed) {
        clickTimer.scheduleBySpeed(naturalSpeed, 290.0, 95.0, 0.30);
    }

    public void scheduleCustomDelay(double meanMs, double stdMs) {
        clickTimer.schedule(meanMs, stdMs, 50.0, 2000.0);
    }

    public boolean isDrivingMovement() {
        return botForward || botBack || botLeft || botRight || botJump || botSprint || botSneak;
    }

    public boolean isBotForward() { return botForward; }
    public boolean isBotBack() { return botBack; }
    public boolean isBotLeft() { return botLeft; }
    public boolean isBotRight() { return botRight; }
    public boolean isBotJump() { return botJump; }

    private void setKey(KeyBinding key, boolean pressed) {
        if (key != null) {
            key.setPressed(pressed);
        }
    }
}
