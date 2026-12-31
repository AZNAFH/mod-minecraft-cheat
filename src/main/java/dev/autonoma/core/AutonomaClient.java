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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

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

    private KeyBinding keyOpenGui;
    private KeyBinding keyPanic;
    private KeyBinding keyPause;
    private KeyBinding keyTag;
    private KeyBinding keyToggleOverlay;

    private boolean uFallbackHeld = false;

    @Override
    public void onInitializeClient() {
        INSTANCE = this;
        AutonomaLog.info("Menginisialisasi Autonoma AI (Fabric 26.3)...");

        // Note: If targeting Yarn 1.21.9+/26.x where KeyBinding uses KeyBinding.Category instead of String,
        // replace "category.autonoma.general" with KeyBinding.Category.create(Identifier.of(MOD_ID, "general")).
        String cat = "category.autonoma.general";
        keyOpenGui = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autonoma.open_gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, cat));
        keyPanic = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autonoma.panic", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8, cat));
        keyPause = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autonoma.pause", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F7, cat));
        keyTag = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autonoma.raytrace_tag", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, cat));
        keyToggleOverlay = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autonoma.toggle_overlay", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F9, cat));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                ConfigManager.getInstance().loadForWorld(client));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                controller.onDisconnect(client));

        ClientTickEvents.END_CLIENT_TICK.register(this::handleTick);

        HudRenderCallback.EVENT.register((drawContext, tickCounter) ->
                hudOverlay.render(drawContext, controller));

        WorldRenderEvents.AFTER_TRANSLUCENT.register(context ->
                worldRenderer.render(context, controller));

        Runtime.getRuntime().addShutdownHook(new Thread(controller::shutdown, "Autonoma-Shutdown"));
    }

    private void handleTick(MinecraftClient client) {
        if (client == null) return;

        // Open main menu (Right Shift OR secondary U key when no screen open)
        while (keyOpenGui.wasPressed()) {
            if (client.currentScreen instanceof AutonomaScreen) {
                client.setScreen(null);
            } else if (client.currentScreen == null && SafeTickHelper.isInWorld(client)) {
                client.setScreen(new AutonomaScreen(controller));
            }
        }
        if (client.currentScreen == null && SafeTickHelper.isInWorld(client)) {
            boolean uDown = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_U);
            if (uDown && !uFallbackHeld) {
                client.setScreen(new AutonomaScreen(controller));
            }
            uFallbackHeld = uDown;
        } else {
            uFallbackHeld = false;
        }

        // Panic Stop F8
        while (keyPanic.wasPressed()) {
            controller.panicStop(client);
        }

        // Pause / Resume F7
        while (keyPause.wasPressed()) {
            controller.togglePause(client);
        }

        // Quick Raytrace Crosshair Tag G
        while (keyTag.wasPressed()) {
            if (client.currentScreen == null) {
                controller.tagCurrentCrosshair(client);
            }
        }

        // Toggle 3D Overlay F9
        while (keyToggleOverlay.wasPressed()) {
            BotConfig cfg = ConfigManager.getInstance().getConfig();
            cfg.worldOverlayEnabled = !cfg.worldOverlayEnabled;
            ConfigManager.getInstance().markDirty();
            SafeTickHelper.sendActionBar(client,
                    "Overlay 3D: " + (cfg.worldOverlayEnabled ? "AKTIF" : "NONAKTIF"),
                    cfg.worldOverlayEnabled ? Formatting.AQUA : Formatting.GRAY);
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
