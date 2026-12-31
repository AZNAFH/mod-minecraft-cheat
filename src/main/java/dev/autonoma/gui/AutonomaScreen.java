package dev.autonoma.gui;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotContext;
import dev.autonoma.core.BotController;
import dev.autonoma.core.ConfigManager;
import dev.autonoma.core.PresetManager;
import dev.autonoma.util.ItemFilter;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Zero-Command Main Tabbed GUI for Autonoma AI.
 * Responsive across all GUI scales with 6 complete visual tabs:
 * 1. Dashboard & Preset 1-Klik
 * 2. Mining & Quarry
 * 3. Item Grinding & Farming
 * 4. Storage & Auto-Dump
 * 5. Villager Trading
 * 6. Humanization & Safety
 */
public final class AutonomaScreen extends Screen {
    public enum Tab {
        DASHBOARD("Dashboard"),
        MINING("Mining"),
        GRINDING("Grinding"),
        STORAGE("Storage"),
        TRADING("Trading"),
        HUMAN("Human & Aman");

        public final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final BotController controller;
    private Tab activeTab = Tab.DASHBOARD;
    private int panelX, panelY, panelW, panelH;

    // Input fields preserved across rebuilds where relevant
    private EditBox primaryInput;
    private EditBox secondaryInput;
    private EditBox amountInput;

    private int listScroll = 0;
    private int activeFilterCategory = 0; // 0=STORE, 1=DUMP, 2=KEEP

    public AutonomaScreen(BotController controller) {
        super(Component.literal("Autonoma AI"));
        this.controller = controller;
    }

    @Override
    protected void init() {
        super.init();
        // Responsive bounds clamping for small GUI scales (e.g., scale 3/4)
        this.panelW = Math.min(this.width - 20, Math.max(320, 560));
        this.panelH = Math.min(this.height - 20, Math.max(210, 320));
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        buildHeaderTabs();
        buildTabContent();
        buildFooterControls();
    }

    private void switchTab(Tab tab) {
        this.activeTab = tab;
        this.listScroll = 0;
        this.clearWidgets();
        this.init();
    }

    private void refresh() {
        ConfigManager.getInstance().markDirty();
        this.clearWidgets();
        this.init();
    }

    private void buildHeaderTabs() {
        Tab[] tabs = Tab.values();
        int tabAreaW = panelW - 16;
        int gap = 3;
        int tabW = (tabAreaW - gap * (tabs.length - 1)) / tabs.length;
        int tabY = panelY + 26;

        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            String title = t == activeTab ? "► " + t.label : t.label;
            addRenderableWidget(UiWidgets.createAction(
                    panelX + 8 + i * (tabW + gap), tabY, tabW, 18, title, () -> switchTab(t)
            ));
        }
    }

    private void buildFooterControls() {
        int fy = panelY + panelH - 26;
        int bx = panelX + 8;
        int bw = Math.min(82, (panelW - 40) / 5);

        addRenderableWidget(UiWidgets.createAction(bx, fy, bw, 19,
                controller.isRunning() && controller.getContext().paused ? "Lanjut [F7]" : "Jeda [F7]", () -> {
                    controller.togglePause(minecraft);
                    refresh();
                }));
        addRenderableWidget(UiWidgets.createAction(bx + bw + 4, fy, bw, 19, "Stop [F8]", () -> {
            controller.panicStop(minecraft);
            refresh();
        }));
        addRenderableWidget(UiWidgets.createAction(bx + (bw + 4) * 2, fy, bw + 18, 19,
                "Tag: " + shortTagName(controller.getTagMode()), () -> {
                    RaytraceTagger.TagMode[] all = RaytraceTagger.TagMode.values();
                    int next = (controller.getTagMode().ordinal() + 1) % all.length;
                    controller.setTagMode(all[next]);
                    refresh();
                }));
        addRenderableWidget(UiWidgets.createAction(panelX + panelW - 68, fy, 60, 19, "Tutup", this::closeScreen));
    }

    private void buildTabContent() {
        BotConfig cfg = ConfigManager.getInstance().getConfig();
        int cx = panelX + 10;
        int cy = panelY + 52;
        int cw = panelW - 20;

        switch (activeTab) {
            case DASHBOARD -> buildDashboard(cfg, cx, cy, cw);
            case MINING -> buildMining(cfg, cx, cy, cw);
            case GRINDING -> buildGrinding(cfg, cx, cy, cw);
            case STORAGE -> buildStorage(cfg, cx, cy, cw);
            case TRADING -> buildTrading(cfg, cx, cy, cw);
            case HUMAN -> buildHuman(cfg, cx, cy, cw);
        }
    }

