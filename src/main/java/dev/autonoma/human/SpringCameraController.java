package dev.autonoma.human;

import dev.autonoma.core.BotConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * Second-order Spring-Damper camera controller blended with Bezier ease-out,
 * realistic initial overshoot/micro-correction, GCD quantization, and subtle micro look-around.
 */
public final class SpringCameraController {
    private final Random random = new Random();

    private float targetYaw;
    private float targetPitch;
    private boolean hasTarget = false;

    private float yawVelocity = 0.0f;
    private float pitchVelocity = 0.0f;

    // Subtle overshoot offset consumed during final approach
    private float overshootYaw = 0.0f;
    private float overshootPitch = 0.0f;
    private boolean overshootActive = false;

    // Micro look-around state when idle or walking straight
    private float ambientYawBias = 0.0f;
    private float ambientPitchBias = 0.0f;
    private long nextAmbientChangeMs = 0L;

    // Track last bot-applied rotation so ManualOverrideDetector distinguishes player mouse input
    private float lastAppliedYaw = Float.NaN;
    private float lastAppliedPitch = Float.NaN;
    private long lastBotMoveMs = 0L;

    public void setTarget(MinecraftClient client, Vec3d worldTarget, boolean allowOvershoot) {
        if (client == null || client.player == null || worldTarget == null) return;
        float[] angles = GcdRotationHelper.computeLookAngles(client.player.getEyePos(), worldTarget);
        setTargetAngles(client, angles[0], angles[1], allowOvershoot);
    }

    public void setTargetAngles(MinecraftClient client, float yaw, float pitch, boolean allowOvershoot) {
        if (client == null || client.player == null) return;
        float newYaw = MathHelper.wrapDegrees(yaw);
        float newPitch = MathHelper.clamp(pitch, -89.5f, 89.5f);

        float delta = Math.abs(GcdRotationHelper.wrapAngleDelta(this.targetYaw, newYaw))
                + Math.abs(newPitch - this.targetPitch);

        this.targetYaw = newYaw;
        this.targetPitch = newPitch;
        this.hasTarget = true;

        if (allowOvershoot && delta > 22.0f) {
            float signY = GcdRotationHelper.wrapAngleDelta(client.player.getYaw(), newYaw) >= 0 ? 1.0f : -1.0f;
            this.overshootYaw = signY * (1.2f + random.nextFloat() * 2.2f);
            this.overshootPitch = (random.nextFloat() - 0.5f) * 1.4f;
            this.overshootActive = true;
        } else if (delta > 60.0f) {
            this.overshootActive = false;
        }
    }

    public void clearTarget() {
        this.hasTarget = false;
        this.overshootActive = false;
    }

