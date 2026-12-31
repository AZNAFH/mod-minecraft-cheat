package dev.autonoma.modules;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotState;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.pathfinding.PathFollower;
import dev.autonoma.util.InventoryHelper;
import dev.autonoma.util.ItemFilter;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.MerchantScreen;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.network.packet.c2s.play.SelectMerchantTradeC2SPacket;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Full Auto Villager Trading:
 * iterates crosshair-tagged villagers (or scans nearby), matches input->output trade rules,
 * checks TradeOffer.isDisabled() stock status, triggers supply restock when inputs run out,
 * paces clicks with Gaussian timing, and summarizes total trades completed.
 */
public final class VillagerTradingModule implements AutomationModule {
    private final List<String> queueUuids = new ArrayList<>();
    private final Map<String, Integer> tradesPerRule = new HashMap<>();
    private int currentVillagerIdx = 0;
    private VillagerEntity activeVillager = null;
    private BlockPos activeTarget = null;
    private boolean finished = false;
    private String requestedRestockPattern = null;

    private enum Phase {
        WALK_TO_VILLAGER,
        OPEN_WAIT,
        TRADING,
        DONE
    }

    private Phase phase = Phase.WALK_TO_VILLAGER;

    public String consumeRestockRequest() {
        String p = requestedRestockPattern;
        requestedRestockPattern = null;
        return p;
    }

    @Override
    public String getId() {
        return "trading";
    }

    @Override
    public BotState getPrimaryState() {
        return BotState.TRADING;
    }

    @Override
    public void start(MinecraftClient client, BotConfig config, BotContext ctx) {
        queueUuids.clear();
        tradesPerRule.clear();
        currentVillagerIdx = 0;
        activeVillager = null;
        activeTarget = null;
        requestedRestockPattern = null;
        finished = false;
        phase = Phase.WALK_TO_VILLAGER;

        if (!config.registeredVillagers.isEmpty()) {
            for (BotConfig.VillagerRecord r : config.registeredVillagers) {
                queueUuids.add(r.uuid);
            }
        } else if (SafeTickHelper.isInWorld(client)) {
            scanNearbyVillagers(client, config, false);
        }

        if (queueUuids.isEmpty()) {
            SafeTickHelper.sendChat(client, "Tidak ada Villager terdaftar atau di sekitar! Tandai dengan crosshair [G].", Formatting.YELLOW);
            finished = true;
        }
        AutonomaLog.info("VillagerTradingModule dimulai (" + queueUuids.size() + " villager).");
    }

    public int scanNearbyVillagers(MinecraftClient client, BotConfig config, boolean saveToConfig) {
        if (!SafeTickHelper.isInWorld(client)) return 0;
        Box box = client.player.getBoundingBox().expand(config.villagerScanRadius);
        List<VillagerEntity> found = client.world.getEntitiesByClass(VillagerEntity.class, box, VillagerEntity::isAlive);
        String dim = SafeTickHelper.getCurrentDimension(client);
        int added = 0;
        for (VillagerEntity v : found) {
            String id = v.getUuidAsString();
            if (!queueUuids.contains(id)) queueUuids.add(id);
            if (saveToConfig && config.registeredVillagers.stream().noneMatch(r -> r.uuid.equals(id))) {
                BotConfig.VillagerRecord rec = new BotConfig.VillagerRecord();
                rec.uuid = id;
                rec.label = v.getVillagerData().getProfession().toString();
                rec.lastKnownPos = dev.autonoma.util.BlockPosKey.of(v.getBlockPos(), dim);
                config.registeredVillagers.add(rec);
                added++;
            }
        }
        return saveToConfig ? added : found.size();
    }

    @Override
    public void stop(MinecraftClient client, BotContext ctx, HumanInputDriver input) {
        activeVillager = null;
        activeTarget = null;
        if (client != null && client.currentScreen instanceof MerchantScreen) {
            client.player.closeHandledScreen();
        }
    }

    @Override
    public boolean isFinished() {
        return finished;
    }

    @Override
    public BlockPos getActiveTargetPos() {
        return activeTarget;
    }

