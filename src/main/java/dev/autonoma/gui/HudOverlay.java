package dev.autonoma.gui;

import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotController;
import dev.autonoma.core.BotState;
import dev.autonoma.core.ConfigManager;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/**
 * Compact non-intrusive HUD Overlay displaying live HFSM state, progress, timer, distance,
 * durability/safety indicator, and quick Pause/Panic hints.
 */
public final class HudOverlay {

    public void render(DrawContext context, BotController controller) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.options.hudHidden) return;
        BotConfig cfg = ConfigManager.getInstance().getConfig();
        if (!cfg.hudEnabled) return;

        BotContext ctx = controller.getContext();
        // Keep HUD minimal when idle to avoid screen clutter
        if (ctx.state == BotState.IDLE && client.currentScreen == null) {
            TextRenderer tr = client.textRenderer;
            GuiTheme.drawBadge(context, tr, "Autonoma: SIAGA [RShift/U]", 8, 8, 0xFF64748B);
            return;
        }

        TextRenderer tr = client.textRenderer;
        int x = 8;
        int y = 8;
        int w = 198;
        int h = 66;

        GuiTheme.drawCard(context, x, y, w, h, 0xD80F172A, ctx.state.badgeColor);
        GuiTheme.drawBadge(context, tr, ctx.state.name(), x + 6, y + 6, ctx.state.badgeColor);

        String timeStr = SafeTickHelper.formatDuration(ctx.getElapsedSeconds());
        int tw = tr.getWidth(timeStr);
        context.drawText(tr, timeStr, x + w - tw - 7, y + 9, GuiTheme.TEXT_MUTED, false);

        String prog = GuiTheme.trimToWidth(tr, "Target: " + ctx.progressText, w - 12);
        context.drawText(tr, prog, x + 6, y + 23, GuiTheme.TEXT_PRIMARY, false);

        String meta = String.format("Jarak: %.1fm  |  Alat: %s", ctx.distanceToTarget, ctx.durabilityText);
        context.drawText(tr, GuiTheme.trimToWidth(tr, meta, w - 12), x + 6, y + 35, GuiTheme.ACCENT_BLUE, false);

        int safeCol = "Aman".equals(ctx.safetyText) ? GuiTheme.SUCCESS : GuiTheme.DANGER;
        context.drawText(tr, GuiTheme.trimToWidth(tr, "Keamanan: " + ctx.safetyText, w - 12), x + 6, y + 46, safeCol, false);

        String pauseLbl = ctx.paused ? "[F7 ▶ Lanjut]" : "[F7 ⏸ Jeda]";
        context.drawText(tr, pauseLbl + "  [F8 Stop]  [U Menu]", x + 6, y + 56, 0xFF94A3B8, false);
    }
}
