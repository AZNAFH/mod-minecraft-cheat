package dev.autonoma.human;

import dev.autonoma.core.BotConfig;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Detects genuine human mouse or WASD movement independently of bot-driven KeyBindings
 * using GLFW hardware state polling + rotation delta comparison (zero fragile bytecode mixins).
 */
public final class ManualOverrideDetector {
    private boolean overrideActive = false;
    private long lastUserInputMs = 0L;
    private float prevYaw = Float.NaN;
    private float prevPitch = Float.NaN;
    private double prevCursorX = Double.NaN;
    private double prevCursorY = Double.NaN;

    public boolean pollUserIntervention(MinecraftClient client, BotConfig config,
                                        SpringCameraController camera, HumanInputDriver input,
                                        boolean botActive) {
        if (!SafeTickHelper.isInWorld(client) || !config.manualOverrideEnabled) {
            overrideActive = false;
            return false;
        }
        if (client.currentScreen != null) {
            // While GUI screen is open, skip mouse intervention triggers
            prevCursorX = Double.NaN;
            prevCursorY = Double.NaN;
            return overrideActive;
        }

        long now = System.currentTimeMillis();
        long window = client.getWindow().getHandle();
        boolean userMoved = false;

        // 1. Check real hardware WASD/space movement keys NOT currently pressed by bot
        boolean realW = isKeyDown(window, GLFW.GLFW_KEY_W) && !input.isBotForward();
        boolean realS = isKeyDown(window, GLFW.GLFW_KEY_S) && !input.isBotBack();
        boolean realA = isKeyDown(window, GLFW.GLFW_KEY_A) && !input.isBotLeft();
        boolean realD = isKeyDown(window, GLFW.GLFW_KEY_D) && !input.isBotRight();
        if (realW || realS || realA || realD) {
            userMoved = true;
        }

        // 2. Check genuine player yaw/pitch delta outside SpringCameraController output
        float curYaw = client.player.getYaw();
        float curPitch = client.player.getPitch();
        if (botActive && !Float.isNaN(prevYaw)) {
            float refYaw = Float.isNaN(camera.getLastAppliedYaw()) ? prevYaw : camera.getLastAppliedYaw();
            float refPitch = Float.isNaN(camera.getLastAppliedPitch()) ? prevPitch : camera.getLastAppliedPitch();
            float dy = Math.abs(GcdRotationHelper.wrapAngleDelta(refYaw, curYaw));
            float dp = Math.abs(curPitch - refPitch);
            if ((now - camera.getLastBotMoveMs()) > 65L && (dy > 2.2f || dp > 2.2f)) {
                userMoved = true;
            }
        }

        // 3. Secondary check via GLFW cursor delta during unlocked ticks
        double[] cx = new double[1];
        double[] cy = new double[1];
        GLFW.glfwGetCursorPos(window, cx, cy);
        if (overrideActive && !Double.isNaN(prevCursorX)) {
            if (Math.hypot(cx[0] - prevCursorX, cy[0] - prevCursorY) > 6.0) {
                userMoved = true;
            }
        }
        prevCursorX = cx[0];
        prevCursorY = cy[0];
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

    public void clearOverride(MinecraftClient client, SpringCameraController camera) {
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

    private boolean isKeyDown(long window, int glfwKey) {
        return InputUtil.isKeyPressed(window, glfwKey);
    }
}