    @Override
    public boolean tick(MinecraftClient client, BotConfig config, BotContext ctx,
                        PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client) || finished) return false;

        ctx.state = BotState.TRADING;
        ctx.progressText = "Transaksi: " + ctx.totalTradesCompleted;

        return switch (phase) {
            case WALK_TO_VILLAGER -> tickWalk(client, config, ctx, follower, camera, input);
            case OPEN_WAIT -> {
                if (client.player.currentScreenHandler instanceof MerchantScreenHandler) {
                    input.scheduleNextGuiClick(config.naturalSpeed);
                    phase = Phase.TRADING;
                } else if (input.isReactionReady()) {
                    phase = Phase.WALK_TO_VILLAGER;
                }
                yield false;
            }
            case TRADING -> tickTradeScreen(client, config, ctx, input);
            case DONE -> {
                finished = true;
                yield false;
            }
        };
    }

    private boolean tickWalk(MinecraftClient client, BotConfig config, BotContext ctx,
                             PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (currentVillagerIdx >= queueUuids.size()) {
            SafeTickHelper.sendChat(client, "Trading selesai. Total transaksi: " + ctx.totalTradesCompleted + ".", Formatting.GREEN);
            finished = true;
            phase = Phase.DONE;
            return false;
        }

        String uuid = queueUuids.get(currentVillagerIdx);
        activeVillager = RaytraceTagger.findVillagerByUuid(client, uuid);
        if (activeVillager == null || !activeVillager.isAlive()) {
            currentVillagerIdx++;
            return false;
        }

        activeTarget = activeVillager.getBlockPos();
        double dist = client.player.distanceTo(activeVillager);
        ctx.distanceToTarget = dist;
        ctx.statusText = "Villager #" + (currentVillagerIdx + 1) + "/" + queueUuids.size();

        if (dist > 3.6 || !RaytraceTagger.hasEntityLineOfSight(client, activeVillager)) {
            follower.requestGoal(client, config, activeTarget, 2.3, false, false);
            follower.tick(client, config, camera, input);
            return true;
        }

        follower.clear(client, input);
        input.stopMovement(client);
        camera.setTarget(client, activeVillager.getEyePos(), false);
        if (camera.isLookingAt(client, activeVillager.getEyePos(), 16.0f) && input.isClickReady()) {
            client.interactionManager.interactEntity(client.player, activeVillager, Hand.MAIN_HAND);
            client.player.swingHand(Hand.MAIN_HAND);
            input.triggerReactionDelay(config.naturalSpeed, 650.0, 260.0);
            phase = Phase.OPEN_WAIT;
        }
        return false;
    }

    private boolean tickTradeScreen(MinecraftClient client, BotConfig config, BotContext ctx, HumanInputDriver input) {
        if (!(client.player.currentScreenHandler instanceof MerchantScreenHandler handler)) {
            phase = Phase.WALK_TO_VILLAGER;
            return false;
        }
        // Guard if villager drifted out of reach
        if (activeVillager != null && (!activeVillager.isAlive() || client.player.distanceTo(activeVillager) > 6.5)) {
            client.player.closeHandledScreen();
            phase = Phase.WALK_TO_VILLAGER;
            return false;
        }
        if (!input.isClickReady()) return false;

        TradeOfferList offers = handler.getRecipes();
        for (int i = 0; i < offers.size(); i++) {
            TradeOffer offer = offers.get(i);
            if (offer.isDisabled()) continue;

            BotConfig.TradeFilterRule matchedRule = findMatchingRule(offer, config);
            if (matchedRule == null) continue;

            String ruleKey = matchedRule.inputItem + "->" + matchedRule.outputItem;
            int done = tradesPerRule.getOrDefault(ruleKey, 0);
            if (done >= matchedRule.maxTrades) continue;

            String buyId = ItemFilter.getItemId(offer.getDisplayedFirstBuyItem());
            int need = offer.getDisplayedFirstBuyItem().getCount();
            int have = InventoryHelper.countItemByPattern(client.player.getInventory(), buyId);

            if (have < need) {
                if (config.tradeAutoRestock && !config.supplyChests.isEmpty()) {
                    client.player.closeHandledScreen();
                    requestedRestockPattern = buyId;
                    AutonomaLog.info("Stok input trading habis (" + buyId + "), meminta restock...");
                    return false;
                }
                continue;
            }

            // Execute selected trade naturally
            handler.setRecipeIndex(i);
            handler.switchTo(i);
            client.getNetworkHandler().sendPacket(new SelectMerchantTradeC2SPacket(i));
            // Shift-click result slot (slot 2) to purchase once
            client.interactionManager.clickSlot(handler.syncId, 2, 0, SlotActionType.QUICK_MOVE, client.player);

            tradesPerRule.put(ruleKey, done + 1);
            ctx.totalTradesCompleted++;
            ctx.progressText = "Transaksi: " + ctx.totalTradesCompleted;
            input.scheduleNextGuiClick(config.naturalSpeed);
            return false;
        }

        // No more active matching offers on this villager -> move to next
        client.player.closeHandledScreen();
        currentVillagerIdx++;
        phase = Phase.WALK_TO_VILLAGER;
        return false;
    }

    private BotConfig.TradeFilterRule findMatchingRule(TradeOffer offer, BotConfig config) {
        String in1 = ItemFilter.getItemId(offer.getDisplayedFirstBuyItem());
        String out = ItemFilter.getItemId(offer.getSellItem());
        for (BotConfig.TradeFilterRule r : config.tradeRules) {
            if (ItemFilter.matchesPattern(in1, r.inputItem) && ItemFilter.matchesPattern(out, r.outputItem)) {
                return r;
            }
        }
        return null;
    }
}