    private void buildDashboard(BotConfig cfg, int x, int y, int w) {
        int colW = (w - 8) / 2;
        int r1 = y + 18;
        int r2 = r1 + 22;
        int r3 = r2 + 22;

        // 1-Click Presets
        addRenderableWidget(UiWidgets.createAction(x, r1, colW, 19, "⛏ Tambang Ore", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.MINE_ORE);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x + colW + 8, r1, colW, 19, "🌲 Cari Kayu 1 Stack", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.WOOD_STACK);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x, r2, colW, 19, "💎 Strip-Mining Berlian", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.STRIP_DIAMOND);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x + colW + 8, r2, colW, 19, "⬜ Quarry Area", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.QUARRY_AREA);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x, r3, colW, 19, "🤝 Trading Villager", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.VILLAGER_TRADE);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x + colW + 8, r3, colW, 19, "📦 Rapikan & Buang", () -> {
            PresetManager.applyAndStart(minecraft, controller, PresetManager.Preset.SORT_DUMP);
            closeScreen();
        }));

        // Quick Raytrace Crosshair Tag Shortcuts
        int ty = r3 + 34;
        int tw = (w - 8) / 3;
        addRenderableWidget(UiWidgets.createAction(x, ty, tw, 18, "Tag Chest Simpan", () -> setTagAndClose(RaytraceTagger.TagMode.STORAGE_CHEST)));
        addRenderableWidget(UiWidgets.createAction(x + tw + 4, ty, tw, 18, "Tag Chest Suplai", () -> setTagAndClose(RaytraceTagger.TagMode.SUPPLY_CHEST)));
        addRenderableWidget(UiWidgets.createAction(x + (tw + 4) * 2, ty, tw, 18, "Tag Titik Buang", () -> setTagAndClose(RaytraceTagger.TagMode.DROP_ZONE)));
        addRenderableWidget(UiWidgets.createAction(x, ty + 21, tw, 18, "Tag Pos1 Area", () -> setTagAndClose(RaytraceTagger.TagMode.POS1)));
        addRenderableWidget(UiWidgets.createAction(x + tw + 4, ty + 21, tw, 18, "Tag Pos2 Area", () -> setTagAndClose(RaytraceTagger.TagMode.POS2)));
        addRenderableWidget(UiWidgets.createAction(x + (tw + 4) * 2, ty + 21, tw, 18, "Tag Villager", () -> setTagAndClose(RaytraceTagger.TagMode.VILLAGER)));
    }

    private void buildMining(BotConfig cfg, int x, int y, int w) {
        int colW = (w - 8) / 3;
        addRenderableWidget(UiWidgets.createAction(x, y + 4, colW, 18,
                "Mode: " + modeLabel(cfg.miningMode), () -> {
                    BotConfig.MiningMode[] modes = BotConfig.MiningMode.values();
                    cfg.miningMode = modes[(cfg.miningMode.ordinal() + 1) % modes.length];
                    refresh();
                }));
        addRenderableWidget(UiWidgets.createAction(x + colW + 4, y + 4, colW, 18, "Mulai Mining", () -> {
            controller.startModule(minecraft, "mining");
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x + (colW + 4) * 2, y + 4, colW, 18, "Hapus Pos1/Pos2", () -> {
            cfg.areaPos1 = null;
            cfg.areaPos2 = null;
            refresh();
        }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 26, (w - 4) / 2, 18, "Auto-Torch",
                () -> cfg.autoTorchEnabled, v -> { cfg.autoTorchEnabled = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + (w - 4) / 2 + 4, y + 26, (w - 4) / 2, 18, "Tutup Lava/Air",
                () -> cfg.plugLavaWater, v -> { cfg.plugLavaWater = v; ConfigManager.getInstance().markDirty(); }));

        int half = (w - 4) / 2;
        addRenderableWidget(UiWidgets.createSlider(x, y + 48, half, 18,
                (cfg.stripSpacing - 2) / 6.0,
                v -> "Jarak Cabang Strip: " + (2 + (int) Math.round(v * 6)),
                v -> { cfg.stripSpacing = 2 + (int) Math.round(v * 6); ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createSlider(x + half + 4, y + 48, half, 18,
                (cfg.stripBranchLength - 6) / 34.0,
                v -> "Panjang Cabang: " + (6 + (int) Math.round(v * 34)),
                v -> { cfg.stripBranchLength = 6 + (int) Math.round(v * 34); ConfigManager.getInstance().markDirty(); }));

        // Add custom block ID
        primaryInput = new EditBox(font, x, y + 72, w - 126, 18, Component.literal("Block ID"));
        primaryInput.setMaxLength(80);
        primaryInput.setHint(Component.literal("contoh: emerald_ore atau *_ore"));
        addRenderableWidget(primaryInput);
        addRenderableWidget(UiWidgets.createAction(x + w - 122, y + 72, 58, 18, "Tambah", () -> {
            String id = ItemFilter.normalizeId(primaryInput.getValue());
            if (!id.isEmpty() && !cfg.miningTargets.contains(id)) {
                cfg.miningTargets.add(id);
                refresh();
            }
        }));
        addRenderableWidget(UiWidgets.createAction(x + w - 60, y + 72, 60, 18, "Hapus Akhr", () -> {
            if (!cfg.miningTargets.isEmpty()) {
                cfg.miningTargets.remove(cfg.miningTargets.size() - 1);
                refresh();
            }
        }));
    }

    private void buildGrinding(BotConfig cfg, int x, int y, int w) {
        addRenderableWidget(UiWidgets.createAction(x, y + 4, 110, 18, "Mulai Grinding", () -> {
            controller.startModule(minecraft, "grinding");
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createToggle(x + 114, y + 4, (w - 232) / 2, 18, "Replant",
                () -> cfg.autoReplant, v -> { cfg.autoReplant = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + 118 + (w - 232) / 2, y + 4, (w - 232) / 2, 18, "Hitung Chest",
                () -> cfg.countStoredInChests, v -> { cfg.countStoredInChests = v; ConfigManager.getInstance().markDirty(); }));

        primaryInput = new EditBox(font, x, y + 28, w - 176, 18, Component.literal("Item Target"));
        primaryInput.setHint(Component.literal("mis. oak_log, wheat, cobblestone"));
        addRenderableWidget(primaryInput);

        amountInput = new EditBox(font, x + w - 172, y + 28, 48, 18, Component.literal("Jumlah"));
        amountInput.setValue("64");
        addRenderableWidget(amountInput);

        addRenderableWidget(UiWidgets.createAction(x + w - 120, y + 28, 58, 18, "Tambah", () -> {
            String id = ItemFilter.normalizeId(primaryInput.getValue());
            int amt = parsePositiveInt(amountInput.getValue(), 64);
            if (!id.isEmpty()) {
                cfg.grindGoals.add(new BotConfig.GrindGoal(id, amt));
                refresh();
            }
        }));
        addRenderableWidget(UiWidgets.createAction(x + w - 58, y + 28, 58, 18, "Reset", () -> {
            cfg.grindGoals.clear();
            refresh();
        }));

        // Quick remove last goal
        addRenderableWidget(UiWidgets.createSlider(x, y + 52, w - 90, 18,
                (cfg.itemPickupRadius - 4) / 16.0,
                v -> "Radius Ambil Drop: " + (4 + (int) Math.round(v * 16)) + " blok",
                v -> { cfg.itemPickupRadius = 4 + (int) Math.round(v * 16); ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createAction(x + w - 86, y + 52, 86, 18, "Hapus Terakhir", () -> {
            if (!cfg.grindGoals.isEmpty()) {
                cfg.grindGoals.remove(cfg.grindGoals.size() - 1);
                refresh();
            }
        }));
    }

    private void buildStorage(BotConfig cfg, int x, int y, int w) {
        int b3 = (w - 8) / 3;
        addRenderableWidget(UiWidgets.createAction(x, y + 4, b3, 18, "Jalankan Sekarang", () -> {
            controller.startStorageManual(minecraft);
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createToggle(x + b3 + 4, y + 4, b3, 18, "Multi-Chest",
                () -> cfg.multiChestFallback, v -> { cfg.multiChestFallback = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + (b3 + 4) * 2, y + 4, b3, 18, "Auto-Simpan",
                () -> cfg.autoChainStorage, v -> { cfg.autoChainStorage = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createSlider(x, y + 26, (w - 4) / 2, 18,
                cfg.emptySlotThreshold / 10.0,
                v -> "Ambang Slot Kosong: " + (int) Math.round(v * 10),
                v -> { cfg.emptySlotThreshold = (int) Math.round(v * 10); ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createAction(x + (w - 4) / 2 + 4, y + 26, (w - 4) / 2, 18, "Reset Titik Chest/Drop", () -> {
            cfg.storageChests.clear();
            cfg.supplyChests.clear();
            cfg.dropZone = null;
            refresh();
        }));

        // Category switcher for 3-list item filter
        String[] catLabels = {"Simpan (STORE)", "Buang (DUMP)", "Simpan di Tas (KEEP)"};
        for (int i = 0; i < 3; i++) {
            int idx = i;
            String t = activeFilterCategory == i ? "► " + catLabels[i] : catLabels[i];
            addRenderableWidget(UiWidgets.createAction(x + i * (b3 + 4), y + 50, b3, 18, t, () -> {
                activeFilterCategory = idx;
                refresh();
            }));
        }

        primaryInput = new EditBox(font, x, y + 72, w - 126, 18, Component.literal("Filter Item"));
        primaryInput.setHint(Component.literal("contoh: cobblestone atau *_ore"));
        addRenderableWidget(primaryInput);
        addRenderableWidget(UiWidgets.createAction(x + w - 122, y + 72, 58, 18, "Tambah", () -> {
            String norm = ItemFilter.normalizeId(primaryInput.getValue());
            List<String> target = activeFilterList(cfg);
            if (!norm.isEmpty() && !target.contains(norm)) {
                target.add(norm);
                refresh();
            }
        }));
        addRenderableWidget(UiWidgets.createAction(x + w - 60, y + 72, 60, 18, "Hapus Akhr", () -> {
            List<String> target = activeFilterList(cfg);
            if (!target.isEmpty()) {
                target.remove(target.size() - 1);
                refresh();
            }
        }));
    }

    private void buildTrading(BotConfig cfg, int x, int y, int w) {
        int b3 = (w - 8) / 3;
        addRenderableWidget(UiWidgets.createAction(x, y + 4, b3, 18, "Mulai Trading", () -> {
            controller.startModule(minecraft, "trading");
            closeScreen();
        }));
        addRenderableWidget(UiWidgets.createAction(x + b3 + 4, y + 4, b3, 18, "Pindai Villager", () -> {
            int added = controller.getTradingModule().scanNearbyVillagers(minecraft, cfg, true);
            SafeTickHelper.sendChat(minecraft, "Pemindaian selesai: +" + added + " villager ditambahkan.", net.minecraft.ChatFormatting.GREEN);
            refresh();
        }));
        addRenderableWidget(UiWidgets.createAction(x + (b3 + 4) * 2, y + 4, b3, 18, "Hapus Daftar", () -> {
            cfg.registeredVillagers.clear();
            refresh();
        }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 26, (w - 4) / 2, 18, "Auto-Restock Suplai",
                () -> cfg.tradeAutoRestock, v -> { cfg.tradeAutoRestock = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createSlider(x + (w - 4) / 2 + 4, y + 26, (w - 4) / 2, 18,
                (cfg.villagerScanRadius - 6) / 26.0,
                v -> "Radius Scan: " + (6 + (int) Math.round(v * 26)) + " blok",
                v -> { cfg.villagerScanRadius = 6 + (int) Math.round(v * 26); ConfigManager.getInstance().markDirty(); }));

        int fieldW = (w - 178) / 2;
        primaryInput = new EditBox(font, x, y + 52, fieldW, 18, Component.literal("Input"));
        primaryInput.setHint(Component.literal("Input: paper"));
        addRenderableWidget(primaryInput);

        secondaryInput = new EditBox(font, x + fieldW + 4, y + 52, fieldW, 18, Component.literal("Output"));
        secondaryInput.setHint(Component.literal("Output: emerald"));
        addRenderableWidget(secondaryInput);

        amountInput = new EditBox(font, x + fieldW * 2 + 8, y + 52, 42, 18, Component.literal("Max"));
        amountInput.setValue("16");
        addRenderableWidget(amountInput);

        addRenderableWidget(UiWidgets.createAction(x + w - 122, y + 52, 58, 18, "Tambah", () -> {
            String in = ItemFilter.normalizeId(primaryInput.getValue());
            String out = ItemFilter.normalizeId(secondaryInput.getValue());
            int max = parsePositiveInt(amountInput.getValue(), 16);
            if (!in.isEmpty() && !out.isEmpty()) {
                cfg.tradeRules.add(new BotConfig.TradeFilterRule(in, out, max));
                refresh();
            }
        }));
        addRenderableWidget(UiWidgets.createAction(x + w - 60, y + 52, 60, 18, "Hapus Akhr", () -> {
            if (!cfg.tradeRules.isEmpty()) {
                cfg.tradeRules.remove(cfg.tradeRules.size() - 1);
                refresh();
            }
        }));
    }

    private void buildHuman(BotConfig cfg, int x, int y, int w) {
        int half = (w - 6) / 2;
        addRenderableWidget(UiWidgets.createSlider(x, y + 4, half, 18, cfg.naturalSpeed,
                v -> "Kecepatan Natural: " + speedWord(v) + " (" + Math.round(v * 100) + "%)",
                v -> { cfg.naturalSpeed = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createSlider(x + half + 6, y + 4, half, 18, cfg.cameraSmoothness,
                v -> "Halus Kamera: " + Math.round(v * 100) + "%",
                v -> { cfg.cameraSmoothness = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 26, half, 18, "Overshoot Kamera",
                () -> cfg.cameraOvershoot, v -> { cfg.cameraOvershoot = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + half + 6, y + 26, half, 18, "Micro Look-Around",
                () -> cfg.microLookAround, v -> { cfg.microLookAround = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 48, half, 18, "Manual Override",
                () -> cfg.manualOverrideEnabled, v -> { cfg.manualOverrideEnabled = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + half + 6, y + 48, half, 18, "Auto-Resume Diam",
                () -> cfg.manualOverrideAutoResume, v -> { cfg.manualOverrideAutoResume = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createSlider(x, y + 70, half, 18,
                (cfg.manualOverrideResumeSeconds - 2) / 18.0,
                v -> "Jeda Auto-Resume: " + (2 + (int) Math.round(v * 18)) + " dtk",
                v -> { cfg.manualOverrideResumeSeconds = 2 + (int) Math.round(v * 18); ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createSlider(x + half + 6, y + 70, half, 18,
                (cfg.minDurabilityGuard - 2) / 48.0,
                v -> "Guard Durabilitas: " + (2 + (int) Math.round(v * 48)),
                v -> { cfg.minDurabilityGuard = 2 + (int) Math.round(v * 48); ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 94, half, 18, "Auto-Eat Bergizi",
                () -> cfg.autoEatEnabled, v -> { cfg.autoEatEnabled = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + half + 6, y + 94, half, 18, "Jeda Kena Damage",
                () -> cfg.pauseOnDamage, v -> { cfg.pauseOnDamage = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 116, half, 18, "Jeda Mob Dekat",
                () -> cfg.pauseOnHostileClose, v -> { cfg.pauseOnHostileClose = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createToggle(x + half + 6, y + 116, half, 18, "Jeda Pemain Dekat",
                () -> cfg.pauseOnNearbyPlayer, v -> { cfg.pauseOnNearbyPlayer = v; ConfigManager.getInstance().markDirty(); }));

        addRenderableWidget(UiWidgets.createToggle(x, y + 138, half, 18, "Overlay 3D [F9]",
                () -> cfg.worldOverlayEnabled, v -> { cfg.worldOverlayEnabled = v; ConfigManager.getInstance().markDirty(); }));
        addRenderableWidget(UiWidgets.createAction(x + half + 6, y + 138, half, 18,
                "Bahasa: " + (cfg.language.equals("id_id") ? "Indonesia" : "English"), () -> {
                    cfg.language = cfg.language.equals("id_id") ? "en_us" : "id_id";
                    refresh();
                }));
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, GuiTheme.BACKDROP);

        // Main outer panel
        GuiTheme.drawCard(context, panelX, panelY, panelW, panelH, GuiTheme.PANEL_BG, GuiTheme.BORDER);
        context.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + 23, GuiTheme.HEADER_BG);

        // Header title + live state badge
        context.drawString(font, "§bAutonoma AI §7— Otomasi Visual 1.21.8", panelX + 10, panelY + 8, GuiTheme.TEXT_PRIMARY);
        BotContext ctx = controller.getContext();
        String badge = ctx.state.name();
        int bw = font.width(badge) + 12;
        GuiTheme.drawBadge(context, font, badge, panelX + panelW - bw - 8, panelY + 5, ctx.state.badgeColor);

        // Tab content body info panels
        renderTabInfo(context, ConfigManager.getInstance().getConfig(), ctx);

        super.render(context, mouseX, mouseY, delta);
    }

    private void renderTabInfo(GuiGraphics ctx, BotConfig cfg, BotContext bctx) {
        int x = panelX + 12;
        int y = panelY + 52;
        int w = panelW - 24;
        int maxY = panelY + panelH - 34;

        switch (activeTab) {
            case DASHBOARD -> {
                ctx.drawString(font, "Preset Cepat 1-Klik:", x, y + 4, GuiTheme.ACCENT, false);
                ctx.drawString(font, "Tandai Titik Crosshair (atau arahkan & tekan [G]):", x, y + 88, GuiTheme.ACCENT_AMBER, false);

                // Live activity mini-log box
                int ly = y + 142;
                if (ly + 32 < maxY) {
                    GuiTheme.drawCard(ctx, x - 2, ly, w + 4, maxY - ly, GuiTheme.CARD_ALT_BG, GuiTheme.BORDER);
                    ctx.drawString(font, "Profil: " + ConfigManager.getInstance().getCurrentProfileId()
                                    + " | Status: " + bctx.statusText + " | Alat: " + bctx.durabilityText,
                            x + 4, ly + 4, GuiTheme.TEXT_PRIMARY, false);
                    List<String> logs = AutonomaLog.getRecent(4);
                    int lineY = ly + 16;
                    for (String line : logs) {
                        if (lineY + 10 > maxY) break;
                        ctx.drawString(font, GuiTheme.trimToWidth(font, line, w - 6), x + 4, lineY, GuiTheme.TEXT_MUTED, false);
                        lineY += 10;
                    }
                }
            }
            case MINING -> {
                int ly = y + 98;
                GuiTheme.drawCard(ctx, x - 2, ly, w + 4, maxY - ly, GuiTheme.CARD_ALT_BG, GuiTheme.BORDER);
                String areaStr = (cfg.areaPos1 != null ? cfg.areaPos1.toShortString() : "-")
                        + "  →  " + (cfg.areaPos2 != null ? cfg.areaPos2.toShortString() : "-");
                ctx.drawString(font, "Area Pos1–Pos2: " + areaStr, x + 4, ly + 6, GuiTheme.ACCENT_AMBER, false);
                ctx.drawString(font, "Target Blok (" + cfg.miningTargets.size() + "):", x + 4, ly + 19, GuiTheme.TEXT_PRIMARY, false);
                drawWrappedList(ctx, cfg.miningTargets, x + 4, ly + 31, w - 6, maxY - 4);
            }
            case GRINDING -> {
                int ly = y + 76;
                GuiTheme.drawCard(ctx, x - 2, ly, w + 4, maxY - ly, GuiTheme.CARD_ALT_BG, GuiTheme.BORDER);
                ctx.drawString(font, "Daftar Target Grinding (" + cfg.grindGoals.size() + "):", x + 4, ly + 6, GuiTheme.SUCCESS, false);
                double pRatio = cfg.grindGoals.isEmpty() ? 0.0 : Math.min(1.0, (double) (listScroll + 1) / cfg.grindGoals.size());
                GuiTheme.drawProgressBar(ctx, x + w - 84, ly + 7, 76, 5, pRatio, GuiTheme.SUCCESS);
                int rowY = ly + 19;
                for (int i = listScroll; i < cfg.grindGoals.size() && rowY + 11 < maxY; i++) {
                    BotConfig.GrindGoal g = cfg.grindGoals.get(i);
                    ctx.drawString(font, "• " + g.itemId.replace("minecraft:", "") + "  × " + g.targetAmount,
                            x + 8, rowY, GuiTheme.TEXT_PRIMARY, false);
                    rowY += 11;
                }
            }
            case STORAGE -> {
                int ly = y + 98;
                GuiTheme.drawCard(ctx, x - 2, ly, w + 4, maxY - ly, GuiTheme.CARD_ALT_BG, GuiTheme.BORDER);
                String dropStr = cfg.dropZone != null ? cfg.dropZone.toShortString() : "Belum ditandai";
                ctx.drawString(font, "Chest Simpan: " + cfg.storageChests.size()
                                + "  |  Chest Suplai: " + cfg.supplyChests.size()
                                + "  |  Drop: " + dropStr,
                        x + 4, ly + 6, GuiTheme.ACCENT_BLUE, false);
                List<String> list = activeFilterList(cfg);
                ctx.drawString(font, "Filter Aktif (" + list.size() + " item):", x + 4, ly + 19, GuiTheme.TEXT_PRIMARY, false);
                drawWrappedList(ctx, list, x + 4, ly + 31, w - 6, maxY - 4);
            }
            case TRADING -> {
                int ly = y + 76;
                GuiTheme.drawCard(ctx, x - 2, ly, w + 4, maxY - ly, GuiTheme.CARD_ALT_BG, GuiTheme.BORDER);
                ctx.drawString(font, "Villager Terdaftar: " + cfg.registeredVillagers.size()
                                + "  |  Aturan Resep: " + cfg.tradeRules.size(),
                        x + 4, ly + 6, GuiTheme.ACCENT_PURPLE, false);
                int rowY = ly + 19;
                for (int i = 0; i < cfg.tradeRules.size() && rowY + 11 < maxY; i++) {
                    BotConfig.TradeFilterRule r = cfg.tradeRules.get(i);
                    String line = "• " + r.inputItem.replace("minecraft:", "")
                            + " → " + r.outputItem.replace("minecraft:", "") + " (max " + r.maxTrades + "x)";
                    ctx.drawString(font, GuiTheme.trimToWidth(font, line, w - 10), x + 6, rowY, GuiTheme.TEXT_PRIMARY, false);
                    rowY += 11;
                }
            }
            case HUMAN -> {
                int ly = y + 162;
                if (ly + 14 < maxY) {
                    ctx.drawString(font, "Config tersimpan otomatis di config/autonoma/worlds/", x, ly, GuiTheme.TEXT_MUTED, false);
                }
            }
        }
    }

    private void drawWrappedList(GuiGraphics ctx, List<String> items, int x, int y, int maxW, int maxY) {
        StringBuilder line = new StringBuilder();
        int curY = y;
        for (String item : items) {
            String shortName = item.replace("minecraft:", "");
            String candidate = line.isEmpty() ? shortName : line + ", " + shortName;
            if (font.width(candidate) > maxW && !line.isEmpty()) {
                if (curY + 10 > maxY) return;
                ctx.drawString(font, line.toString(), x, curY, GuiTheme.TEXT_MUTED, false);
                curY += 10;
                line = new StringBuilder(shortName);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty() && curY + 10 <= maxY) {
            ctx.drawString(font, line.toString(), x, curY, GuiTheme.TEXT_MUTED, false);
        }
    }

    private List<String> activeFilterList(BotConfig cfg) {
        return switch (activeFilterCategory) {
            case 1 -> cfg.dumpItems;
            case 2 -> cfg.keepItems;
            default -> cfg.storeItems;
        };
    }

    private void setTagAndClose(RaytraceTagger.TagMode mode) {
        controller.setTagMode(mode);
        closeScreen();
        SafeTickHelper.sendActionBar(minecraft, "Arahkan crosshair ke target lalu tekan [G]: " + shortTagName(mode), net.minecraft.ChatFormatting.AQUA);
    }

    private String shortTagName(RaytraceTagger.TagMode m) {
        return switch (m) {
            case STORAGE_CHEST -> "Chest Simpan";
            case SUPPLY_CHEST -> "Chest Suplai";
            case DROP_ZONE -> "Titik Buang";
            case POS1 -> "Pos1 Area";
            case POS2 -> "Pos2 Area";
            case VILLAGER -> "Villager";
        };
    }

    private String modeLabel(BotConfig.MiningMode m) {
        return switch (m) {
            case VEIN_SEARCH -> "Vein/Ore";
            case AREA_QUARRY -> "Quarry";
            case STRIP_MINE -> "Strip-Mine";
        };
    }

    private String speedWord(double v) {
        if (v < 0.33) return "Santai";
        if (v < 0.68) return "Natural";
        return "Cepat";
    }

    private int parsePositiveInt(String raw, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(raw.trim()));
        } catch (Exception e) {
            return fallback;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (activeTab == Tab.GRINDING) {
            int maxScroll = Math.max(0, ConfigManager.getInstance().getConfig().grindGoals.size() - 5);
            listScroll = Math.max(0, Math.min(maxScroll, listScroll + (verticalAmount < 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void closeScreen() {
        ConfigManager.getInstance().saveNow();
        minecraft.setScreen(null);
    }
}
