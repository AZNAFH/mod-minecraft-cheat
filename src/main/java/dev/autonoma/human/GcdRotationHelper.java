package dev.autonoma.human;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Quantizes yaw/pitch deltas using Minecraft's genuine mouse sensitivity GCD formula.
 */
public final class GcdRotationHelper {

    private GcdRotationHelper() {}

    public static float getMouseGcd(Minecraft client) {
        double sensitivity = 0.5;
        if (client != null && client.options != null) {
            sensitivity = client.options.sensitivity().get();
        }
        double f = sensitivity * 0.6 + 0.2;
        double gcd = f * f * f * 8.0 * 0.15;
        return (float) Math.max(0.0005, gcd);
    }

    public static float quantizeDelta(float rawDelta, float gcd) {
        if (gcd <= 0.0f) return rawDelta;
        return Math.round(rawDelta / gcd) * gcd;
    }

    public static float[] computeLookAngles(Vec3 eyePos, Vec3 target) {
        double dx = target.x - eyePos.x;
        double dy = target.y - eyePos.y;
        double dz = target.z - eyePos.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(1e-6, horiz)));
        return new float[]{Mth.wrapDegrees(yaw), Mth.clamp(pitch, -89.5f, 89.5f)};
    }

    public static float wrapAngleDelta(float current, float target) {
        return Mth.wrapDegrees(target - current);
    }
}
