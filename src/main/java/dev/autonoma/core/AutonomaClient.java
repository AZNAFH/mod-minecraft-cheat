package dev.autonoma.core;

import dev.autonoma.gui.AutonomaScreen;
import dev.autonoma.gui.HudOverlay;
import dev.autonoma.gui.WorldOverlayRenderer;
import dev.autonoma.util.SafeTickHelper;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;

/**
 * Client-side Fabric entrypoint for Autonoma AI.
 * Registers keybindings, lifecycle listeners, HUD overlay, and 3D world renderer.
 */
public final class AutonomaClient implements ClientModInitializer {
    public static final String MOD_ID = "autonoma";
    private static AutonomaClient INSTANCE;

    private final BotController controller = new BotController();
    private final HudOverlay hudOverlay = new HudOverlay();
    private final WorldOverlayRenderer worldRenderer = new WorldOverlayRenderer();

    private KeyMapping keyOpenGui;
    private KeyMapping keyOpenGuiFallback;
    private KeyMapping keyPanic;
    private KeyMapping keyPause;
    private KeyMapping keyTag;
    private KeyMapping keyToggleOverlay;

    @Override
    public void onInitializeClient() {
        INSTANCE = this;
        AutonomaLog.info("Menginisialisasi Autonoma AI (Fabric 1.21.8)...");

        String category = "category.autonoma.general";
        keyOpenGui = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.open_gui", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, category));
        keyOpenGuiFallback = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.open_gui_fallback", InputConstants.Type.KEYBOARD, InputConstants.KEY_U, category));
        keyPanic = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.panic", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, category));
        keyPause = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.pause", InputConstants.Type.KEYBOARD, InputConstants.KEY_F7, category));
        keyTag = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.raytrace_tag", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, category));
        keyToggleOverlay = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autonoma.toggle_overlay", InputConstants.Type.KEYBOARD, InputConstants.KEY_F9, category));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                ConfigManager.getInstance().loadForWorld(client));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                controller.onDisconnect(client));

        ClientTickEvents.END_CLIENT_TICK.register(this::handleTick);

        HudRenderCallback.EVENT.register((graphics, tickCounter) -> hudOverlay.render(graphics, controller));

        WorldRenderEvents.AFTER_TRANSLUCENT.register(context ->
                worldRenderer.render(context, controller));

        Runtime.getRuntime().addShutdownHook(new Thread(controller::shutdown, "Autonoma-Shutdown"));
    }

    private void handleTick(Minecraft client) {
        if (client == null) return;

        // Open main menu (Right Shift OR secondary U key when no screen open)
        while (keyOpenGui.consumeClick()) {
            if (client.screen instanceof AutonomaScreen) {
                client.setScreen(null);
            } else if (client.screen == null && SafeTickHelper.isInWorld(client)) {
                client.setScreen(new AutonomaScreen(controller));
            }
        }
        while (keyOpenGuiFallback.consumeClick()) {
            if (client.screen == null && SafeTickHelper.isInWorld(client)) {
                client.setScreen(new AutonomaScreen(controller));
            }
        }

        // Panic Stop F8
        while (keyPanic.consumeClick()) {
            controller.panicStop(client);
        }

        // Pause / Resume F7
        while (keyPause.consumeClick()) {
            controller.togglePause(client);
        }

        // Quick Raytrace Crosshair Tag G
        while (keyTag.consumeClick()) {
            if (client.screen == null) {
                controller.tagCurrentCrosshair(client);
            }
        }

        // Toggle 3D Overlay F9
        while (keyToggleOverlay.consumeClick()) {
            BotConfig cfg = ConfigManager.getInstance().getConfig();
            cfg.worldOverlayEnabled = !cfg.worldOverlayEnabled;
            ConfigManager.getInstance().markDirty();
            SafeTickHelper.sendActionBar(client,
                    "Overlay 3D: " + (cfg.worldOverlayEnabled ? "AKTIF" : "NONAKTIF"),
                    cfg.worldOverlayEnabled ? ChatFormatting.AQUA : ChatFormatting.GRAY);
        }

        controller.onClientTick(client);
    }

    public static AutonomaClient getInstance() {
        return INSTANCE;
    }

    public BotController getController() {
        return controller;
    }
}
