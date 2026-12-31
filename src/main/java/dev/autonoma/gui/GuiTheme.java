package dev.autonoma.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Modern dark-glass palette and version-resilient 2D drawing primitives.
 */
public final class GuiTheme {
    public static final int BACKDROP = 0x990A0F1A;
    public static final int PANEL_BG = 0xEC111827;
    public static final int HEADER_BG = 0xFF0F172A;
    public static final int CARD_BG = 0xFF1E293B;
    public static final int CARD_ALT_BG = 0xFF172133;
    public static final int BORDER = 0xFF334155;
    public static final int ACCENT = 0xFF2DD4BF;
    public static final int ACCENT_BLUE = 0xFF38BDF8;
    public static final int ACCENT_PURPLE = 0xFFA78BFA;
    public static final int ACCENT_AMBER = 0xFFF59E0B;
    public static final int DANGER = 0xFFEF4444;
    public static final int SUCCESS = 0xFF34D399;
    public static final int TEXT_PRIMARY = 0xFFF1F5F9;
    public static final int TEXT_MUTED = 0xFF94A3B8;

    private GuiTheme() {}

    public static void drawCard(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int bgColor, int borderColor) {
        ctx.fill(x, y, x + w, y + h, bgColor);
        drawOutline(ctx, x, y, w, h, borderColor);
    }

    public static void drawOutline(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    public static void drawBadge(GuiGraphicsExtractor ctx, Font tr, String label, int x, int y, int accentColor) {
        int padX = 5;
        int w = tr.width(label) + padX * 2;
        int h = 13;
        int bg = (accentColor & 0x00FFFFFF) | 0x33000000;
        ctx.fill(x, y, x + w, y + h, bg);
        drawOutline(ctx, x, y, w, h, accentColor);
        ctx.text(tr, label, x + padX, y + 3, accentColor, false);
    }

    public static void drawProgressBar(GuiGraphicsExtractor ctx, int x, int y, int w, int h, double ratio, int fillColor) {
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        ctx.fill(x, y, x + w, y + h, 0xFF0F172A);
        int fillW = (int) Math.round(w * clamped);
        if (fillW > 0) {
            ctx.fill(x, y, x + fillW, y + h, fillColor);
        }
        drawOutline(ctx, x, y, w, h, BORDER);
    }

    public static String trimToWidth(Font tr, String text, int maxWidth) {
        if (text == null) return "";
        if (tr.width(text) <= maxWidth) return text;
        String dots = "...";
        int limit = Math.max(10, maxWidth - tr.width(dots));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (tr.width(sb.toString() + c) > limit) break;
            sb.append(c);
        }
        return sb + dots;
    }
}
