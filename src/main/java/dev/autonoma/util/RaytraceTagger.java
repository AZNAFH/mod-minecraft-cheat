package dev.autonoma.util;

import dev.autonoma.core.AutonomaLog;
import dev.autonoma.core.BotConfig;
import dev.autonoma.core.ConfigManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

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

    public static void tagCrosshairTarget(MinecraftClient client, BotConfig config, TagMode mode) {
        if (!SafeTickHelper.isInWorld(client) || config == null || mode == null) return;
        String dim = SafeTickHelper.getCurrentDimension(client);

        if (mode == TagMode.VILLAGER) {
            Entity target = raycastEntity(client, 6.0);
            if (target instanceof VillagerEntity villager) {
                String uuid = villager.getUuidAsString();
                boolean exists = config.registeredVillagers.stream().anyMatch(v -> v.uuid.equals(uuid));
                if (!exists) {
                    BotConfig.VillagerRecord rec = new BotConfig.VillagerRecord();
                    rec.uuid = uuid;
                    rec.label = villager.getVillagerData().getProfession().toString();
                    rec.lastKnownPos = BlockPosKey.of(villager.getBlockPos(), dim);
                    config.registeredVillagers.add(rec);
                    ConfigManager.getInstance().markDirty();
                    String msg = "Villager ditambahkan: " + rec.label + " (Total: " + config.registeredVillagers.size() + ").";
                    SafeTickHelper.sendChat(client, msg, Formatting.GREEN);
                    AutonomaLog.info(msg);
                } else {
                    SafeTickHelper.sendChat(client, "Villager tersebut sudah terdaftar.", Formatting.YELLOW);
                }
            } else {
                SafeTickHelper.sendChat(client, "Arahkan crosshair ke Villager dalam jarak 6 blok.", Formatting.RED);
            }
            return;
        }

        BlockHitResult hit = raycastBlock(client, 8.0);
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            SafeTickHelper.sendChat(client, "Arahkan crosshair ke blok target yang valid.", Formatting.RED);
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockPosKey key = BlockPosKey.of(pos, dim);

        switch (mode) {
            case STORAGE_CHEST -> {
                if (!config.storageChests.contains(key)) config.storageChests.add(key);
                SafeTickHelper.sendChat(client, "Berhasil menandai Chest Simpan di " + key.toShortString() + ".", Formatting.GREEN);
                AutonomaLog.info("Tagged storage chest: " + key);
            }
            case SUPPLY_CHEST -> {
                if (!config.supplyChests.contains(key)) config.supplyChests.add(key);
                SafeTickHelper.sendChat(client, "Berhasil menandai Chest Suplai di " + key.toShortString() + ".", Formatting.AQUA);
                AutonomaLog.info("Tagged supply chest: " + key);
            }
            case DROP_ZONE -> {
                config.dropZone = key;
                SafeTickHelper.sendChat(client, "Berhasil menandai Titik Buang / Lava di " + key.toShortString() + ".", Formatting.GOLD);
                AutonomaLog.info("Tagged drop zone: " + key);
            }
            case POS1 -> {
                config.areaPos1 = key;
                SafeTickHelper.sendChat(client, "Area Kerja Pos1 diset di " + key.toShortString() + ".", Formatting.YELLOW);
                AutonomaLog.info("Tagged area Pos1: " + key);
            }
            case POS2 -> {
                config.areaPos2 = key;
                SafeTickHelper.sendChat(client, "Area Kerja Pos2 diset di " + key.toShortString() + ".", Formatting.YELLOW);
                AutonomaLog.info("Tagged area Pos2: " + key);
            }
            default -> {}
        }
        ConfigManager.getInstance().markDirty();
    }

    public static BlockHitResult raycastBlock(MinecraftClient client, double maxDist) {
        if (!SafeTickHelper.isInWorld(client)) return null;
        Vec3d start = client.player.getEyePos();
        Vec3d look = client.player.getRotationVec(1.0f);
        Vec3d end = start.add(look.multiply(maxDist));
        return client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player
        ));
    }

    public static Entity raycastEntity(MinecraftClient client, double maxDist) {
        if (client != null && client.crosshairTarget instanceof EntityHitResult ehr) {
            if (ehr.getEntity().distanceTo(client.player) <= maxDist) {
                return ehr.getEntity();
            }
        }
        return null;
    }

    public static boolean hasLineOfSight(MinecraftClient client, BlockPos targetPos) {
        if (!SafeTickHelper.isInWorld(client) || targetPos == null) return false;
        Vec3d eyes = client.player.getEyePos();
        Vec3d center = Vec3d.ofCenter(targetPos);
        if (eyes.squaredDistanceTo(center) > 30.25) return false; // ~5.5 reach
        BlockHitResult hit = client.world.raycast(new RaycastContext(
                eyes, center, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player
        ));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(targetPos);
    }

    public static boolean hasEntityLineOfSight(MinecraftClient client, Entity target) {
        if (!SafeTickHelper.isInWorld(client) || target == null || !target.isAlive()) return false;
        return client.player.canSee(target) && client.player.distanceTo(target) <= 5.5;
    }

    public static VillagerEntity findVillagerByUuid(MinecraftClient client, String uuidStr) {
        if (!SafeTickHelper.isInWorld(client) || uuidStr == null || uuidStr.isEmpty()) return null;
        try {
            UUID target = UUID.fromString(uuidStr);
            for (Entity e : client.world.getEntities()) {
                if (e instanceof VillagerEntity v && v.getUuid().equals(target) && v.isAlive()) {
                    return v;
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }
}
