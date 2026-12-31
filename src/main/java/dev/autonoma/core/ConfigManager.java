package dev.autonoma.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Atomic JSON configuration manager storing per-world / per-server profiles under config/autonoma/.
 */
public final class ConfigManager {
    private static final ConfigManager INSTANCE = new ConfigManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path configDir;
    private String currentProfileId = "default";
    private BotConfig activeConfig = new BotConfig();
    private boolean dirty = false;
    private long lastSaveMs = 0L;

    private ConfigManager() {
        this.configDir = FabricLoader.getInstance().getConfigDir().resolve("autonoma").resolve("worlds");
        try {
            Files.createDirectories(configDir);
        } catch (IOException e) {
            AutonomaLog.error("Gagal membuat direktori config/autonoma", e);
        }
    }

    public static ConfigManager getInstance() {
        return INSTANCE;
    }

    public BotConfig getConfig() {
        return activeConfig;
    }

    public void loadForWorld(MinecraftClient client) {
        String id = resolveProfileId(client);
        this.currentProfileId = id;
        Path file = getProfilePath(id);
        if (!Files.exists(file)) {
            this.activeConfig = new BotConfig();
            saveNow();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            BotConfig loaded = GSON.fromJson(reader, BotConfig.class);
            this.activeConfig = loaded != null ? loaded : new BotConfig();
            ensureNonNullLists(this.activeConfig);
            this.dirty = false;
            AutonomaLog.info("Profil config dimuat: " + id);
        } catch (Exception e) {
            AutonomaLog.error("Config rusak, membuat cadangan & reset default: " + id, e);
            try {
                Files.copy(file, configDir.resolve(id + ".corrupt.bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {}
            this.activeConfig = new BotConfig();
            saveNow();
        }
    }

    public void markDirty() {
        this.dirty = true;
    }

    public void tickAutoSave() {
        if (dirty && (System.currentTimeMillis() - lastSaveMs) >= 2000L) {
            saveNow();
        }
    }

    public synchronized void saveNow() {
        try {
            Files.createDirectories(configDir);
            Path target = getProfilePath(currentProfileId);
            Path tmp = configDir.resolve(currentProfileId + ".json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(activeConfig, w);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            this.dirty = false;
            this.lastSaveMs = System.currentTimeMillis();
        } catch (IOException e) {
            // Fallback non-atomic move on filesystems that reject ATOMIC_MOVE across mounts
            try {
                Path target = getProfilePath(currentProfileId);
                Path tmp = configDir.resolve(currentProfileId + ".json.tmp");
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                this.dirty = false;
                this.lastSaveMs = System.currentTimeMillis();
            } catch (IOException ex) {
                AutonomaLog.error("Gagal menyimpan config profil " + currentProfileId, ex);
            }
        }
    }

    public String getCurrentProfileId() {
        return currentProfileId;
    }

    private Path getProfilePath(String id) {
        return configDir.resolve(id + ".json");
    }

    private String resolveProfileId(MinecraftClient client) {
        if (client == null) return "default";
        String raw = "singleplayer";
        if (client.getCurrentServerEntry() != null && client.getCurrentServerEntry().address != null) {
            raw = "srv_" + client.getCurrentServerEntry().address;
        } else if (client.getServer() != null && client.getServer().getSaveProperties() != null) {
            raw = "sp_" + client.getServer().getSaveProperties().getLevelName();
        }
        return raw.replaceAll("[^a-zA-Z0-9._-]", "_").toLowerCase();
    }

    private void ensureNonNullLists(BotConfig c) {
        if (c.miningTargets == null) c.miningTargets = new java.util.ArrayList<>();
        if (c.grindGoals == null) c.grindGoals = new java.util.ArrayList<>();
        if (c.storageChests == null) c.storageChests = new java.util.ArrayList<>();
        if (c.supplyChests == null) c.supplyChests = new java.util.ArrayList<>();
        if (c.keepItems == null) c.keepItems = new java.util.ArrayList<>();
        if (c.storeItems == null) c.storeItems = new java.util.ArrayList<>();
        if (c.dumpItems == null) c.dumpItems = new java.util.ArrayList<>();
        if (c.registeredVillagers == null) c.registeredVillagers = new java.util.ArrayList<>();
        if (c.tradeRules == null) c.tradeRules = new java.util.ArrayList<>();
        if (c.language == null || c.language.isEmpty()) c.language = "id_id";
    }
}
