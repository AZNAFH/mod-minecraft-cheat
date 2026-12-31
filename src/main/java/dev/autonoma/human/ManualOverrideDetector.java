package dev.autonoma.human;

import dev.autonoma.core.BotConfig;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Detects genuine human mouse or WASD movement independently of bot-driven KeyMappings
 * using hardware key polling and rotation delta comparison.
 */
public final class ManualOverrideDetector {
    private boolean overrideActive = false;
    private long lastUserInputMs = 0L;
    private float prevYaw = Float.NaN;
    private float prevPitch = Float.NaN;

    public boolean pollUserIntervention(Minecraft client, BotConfig config,
                                        SpringCameraController camera, HumanInputDriver input,
                                        boolean botActive) {
        if (!SafeTickHelper.isInWorld(client) || !config.manualOverrideEnabled) {
            overrideActive = false;
            return false;
        }
        if (client.gui.screen() != null) {
            // While GUI screen is open, skip mouse intervention triggers
            return overrideActive;
        }

        long now = System.currentTimeMillis();
        boolean userMoved = false;

        // 1. Check real hardware WASD/space movement keys NOT currently pressed by bot
        boolean realW = isKeyDown(client, InputConstants.KEY_W) && !input.isBotForward();
        boolean realS = isKeyDown(client, InputConstants.KEY_S) && !input.isBotBack();
        boolean realA = isKeyDown(client, InputConstants.KEY_A) && !input.isBotLeft();
        boolean realD = isKeyDown(client, InputConstants.KEY_D) && !input.isBotRight();
        if (realW || realS || realA || realD) {
            userMoved = true;
        }

        // 2. Check genuine player yaw/pitch delta outside SpringCameraController output
        float curYaw = client.player.getYRot();
        float curPitch = client.player.getXRot();
        if (!Float.isNaN(prevYaw)) {
            float refYaw = botActive && !Float.isNaN(camera.getLastAppliedYaw())
                    ? camera.getLastAppliedYaw() : prevYaw;
            float refPitch = botActive && !Float.isNaN(camera.getLastAppliedPitch())
                    ? camera.getLastAppliedPitch() : prevPitch;
            float dy = Math.abs(GcdRotationHelper.wrapAngleDelta(refYaw, curYaw));
            float dp = Math.abs(curPitch - refPitch);
            if ((!botActive || (now - camera.getLastBotMoveMs()) > 65L) && (dy > 2.2f || dp > 2.2f)) {
                userMoved = true;
            }
        }

        prevYaw = curYaw;
        prevPitch = curPitch;

        if (userMoved) {
            lastUserInputMs = now;
            if (!overrideActive && botActive) {
                overrideActive = true;
                camera.syncFromPlayer(client);
                return true;
            }
        }
        return overrideActive;
    }

    public boolean shouldAutoResume(BotConfig config) {
        if (!overrideActive || !config.manualOverrideAutoResume) return false;
        long idleMs = System.currentTimeMillis() - lastUserInputMs;
        return idleMs >= Math.max(2, config.manualOverrideResumeSeconds) * 1000L;
    }

    public void clearOverride(Minecraft client, SpringCameraController camera) {
        overrideActive = false;
        camera.syncFromPlayer(client);
        prevYaw = Float.NaN;
        prevPitch = Float.NaN;
    }

    public boolean isOverrideActive() {
        return overrideActive;
    }

    public long getSecondsUntilResume(BotConfig config) {
        if (!overrideActive || !config.manualOverrideAutoResume) return -1;
        long target = Math.max(2, config.manualOverrideResumeSeconds) * 1000L;
        long left = Math.max(0L, target - (System.currentTimeMillis() - lastUserInputMs));
        return (left + 999L) / 1000L;
    }

    private boolean isKeyDown(Minecraft client, int key) {
        return InputConstants.isKeyDown(client.getWindow().handle(), key);
    }
}
