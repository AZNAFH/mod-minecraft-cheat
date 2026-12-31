package dev.autonoma.util;

import dev.autonoma.core.BotConfig;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.util.Set;

/**
 * Inventory queries, smart tool/food selection, durability guard, and container transfers.
 */
public final class InventoryHelper {
    private static final Set<Item> HARMFUL_FOODS = Set.of(
            Items.ROTTEN_FLESH,
            Items.SPIDER_EYE,
            Items.POISONOUS_POTATO,
            Items.PUFFERFISH,
            Items.CHORUS_FRUIT,
            Items.SUSPICIOUS_STEW
    );

    private InventoryHelper() {}

    /**
     * Compatibility accessor for selected hotbar slot.
     * Note: If compiling against Yarn 1.21.5+/26.x where PlayerInventory.selectedSlot is private,
     * replace the direct field access below with inv.getSelectedSlot() / inv.setSelectedSlot(slot).
     */
    public static int getSelectedHotbarSlot(PlayerInventory inv) {
        return inv.selectedSlot;
    }

    public static void setSelectedHotbarSlot(PlayerInventory inv, int slot) {
        if (slot < 0 || slot > 8) return;
        inv.selectedSlot = slot;
    }

    public static int countEmptyMainSlots(PlayerInventory inv) {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (inv.getStack(i).isEmpty()) {
                empty++;
            }
        }
        return empty;
    }

    public static boolean isInventoryNearFull(PlayerInventory inv, int minEmptyThreshold) {
        return countEmptyMainSlots(inv) <= Math.max(0, minEmptyThreshold);
    }

    public static int countItemByPattern(PlayerInventory inv, String pattern) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                total += st.getCount();
            }
        }
        return total;
    }

    public static int findSlotByPattern(PlayerInventory inv, String pattern, int maxSlotExclusive) {
        for (int i = 0; i < Math.min(maxSlotExclusive, 36); i++) {
            ItemStack st = inv.getStack(i);
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                return i;
            }
        }
        return -1;
    }

    public static boolean isToolOrWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return stack.contains(DataComponentTypes.TOOL)
                || item instanceof ShearsItem
                || item instanceof TridentItem
                || stack.isIn(ItemTags.PICKAXES)
                || stack.isIn(ItemTags.AXES)
                || stack.isIn(ItemTags.SHOVELS)
                || stack.isIn(ItemTags.HOES)
                || stack.isIn(ItemTags.SWORDS);
    }

    public static boolean isArmor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.contains(DataComponentTypes.EQUIPPABLE);
    }

    public static boolean isFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.get(DataComponentTypes.FOOD) != null;
    }

    public static boolean isHarmfulFood(ItemStack stack) {
        return stack != null && HARMFUL_FOODS.contains(stack.getItem());
    }

    public static int getRemainingDurability(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isDamageable()) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, stack.getMaxDamage() - stack.getDamage());
    }

    public static boolean isToolAtRisk(ItemStack stack, int minDurability) {
        if (stack == null || stack.isEmpty() || !stack.isDamageable()) return false;
        return getRemainingDurability(stack) <= Math.max(1, minDurability);
    }

    public static boolean isArmorAtRisk(ClientPlayerEntity player, int minDurability) {
        if (player == null) return false;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : slots) {
            if (isToolAtRisk(player.getEquippedStack(slot), minDurability)) {
                return true;
            }
        }
        return false;
    }

    public static int findBestToolSlot(PlayerInventory inv, BlockState state, int minDurability, boolean respectGuard) {
        int bestSlot = -1;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            if (st.isEmpty()) continue;
            if (respectGuard && isToolOrWeapon(st) && isToolAtRisk(st, minDurability)) {
                continue;
            }
            float speed = st.getMiningSpeedMultiplier(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static int findBestFoodSlot(PlayerInventory inv, boolean allowHarmful) {
        int bestSlot = -1;
        double bestScore = -1.0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            FoodComponent food = st.get(DataComponentTypes.FOOD);
            if (food == null) continue;
            if (!allowHarmful && isHarmfulFood(st)) continue;
            double score = food.nutrition() + food.saturation() * 0.8;
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static int findTorchSlot(PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            if (st.isOf(Items.TORCH) || st.isOf(Items.SOUL_TORCH)) {
                return i;
            }
        }
        return -1;
    }

    public static int findBridgeBlockSlot(PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            if (st.getItem() instanceof BlockItem bi) {
                var b = bi.getBlock();
                if (b == Blocks.COBBLESTONE || b == Blocks.COBBLED_DEEPSLATE
                        || b == Blocks.DIRT || b == Blocks.NETHERRACK
                        || b == Blocks.STONE || b == Blocks.DEEPSLATE
                        || b == Blocks.ANDESITE || b == Blocks.DIORITE || b == Blocks.GRANITE) {
                    return i;
                }
            }
        }
        return -1;
    }

    public static int findReplantSlotForBlock(PlayerInventory inv, String harvestedBlockId) {
        if (harvestedBlockId.endsWith("_log")) {
            String saplingGuess = harvestedBlockId.replace("_log", "_sapling");
            int exact = findSlotByPattern(inv, saplingGuess, 36);
            if (exact >= 0) return exact;
            return findSlotByPattern(inv, "*_sapling", 36);
        }
        if (harvestedBlockId.endsWith("wheat")) return findSlotByPattern(inv, "minecraft:wheat_seeds", 36);
        if (harvestedBlockId.endsWith("carrots")) return findSlotByPattern(inv, "minecraft:carrot", 36);
        if (harvestedBlockId.endsWith("potatoes")) return findSlotByPattern(inv, "minecraft:potato", 36);
        if (harvestedBlockId.endsWith("beetroots")) return findSlotByPattern(inv, "minecraft:beetroot_seeds", 36);
        if (harvestedBlockId.endsWith("nether_wart")) return findSlotByPattern(inv, "minecraft:nether_wart", 36);
        return -1;
    }

    /**
     * Converts a PlayerInventory index (0..35) to a hotbar slot (0..8) by swapping if stored in backpack.
     */
    public static int ensureInHotbar(MinecraftClient client, int invIndex, int preferredHotbarSlot) {
        if (!SafeTickHelper.isInWorld(client) || invIndex < 0 || invIndex > 35) return -1;
        if (invIndex < 9) return invIndex;

        ClientPlayerEntity player = client.player;
        ScreenHandler handler = player.playerScreenHandler;
        int screenSlot = invIndex; // in PlayerScreenHandler: 9..35 match PlayerInventory 9..35
        int targetHotbar = Math.max(0, Math.min(8, preferredHotbarSlot));
        client.interactionManager.clickSlot(handler.syncId, screenSlot, targetHotbar, SlotActionType.SWAP, player);
        return targetHotbar;
    }

    public static int findBestSwapHotbarSlot(PlayerInventory inv) {
        // Prefer an empty slot or non-tool junk slot (avoid overwriting pickaxe/sword/food if possible)
        for (int i = 8; i >= 0; i--) {
            if (inv.getStack(i).isEmpty()) return i;
        }
        for (int i = 8; i >= 0; i--) {
            ItemStack st = inv.getStack(i);
            if (!isToolOrWeapon(st) && !isFood(st) && !st.isOf(Items.TORCH)) {
                return i;
            }
        }
        return 8;
    }

    public static boolean hasSpaceInContainer(ScreenHandler handler, int containerSlots, ItemStack sample) {
        for (int i = 0; i < containerSlots; i++) {
            ItemStack st = handler.getSlot(i).getStack();
            if (st.isEmpty()) return true;
            if (ItemStack.areItemsAndComponentsEqual(st, sample) && st.getCount() < st.getMaxCount()) {
                return true;
            }
        }
        return false;
    }

    public static int findFirstMatchingSlot(ScreenHandler handler, int startInclusive, int endExclusive, String pattern) {
        for (int i = startInclusive; i < Math.min(endExclusive, handler.slots.size()); i++) {
            ItemStack st = handler.getSlot(i).getStack();
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                return i;
            }
        }
        return -1;
    }

    public static int countCategoryInInventory(PlayerInventory inv, BotConfig config, ItemFilter.Category cat) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getStack(i);
            if (!st.isEmpty() && ItemFilter.classify(st, config) == cat) {
                count += st.getCount();
            }
        }
        return count;
    }

    public static String getCurrentToolDurabilitySummary(ClientPlayerEntity player) {
        if (player == null) return "-";
        ItemStack main = player.getMainHandStack();
        if (main.isEmpty() || !main.isDamageable()) return "OK";
        int left = getRemainingDurability(main);
        int max = main.getMaxDamage();
        int pct = max > 0 ? Math.round((left * 100.0f) / max) : 100;
        return left + "/" + max + " (" + pct + "%)";
    }
}
