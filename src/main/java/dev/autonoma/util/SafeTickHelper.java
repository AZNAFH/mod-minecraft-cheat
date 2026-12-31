package dev.autonoma.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Guards against null player/world/interaction manager and throttles chat notifications.
 */
public final class SafeTickHelper {
    private static final Map<String, Long> LAST_NOTICE_MS = new ConcurrentHashMap<>();

    private SafeTickHelper() {}

    public static boolean isInWorld(Minecraft client) {
        return client != null
                && client.player != null
                && client.level != null
                && client.gameMode != null
                && client.getConnection() != null;
    }

    public static String getCurrentDimension(Minecraft client) {
        if (client == null || client.level == null) {
            return "minecraft:overworld";
        }
        return client.level.dimension().identifier().toString();
    }

    public static boolean isChunkLoaded(ClientLevel world, BlockPos pos) {
        if (world == null || pos == null) return false;
        return world.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static void sendChat(Minecraft client, String message, ChatFormatting color) {
        if (client == null || client.player == null || message == null) return;
        Component prefixed = Component.literal("[Autonoma] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(message).withStyle(color != null ? color : ChatFormatting.WHITE));
        client.gui.chatListener().handleSystemMessage(prefixed, false);
    }

    public static void sendActionBar(Minecraft client, String message, ChatFormatting color) {
        if (client == null || client.player == null || message == null) return;
        client.gui.chatListener().handleOverlay(
                Component.literal(message).withStyle(color != null ? color : ChatFormatting.WHITE));
    }

    public static void sendThrottledChat(Minecraft client, String key, long cooldownMs, String message, ChatFormatting color) {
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
