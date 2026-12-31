package dev.autonoma.util;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.ConfigManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.UUID;

/**
 * Crosshair-based zero-command target tagging & line-of-sight verification.
 */
public final class RaytraceTagger {

    public enum TagMode {
        STORAGE_CHEST("autonoma.tag.storage_chest"),
        SUPPLY_CHEST("autonoma.tag.supply_chest"),
        DROP_ZONE("autonoma.tag.drop_zone"),
        POS1("autonoma.tag.pos1"),
        POS2("autonoma.tag.pos2"),
        VILLAGER("autonoma.tag.villager");

        public final String translationKey;

        TagMode(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    private RaytraceTagger() {}

    public static void tagCrosshairTarget(Minecraft client, BotConfig config, TagMode mode) {
        if (!SafeTickHelper.isInWorld(client) || config == null || mode == null) return;
        String dim = SafeTickHelper.getCurrentDimension(client);

        if (mode == TagMode.VILLAGER) {
            Entity target = raycastEntity(client, 6.0);
            if (target instanceof Villager villager) {
                String uuid = villager.getStringUUID();
                boolean exists = config.registeredVillagers.stream().anyMatch(v -> v.uuid.equals(uuid));
                if (!exists) {
                    BotConfig.VillagerRecord rec = new BotConfig.VillagerRecord();
                    rec.uuid = uuid;
                    rec.label = villager.getVillagerData().profession().value().toString();
                    rec.lastKnownPos = BlockPosKey.of(villager.blockPosition(), dim);
                    config.registeredVillagers.add(rec);
                    ConfigManager.getInstance().markDirty();
                    String msg = "Villager ditambahkan: " + rec.label + " (Total: " + config.registeredVillagers.size() + ").";
                    SafeTickHelper.sendChat(client, msg, ChatFormatting.GREEN);
                    AutonomaLog.info(msg);
                } else {
                    SafeTickHelper.sendChat(client, "Villager tersebut sudah terdaftar.", ChatFormatting.YELLOW);
                }
            } else {
                SafeTickHelper.sendChat(client, "Arahkan crosshair ke Villager dalam jarak 6 blok.", ChatFormatting.RED);
            }
            return;
        }

        BlockHitResult hit = raycastBlock(client, 8.0);
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            SafeTickHelper.sendChat(client, "Arahkan crosshair ke blok target yang valid.", ChatFormatting.RED);
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockPosKey key = BlockPosKey.of(pos, dim);

        switch (mode) {
            case STORAGE_CHEST -> {
                if (!config.storageChests.contains(key)) config.storageChests.add(key);
                SafeTickHelper.sendChat(client, "Berhasil menandai Chest Simpan di " + key.toShortString() + ".", ChatFormatting.GREEN);
                AutonomaLog.info("Tagged storage chest: " + key);
            }
            case SUPPLY_CHEST -> {
                if (!config.supplyChests.contains(key)) config.supplyChests.add(key);
                SafeTickHelper.sendChat(client, "Berhasil menandai Chest Suplai di " + key.toShortString() + ".", ChatFormatting.AQUA);
                AutonomaLog.info("Tagged supply chest: " + key);
            }
            case DROP_ZONE -> {
                config.dropZone = key;
                SafeTickHelper.sendChat(client, "Berhasil menandai Titik Buang / Lava di " + key.toShortString() + ".", ChatFormatting.GOLD);
                AutonomaLog.info("Tagged drop zone: " + key);
            }
            case POS1 -> {
                config.areaPos1 = key;
                SafeTickHelper.sendChat(client, "Area Kerja Pos1 diset di " + key.toShortString() + ".", ChatFormatting.YELLOW);
                AutonomaLog.info("Tagged area Pos1: " + key);
            }
            case POS2 -> {
                config.areaPos2 = key;
                SafeTickHelper.sendChat(client, "Area Kerja Pos2 diset di " + key.toShortString() + ".", ChatFormatting.YELLOW);
                AutonomaLog.info("Tagged area Pos2: " + key);
            }
            default -> {}
        }
        ConfigManager.getInstance().markDirty();
    }

    public static BlockHitResult raycastBlock(Minecraft client, double maxDist) {
        if (!SafeTickHelper.isInWorld(client)) return null;
        Vec3 start = client.player.getEyePosition();
        Vec3 look = client.player.getViewVector(1.0f);
        Vec3 end = start.add(look.scale(maxDist));
        return client.level.clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player
        ));
    }

    public static Entity raycastEntity(Minecraft client, double maxDist) {
        if (client != null && client.hitResult instanceof EntityHitResult ehr) {
            if (ehr.getEntity().distanceTo(client.player) <= maxDist) {
                return ehr.getEntity();
            }
        }
        return null;
    }

    public static boolean hasLineOfSight(Minecraft client, BlockPos targetPos) {
        if (!SafeTickHelper.isInWorld(client) || targetPos == null) return false;
        Vec3 eyes = client.player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(targetPos);
        if (eyes.distanceToSqr(center) > 30.25) return false; // ~5.5 reach
        BlockHitResult hit = client.level.clip(new ClipContext(
                eyes, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player
        ));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(targetPos);
    }

    public static boolean hasEntityLineOfSight(Minecraft client, Entity target) {
        if (!SafeTickHelper.isInWorld(client) || target == null || !target.isAlive()) return false;
        return client.player.hasLineOfSight(target) && client.player.distanceTo(target) <= 5.5;
    }

    public static Villager findVillagerByUuid(Minecraft client, String uuidStr) {
        if (!SafeTickHelper.isInWorld(client) || uuidStr == null || uuidStr.isEmpty()) return null;
        try {
            UUID target = UUID.fromString(uuidStr);
            for (Entity e : client.level.entitiesForRendering()) {
                if (e instanceof Villager v && v.getUUID().equals(target) && v.isAlive()) {
                    return v;
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }
}
