package dev.autonoma.human;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Quantizes yaw/pitch deltas using Minecraft's genuine mouse sensitivity GCD formula.
 */
public final class GcdRotationHelper {

    private GcdRotationHelper() {}

    public static float getMouseGcd(MinecraftClient client) {
        double sensitivity = 0.5;
        if (client != null && client.options != null) {
            sensitivity = client.options.getMouseSensitivity().getValue();
        }
        double f = sensitivity * 0.6 + 0.2;
        double gcd = f * f * f * 8.0 * 0.15;
        return (float) Math.max(0.0005, gcd);
    }

    public static float quantizeDelta(float rawDelta, float gcd) {
        if (gcd <= 0.0f) return rawDelta;
        return Math.round(rawDelta / gcd) * gcd;
    }

    public static float[] computeLookAngles(Vec3d eyePos, Vec3d target) {
        double dx = target.x - eyePos.x;
        double dy = target.y - eyePos.y;
        double dz = target.z - eyePos.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(1e-6, horiz)));
        return new float[]{MathHelper.wrapDegrees(yaw), MathHelper.clamp(pitch, -89.5f, 89.5f)};
    }

    public static float wrapAngleDelta(float current, float target) {
        return MathHelper.wrapDegrees(target - current);
    }
}
