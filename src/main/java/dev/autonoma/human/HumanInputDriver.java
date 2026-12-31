package dev.autonoma.human;

import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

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

    public void applyMovement(Minecraft client, boolean forward, boolean back, boolean left, boolean right,
                              boolean jump, boolean sprint, boolean sneak) {
        if (client == null || client.options == null) return;
        this.botForward = forward;
        this.botBack = back;
        this.botLeft = left;
        this.botRight = right;
        this.botJump = jump;
        this.botSprint = sprint;
        this.botSneak = sneak;

        setKey(client.options.keyUp, forward);
        setKey(client.options.keyDown, back);
        setKey(client.options.keyLeft, left);
        setKey(client.options.keyRight, right);
        setKey(client.options.keyJump, jump);
        setKey(client.options.keySprint, sprint && forward && !sneak);
        setKey(client.options.keyShift, sneak);
    }

    public void stopMovement(Minecraft client) {
        applyMovement(client, false, false, false, false, false, false, false);
    }

    public void releaseAll(Minecraft client) {
        stopMovement(client);
        this.botAttack = false;
        if (client != null && client.options != null) {
            setKey(client.options.keyAttack, false);
            setKey(client.options.keyUse, false);
        }
        if (client != null && client.gameMode != null) {
            client.gameMode.stopDestroyBlock();
        }
    }

    public boolean trySelectHotbarSlot(Minecraft client, int hotbarSlot, double naturalSpeed) {
        if (!SafeTickHelper.isInWorld(client) || hotbarSlot < 0 || hotbarSlot > 8) return false;
        int current = InventoryHelper.getSelectedHotbarSlot(client.player.getInventory());
        if (current == hotbarSlot) return true;
        if (!hotbarTimer.isReady()) return false;
        InventoryHelper.setSelectedHotbarSlot(client.player.getInventory(), hotbarSlot);
        hotbarTimer.scheduleBySpeed(naturalSpeed, 210.0, 75.0, 0.25);
        return true;
    }

    public void mineBlockTick(Minecraft client, BlockPos pos, Direction face, boolean shouldMine) {
        if (!SafeTickHelper.isInWorld(client)) return;
        if (!shouldMine || pos == null || face == null) {
            if (botAttack) {
                botAttack = false;
                client.gameMode.stopDestroyBlock();
            }
            return;
        }
        if (!botAttack) {
            botAttack = true;
            client.gameMode.startDestroyBlock(pos, face);
        } else {
            client.gameMode.continueDestroyBlock(pos, face);
        }
        client.player.swing(InteractionHand.MAIN_HAND,
                client.player.getItemInHand(InteractionHand.MAIN_HAND).getSwingAnimation(), false);
    }

    public boolean placeOrInteractBlock(Minecraft client, BlockHitResult hit, double naturalSpeed) {
        if (!SafeTickHelper.isInWorld(client) || hit == null) return false;
        if (!clickTimer.isReady()) return false;
        var res = client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
        client.player.swing(InteractionHand.MAIN_HAND,
                client.player.getItemInHand(InteractionHand.MAIN_HAND).getSwingAnimation(), false);
        clickTimer.scheduleBySpeed(naturalSpeed, 340.0, 120.0, 0.28);
        return res.consumesAction();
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

    private void setKey(KeyMapping key, boolean pressed) {
        if (key != null) {
            key.setDown(pressed);
        }
    }
}
