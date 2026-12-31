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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Full Auto Villager Trading:
 * iterates crosshair-tagged villagers (or scans nearby), matches input->output trade rules,
 * checks MerchantOffer.isOutOfStock() status, triggers supply restock when inputs run out,
 * paces clicks with Gaussian timing, and summarizes total trades completed.
 */
public final class VillagerTradingModule implements AutomationModule {
    private final List<String> queueUuids = new ArrayList<>();
    private final Map<String, Integer> tradesPerRule = new HashMap<>();
    private int currentVillagerIdx = 0;
    private Villager activeVillager = null;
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
    public void start(Minecraft client, BotConfig config, BotContext ctx) {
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
            SafeTickHelper.sendChat(client, "Tidak ada Villager terdaftar atau di sekitar! Tandai dengan crosshair [G].", ChatFormatting.YELLOW);
            finished = true;
        }
        AutonomaLog.info("VillagerTradingModule dimulai (" + queueUuids.size() + " villager).");
    }

    public int scanNearbyVillagers(Minecraft client, BotConfig config, boolean saveToConfig) {
        if (!SafeTickHelper.isInWorld(client)) return 0;
        AABB box = client.player.getBoundingBox().inflate(config.villagerScanRadius);
        List<Villager> found = client.level.getEntitiesOfClass(Villager.class, box, Villager::isAlive);
        String dim = SafeTickHelper.getCurrentDimension(client);
        int added = 0;
        for (Villager v : found) {
            String id = v.getStringUUID();
            if (!queueUuids.contains(id)) queueUuids.add(id);
            if (saveToConfig && config.registeredVillagers.stream().noneMatch(r -> r.uuid.equals(id))) {
                BotConfig.VillagerRecord rec = new BotConfig.VillagerRecord();
                rec.uuid = id;
                rec.label = v.getVillagerData().profession().value().toString();
                rec.lastKnownPos = dev.autonoma.util.BlockPosKey.of(v.blockPosition(), dim);
                config.registeredVillagers.add(rec);
                added++;
            }
        }
        return saveToConfig ? added : found.size();
    }

    @Override
    public void stop(Minecraft client, BotContext ctx, HumanInputDriver input) {
        activeVillager = null;
        activeTarget = null;
        if (client != null && client.gui.screen() instanceof MerchantScreen) {
            client.player.closeContainer();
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
    public boolean tick(Minecraft client, BotConfig config, BotContext ctx,
                        PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (!SafeTickHelper.isInWorld(client) || finished) return false;

        ctx.state = BotState.TRADING;
        ctx.progressText = "Transaksi: " + ctx.totalTradesCompleted;

        return switch (phase) {
            case WALK_TO_VILLAGER -> tickWalk(client, config, ctx, follower, camera, input);
            case OPEN_WAIT -> {
                if (client.player.containerMenu instanceof MerchantMenu) {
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

    private boolean tickWalk(Minecraft client, BotConfig config, BotContext ctx,
                             PathFollower follower, SpringCameraController camera, HumanInputDriver input) {
        if (currentVillagerIdx >= queueUuids.size()) {
            SafeTickHelper.sendChat(client, "Trading selesai. Total transaksi: " + ctx.totalTradesCompleted + ".", ChatFormatting.GREEN);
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

        activeTarget = activeVillager.blockPosition();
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
        camera.setTarget(client, activeVillager.getEyePosition(), false);
        if (camera.isLookingAt(client, activeVillager.getEyePosition(), 16.0f) && input.isClickReady()) {
            client.gameMode.interact(client.player, activeVillager,
                    new EntityHitResult(activeVillager, activeVillager.getEyePosition()), InteractionHand.MAIN_HAND);
            client.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            input.triggerReactionDelay(config.naturalSpeed, 650.0, 260.0);
            phase = Phase.OPEN_WAIT;
        }
        return false;
    }

    private boolean tickTradeScreen(Minecraft client, BotConfig config, BotContext ctx, HumanInputDriver input) {
        if (!(client.player.containerMenu instanceof MerchantMenu handler)) {
            phase = Phase.WALK_TO_VILLAGER;
            return false;
        }
        // Guard if villager drifted out of reach
        if (activeVillager != null && (!activeVillager.isAlive() || client.player.distanceTo(activeVillager) > 6.5)) {
            client.player.closeContainer();
            phase = Phase.WALK_TO_VILLAGER;
            return false;
        }
        if (!input.isClickReady()) return false;

        MerchantOffers offers = handler.getOffers();
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            if (offer.isOutOfStock()) continue;

            BotConfig.TradeFilterRule matchedRule = findMatchingRule(offer, config);
            if (matchedRule == null) continue;

            String ruleKey = matchedRule.inputItem + "->" + matchedRule.outputItem;
            int done = tradesPerRule.getOrDefault(ruleKey, 0);
            if (done >= matchedRule.maxTrades) continue;

            String buyId = ItemFilter.getItemId(offer.getItemCostA().itemStack());
            int need = offer.getItemCostA().count();
            int have = InventoryHelper.countItemByPattern(client.player.getInventory(), buyId);

            if (have < need) {
                if (config.tradeAutoRestock && !config.supplyChests.isEmpty()) {
                    client.player.closeContainer();
                    requestedRestockPattern = buyId;
                    AutonomaLog.info("Stok input trading habis (" + buyId + "), meminta restock...");
                    return false;
                }
                continue;
            }

            // Execute selected trade naturally
            handler.setSelectionHint(i);
                        client.getConnection().send(new ServerboundSelectTradePacket(i));
            // Shift-click result slot (slot 2) to purchase once
            client.gameMode.handleContainerInput(handler.containerId, 2, 0, ContainerInput.QUICK_MOVE, client.player);

            tradesPerRule.put(ruleKey, done + 1);
            ctx.totalTradesCompleted++;
            ctx.progressText = "Transaksi: " + ctx.totalTradesCompleted;
            input.scheduleNextGuiClick(config.naturalSpeed);
            return false;
        }

        // No more active matching offers on this villager -> move to next
        client.player.closeContainer();
        currentVillagerIdx++;
        phase = Phase.WALK_TO_VILLAGER;
        return false;
    }

    private BotConfig.TradeFilterRule findMatchingRule(MerchantOffer offer, BotConfig config) {
        String in1 = ItemFilter.getItemId(offer.getItemCostA().itemStack());
        String out = ItemFilter.getItemId(offer.getResult());
        for (BotConfig.TradeFilterRule r : config.tradeRules) {
            if (ItemFilter.matchesPattern(in1, r.inputItem) && ItemFilter.matchesPattern(out, r.outputItem)) {
                return r;
            }
        }
        return null;
    }
}
