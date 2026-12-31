package dev.autonoma.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Guards against null player/world/interaction manager and throttles chat notifications.
 */
public final class SafeTickHelper {
    private static final Map<String, Long> LAST_NOTICE_MS = new ConcurrentHashMap<>();

    private SafeTickHelper() {}

    public static boolean isInWorld(MinecraftClient client) {
        return client != null
                && client.player != null
                && client.world != null
                && client.interactionManager != null
                && client.getNetworkHandler() != null;
    }

    public static String getCurrentDimension(MinecraftClient client) {
        if (client == null || client.world == null) {
            return "minecraft:overworld";
        }
        return client.world.getRegistryKey().getValue().toString();
    }

    public static boolean isChunkLoaded(ClientWorld world, BlockPos pos) {
        if (world == null || pos == null) return false;
        return world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static void sendChat(MinecraftClient client, String message, Formatting color) {
        if (client == null || client.player == null || message == null) return;
        Text prefixed = Text.literal("[Autonoma] ").formatted(Formatting.AQUA)
                .append(Text.literal(message).formatted(color != null ? color : Formatting.WHITE));
        client.player.sendMessage(prefixed, false);
    }

    public static void sendActionBar(MinecraftClient client, String message, Formatting color) {
        if (client == null || client.player == null || message == null) return;
        client.player.sendMessage(Text.literal(message).formatted(color != null ? color : Formatting.WHITE), true);
    }

    public static void sendThrottledChat(MinecraftClient client, String key, long cooldownMs, String message, Formatting color) {
        long now = System.currentTimeMillis();
        Long prev = LAST_NOTICE_MS.get(key);
        if (prev != null && (now - prev) < cooldownMs) {
            return;
        }
        LAST_NOTICE_MS.put(key, now);
        sendChat(client, message, color);
    }

    public static void clearThrottles() {
        LAST_NOTICE_MS.clear();
    }

    public static String formatDuration(long elapsedSeconds) {
        long h = elapsedSeconds / 3600;
        long m = (elapsedSeconds % 3600) / 60;
        long s = elapsedSeconds % 60;
        if (h > 0) {
            return String.format("%d:%02d:%02d", h, m, s);
        }
        return String.format("%02d:%02d", m, s);
    }
}
