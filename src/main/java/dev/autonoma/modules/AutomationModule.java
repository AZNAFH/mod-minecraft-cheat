package dev.autonoma.modules;

import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotState;
import dev.autonoma.human.HumanInputDriver;
import dev.autonoma.human.SpringCameraController;
import dev.autonoma.pathfinding.PathFollower;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

/**
 * Contract for every HFSM automation module.
 */
public interface AutomationModule {
    String getId();
    BotState getPrimaryState();
    void start(MinecraftClient client, BotConfig config, BotContext ctx);
    void stop(MinecraftClient client, BotContext ctx, HumanInputDriver input);
    /**
     * @return true if module expects player movement this tick (feeds AntiStuck).
     */
    boolean tick(MinecraftClient client, BotConfig config, BotContext ctx,
                 PathFollower follower, SpringCameraController camera, HumanInputDriver input);
    boolean isFinished();
    BlockPos getActiveTargetPos();
}