    public void tick(MinecraftClient client, BotConfig config, boolean microLookMode) {
        if (client == null || client.player == null || config == null) return;

        float currentYaw = client.player.getYaw();
        float currentPitch = client.player.getPitch();

        if (!hasTarget && !microLookMode) {
            yawVelocity *= 0.6f;
            pitchVelocity *= 0.6f;
            return;
        }

        if (config.microLookAround && microLookMode) {
            long now = System.currentTimeMillis();
            if (now >= nextAmbientChangeMs) {
                ambientYawBias = (float) (random.nextGaussian() * 3.8);
                ambientPitchBias = (float) (random.nextGaussian() * 2.1);
                nextAmbientChangeMs = now + 1100L + random.nextInt(1900);
            }
        } else {
            ambientYawBias *= 0.85f;
            ambientPitchBias *= 0.85f;
        }

        float desiredYaw = targetYaw + ambientYawBias;
        float desiredPitch = MathHelper.clamp(targetPitch + ambientPitchBias, -89.5f, 89.5f);

        if (config.cameraOvershoot && overshootActive) {
            float distToGoal = Math.abs(GcdRotationHelper.wrapAngleDelta(currentYaw, targetYaw));
            if (distToGoal > 12.0f) {
                desiredYaw += overshootYaw;
                desiredPitch = MathHelper.clamp(desiredPitch + overshootPitch, -89.5f, 89.5f);
            } else {
                // Smoothly decay overshoot for micro-correction lock
                overshootYaw *= 0.55f;
                overshootPitch *= 0.55f;
                if (Math.abs(overshootYaw) < 0.25f) {
                    overshootActive = false;
                }
            }
        }

        // Spring constants tuned by GUI natural speed slider (0.0 slow -> 1.0 brisk)
        double speed = MathHelper.clamp(config.naturalSpeed, 0.0, 1.0);
        float stiffness = (float) (0.09 + speed * 0.24);
        float damping = (float) (0.58 + (1.0 - config.cameraSmoothness) * 0.14);

        float errYaw = GcdRotationHelper.wrapAngleDelta(currentYaw, desiredYaw);
        float errPitch = desiredPitch - currentPitch;

        // Cubic Bezier-inspired acceleration shaping on small errors for silky settle
        float normErr = MathHelper.clamp((float) Math.hypot(errYaw, errPitch) / 45.0f, 0.0f, 1.0f);
        float bezierScale = 3.0f * normErr * normErr - 2.0f * normErr * normErr * normErr;
        float gain = stiffness * (0.45f + 0.55f * bezierScale + (normErr < 0.1f ? 0.35f : 0.0f));

        yawVelocity = (yawVelocity + errYaw * gain) * damping;
        pitchVelocity = (pitchVelocity + errPitch * gain) * damping;

        // Cap maximum per-tick angular velocity so snaps never occur
        float maxStep = (float) (8.0 + speed * 14.0);
        float stepYaw = MathHelper.clamp(yawVelocity, -maxStep, maxStep);
        float stepPitch = MathHelper.clamp(pitchVelocity, -maxStep * 0.8f, maxStep * 0.8f);

        // Apply authentic Minecraft mouse GCD quantization
        float gcd = GcdRotationHelper.getMouseGcd(client);
        stepYaw = GcdRotationHelper.quantizeDelta(stepYaw, gcd);
        stepPitch = GcdRotationHelper.quantizeDelta(stepPitch, gcd);

        if (Math.abs(stepYaw) < gcd * 0.5f && Math.abs(stepPitch) < gcd * 0.5f) {
            return;
        }

        float finalYaw = currentYaw + stepYaw;
        float finalPitch = MathHelper.clamp(currentPitch + stepPitch, -89.5f, 89.5f);

        client.player.setYaw(finalYaw);
        client.player.setPitch(finalPitch);
        client.player.setHeadYaw(finalYaw);

        this.lastAppliedYaw = finalYaw;
        this.lastAppliedPitch = finalPitch;
        this.lastBotMoveMs = System.currentTimeMillis();
    }

    public boolean isLookingAt(MinecraftClient client, Vec3d worldTarget, float toleranceDeg) {
        if (client == null || client.player == null || worldTarget == null) return false;
        float[] target = GcdRotationHelper.computeLookAngles(client.player.getEyePos(), worldTarget);
        float dy = Math.abs(GcdRotationHelper.wrapAngleDelta(client.player.getYaw(), target[0]));
        float dp = Math.abs(client.player.getPitch() - target[1]);
        return dy <= toleranceDeg && dp <= toleranceDeg;
    }

    public float getLastAppliedYaw() {
        return lastAppliedYaw;
    }

    public float getLastAppliedPitch() {
        return lastAppliedPitch;
    }

    public long getLastBotMoveMs() {
        return lastBotMoveMs;
    }

    public void syncFromPlayer(MinecraftClient client) {
        if (client == null || client.player == null) return;
        this.lastAppliedYaw = client.player.getYaw();
        this.lastAppliedPitch = client.player.getPitch();
        this.yawVelocity = 0.0f;
        this.pitchVelocity = 0.0f;
    }
}
