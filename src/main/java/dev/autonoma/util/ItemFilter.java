package dev.autonoma.util;

import dev.autonoma.core.BotConfig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;

/**
 * 3-category item filter (KEEP, STORE, DUMP) supporting exact IDs and wildcard patterns (*).
 */
public final class ItemFilter {

    public enum Category {
        KEEP,
        STORE,
        DUMP
    }

    private ItemFilter() {}

    public static String getItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        return getItemId(stack.getItem());
    }

    public static String getItemId(Item item) {
        if (item == null || item == Items.AIR) return "";
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return id != null ? id.toString() : "";
    }

    public static String normalizeId(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().toLowerCase(Locale.ROOT);
        if (cleaned.isEmpty()) return "";
        if (!cleaned.contains(":") && !cleaned.startsWith("*")) {
            return "minecraft:" + cleaned;
        }
        return cleaned;
    }

    public static Category classify(ItemStack stack, BotConfig config) {
        if (stack == null || stack.isEmpty()) return Category.KEEP;
        String id = getItemId(stack);
        if (matchesAny(id, config.keepItems)) {
            return Category.KEEP;
        }
        if (matchesAny(id, config.dumpItems)) {
            return Category.DUMP;
        }
        if (matchesAny(id, config.storeItems)) {
            return Category.STORE;
        }
        // Protect tools/weapons/armor/food automatically unless explicitly marked for dump
        if (InventoryHelper.isToolOrWeapon(stack) || InventoryHelper.isArmor(stack) || InventoryHelper.isFood(stack)) {
            return Category.KEEP;
        }
        // Default unknown non-equipment items to STORE to avoid accidentally throwing away valuables
        return Category.STORE;
    }

    public static boolean matchesAny(String itemId, List<String> patterns) {
        if (itemId == null || itemId.isEmpty() || patterns == null) return false;
        String lowerId = itemId.toLowerCase(Locale.ROOT);
        for (String rawPattern : patterns) {
            if (rawPattern == null || rawPattern.isBlank()) continue;
            if (matchesPattern(lowerId, rawPattern.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public static boolean matchesPattern(String id, String pattern) {
        if (id == null || pattern == null || pattern.isEmpty()) return false;
        String normalizedId = id.contains(":") ? id : "minecraft:" + id;
        String normalizedPattern = (!pattern.contains(":") && !pattern.startsWith("*")) ? "minecraft:" + pattern : pattern;

        if (normalizedPattern.equals("*")) return true;
        if (!normalizedPattern.contains("*")) {
            return normalizedId.equals(normalizedPattern);
        }
        String[] parts = normalizedPattern.split("\\*", -1);
        int idx = 0;
        if (!parts[0].isEmpty()) {
            if (!normalizedId.startsWith(parts[0])) return false;
            idx = parts[0].length();
        }
        for (int i = 1; i < parts.length - 1; i++) {
            String part = parts[i];
            if (part.isEmpty()) continue;
            int found = normalizedId.indexOf(part, idx);
            if (found < 0) return false;
            idx = found + part.length();
        }
        String last = parts[parts.length - 1];
        if (!last.isEmpty()) {
            return normalizedId.endsWith(last) && normalizedId.length() - last.length() >= idx;
        }
        return true;
    }
}
