package dev.autonoma.util;

import dev.autonoma.core.BotConfig;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;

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

    /** Compatibility accessor for the selected hotbar slot. */
    public static int getSelectedHotbarSlot(Inventory inv) {
        return inv.getSelectedSlot();
    }

    public static void setSelectedHotbarSlot(Inventory inv, int slot) {
        if (slot < 0 || slot > 8) return;
        inv.setSelectedSlot(slot);
    }

    public static int countEmptyMainSlots(Inventory inv) {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (inv.getItem(i).isEmpty()) {
                empty++;
            }
        }
        return empty;
    }

    public static boolean isInventoryNearFull(Inventory inv, int minEmptyThreshold) {
        return countEmptyMainSlots(inv) <= Math.max(0, minEmptyThreshold);
    }

    public static int countItemByPattern(Inventory inv, String pattern) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                total += st.getCount();
            }
        }
        return total;
    }

    public static int findSlotByPattern(Inventory inv, String pattern, int maxSlotExclusive) {
        for (int i = 0; i < Math.min(maxSlotExclusive, 36); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                return i;
            }
        }
        return -1;
    }

    public static boolean isToolOrWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return stack.get(DataComponents.TOOL) != null
                || item instanceof ShearsItem
                || item instanceof TridentItem
                || item.builtInRegistryHolder().is(ItemTags.PICKAXES)
                || item.builtInRegistryHolder().is(ItemTags.AXES)
                || item.builtInRegistryHolder().is(ItemTags.SHOVELS)
                || item.builtInRegistryHolder().is(ItemTags.HOES)
                || item.builtInRegistryHolder().is(ItemTags.SWORDS);
    }

    public static boolean isArmor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.get(DataComponents.EQUIPPABLE) != null;
    }

    public static boolean isFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.get(DataComponents.FOOD) != null;
    }

    public static boolean isHarmfulFood(ItemStack stack) {
        return stack != null && HARMFUL_FOODS.contains(stack.getItem());
    }

    public static int getRemainingDurability(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isDamageableItem()) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
    }

    public static boolean isToolAtRisk(ItemStack stack, int minDurability) {
        if (stack == null || stack.isEmpty() || !stack.isDamageableItem()) return false;
        return getRemainingDurability(stack) <= Math.max(1, minDurability);
    }

    public static boolean isArmorAtRisk(LocalPlayer player, int minDurability) {
        if (player == null) return false;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : slots) {
            if (isToolAtRisk(player.getItemBySlot(slot), minDurability)) {
                return true;
            }
        }
        return false;
    }

    public static int findBestToolSlot(Inventory inv, BlockState state, int minDurability, boolean respectGuard) {
        int bestSlot = -1;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            if (respectGuard && isToolOrWeapon(st) && isToolAtRisk(st, minDurability)) {
                continue;
            }
            float speed = st.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static int findBestFoodSlot(Inventory inv, boolean allowHarmful) {
        int bestSlot = -1;
        double bestScore = -1.0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            FoodProperties food = st.get(DataComponents.FOOD);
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

    public static int findTorchSlot(Inventory inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.TORCH) || st.is(Items.SOUL_TORCH)) {
                return i;
            }
        }
        return -1;
    }

    public static int findBridgeBlockSlot(Inventory inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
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

    public static int findReplantSlotForBlock(Inventory inv, String harvestedBlockId) {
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
     * Converts a Inventory index (0..35) to a hotbar slot (0..8) by swapping if stored in backpack.
     */
    public static int ensureInHotbar(Minecraft client, int invIndex, int preferredHotbarSlot) {
        if (!SafeTickHelper.isInWorld(client) || invIndex < 0 || invIndex > 35) return -1;
        if (invIndex < 9) return invIndex;

        LocalPlayer player = client.player;
        AbstractContainerMenu handler = player.inventoryMenu;
        int screenSlot = invIndex; // in PlayerScreenHandler: 9..35 match Inventory 9..35
        int targetHotbar = Math.max(0, Math.min(8, preferredHotbarSlot));
        client.gameMode.handleInventoryMouseClick(handler.containerId, screenSlot, targetHotbar, ContainerInput.SWAP, player);
        return targetHotbar;
    }

    public static int findBestSwapHotbarSlot(Inventory inv) {
        // Prefer an empty slot or non-tool junk slot (avoid overwriting pickaxe/sword/food if possible)
        for (int i = 8; i >= 0; i--) {
            if (inv.getItem(i).isEmpty()) return i;
        }
        for (int i = 8; i >= 0; i--) {
            ItemStack st = inv.getItem(i);
            if (!isToolOrWeapon(st) && !isFood(st) && !st.is(Items.TORCH)) {
                return i;
            }
        }
        return 8;
    }

    public static boolean hasSpaceInContainer(AbstractContainerMenu handler, int containerSlots, ItemStack sample) {
        for (int i = 0; i < containerSlots; i++) {
            ItemStack st = handler.getSlot(i).getItem();
            if (st.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(st, sample) && st.getCount() < st.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    public static int findFirstMatchingSlot(AbstractContainerMenu handler, int startInclusive, int endExclusive, String pattern) {
        for (int i = startInclusive; i < Math.min(endExclusive, handler.slots.size()); i++) {
            ItemStack st = handler.getSlot(i).getItem();
            if (!st.isEmpty() && ItemFilter.matchesPattern(ItemFilter.getItemId(st), pattern)) {
                return i;
            }
        }
        return -1;
    }

    public static int countCategoryInInventory(Inventory inv, BotConfig config, ItemFilter.Category cat) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && ItemFilter.classify(st, config) == cat) {
                count += st.getCount();
            }
        }
        return count;
    }

    public static String getCurrentToolDurabilitySummary(LocalPlayer player) {
        if (player == null) return "-";
        ItemStack main = player.getMainHandItem();
        if (main.isEmpty() || !main.isDamageableItem()) return "OK";
        int left = getRemainingDurability(main);
        int max = main.getMaxDamage();
        int pct = max > 0 ? Math.round((left * 100.0f) / max) : 100;
        return left + "/" + max + " (" + pct + "%)";
    }
}
