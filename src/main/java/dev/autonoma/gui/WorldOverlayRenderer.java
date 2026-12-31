package dev.autonoma.gui;

import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotController;
import dev.autonoma.core.ConfigManager;
import dev.autonoma.pathfinding.PathNode;
import dev.autonoma.util.BlockPosKey;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Toggleable 3D world overlay rendering translucent path previews and color-coded boxes for
 * Storage Chests, Supply Chests, Drop Zone, Mining Area Pos1-Pos2, and registered Villagers.
 */
public final class WorldOverlayRenderer {

    public void render(WorldRenderContext context, BotController controller) {
        Minecraft client = Minecraft.getInstance();
        if (!SafeTickHelper.isInWorld(client)) return;
        BotConfig cfg = ConfigManager.getInstance().getConfig();
        if (!cfg.worldOverlayEnabled) return;

        Vec3 cam = context.camera().getPosition();
        String dim = SafeTickHelper.getCurrentDimension(client);
        List<LineSegment> lines = new ArrayList<>();

        // 1. Storage Chests (Emerald Green)
        for (BlockPosKey key : cfg.storageChests) {
            if (key.sameDimension(dim)) {
                drawBox(lines, new AABB(key.toBlockPos()), color(0.20f, 0.90f, 0.55f, 0.85f));
            }
        }

        // 2. Supply Chests (Cyan Blue)
        for (BlockPosKey key : cfg.supplyChests) {
            if (key.sameDimension(dim)) {
                drawBox(lines, new AABB(key.toBlockPos()), color(0.18f, 0.78f, 0.98f, 0.85f));
            }
        }

        // 3. Drop Zone / Lava (Orange Red)
        if (cfg.dropZone != null && cfg.dropZone.sameDimension(dim)) {
            drawBox(lines, new AABB(cfg.dropZone.toBlockPos()), color(1.0f, 0.40f, 0.20f, 0.92f));
        }

        // 4. Mining Area Pos1–Pos2 (Gold Amber)
        if (cfg.areaPos1 != null && cfg.areaPos2 != null
                && cfg.areaPos1.sameDimension(dim) && cfg.areaPos2.sameDimension(dim)) {
            double minX = Math.min(cfg.areaPos1.x, cfg.areaPos2.x);
            double minY = Math.min(cfg.areaPos1.y, cfg.areaPos2.y);
            double minZ = Math.min(cfg.areaPos1.z, cfg.areaPos2.z);
            double maxX = Math.max(cfg.areaPos1.x, cfg.areaPos2.x) + 1.0;
            double maxY = Math.max(cfg.areaPos1.y, cfg.areaPos2.y) + 1.0;
            double maxZ = Math.max(cfg.areaPos1.z, cfg.areaPos2.z) + 1.0;
            drawBox(lines, new AABB(minX, minY, minZ, maxX, maxY, maxZ), color(0.98f, 0.80f, 0.08f, 0.75f));
        }

        // 5. Active target block highlight (Bright White/Cyan)
        BlockPos active = controller.getActiveTargetPos();
        if (active != null) {
            drawBox(lines, new AABB(active).inflate(0.01), color(0.95f, 0.98f, 1.0f, 0.95f));
        }

        // 6. Registered Villagers (Violet Purple)
        for (BotConfig.VillagerRecord rec : cfg.registeredVillagers) {
            Villager v = RaytraceTagger.findVillagerByUuid(client, rec.uuid);
            if (v != null && v.isAlive()) {
                drawBox(lines, v.getBoundingBox().inflate(0.05), color(0.78f, 0.45f, 0.98f, 0.88f));
            }
        }

        // 7. A* Path preview polyline (Translucent Teal)
        List<PathNode> path = controller.getPathFollower().getCurrentPath();
        int startIdx = Math.max(0, controller.getPathFollower().getCurrentIndex() - 1);
        for (int i = startIdx; i < path.size() - 1; i++) {
            PathNode a = path.get(i);
            PathNode b = path.get(i + 1);
            addLine(lines,
                    a.x + 0.5f, a.y + 0.25f, a.z + 0.5f,
                    b.x + 0.5f, b.y + 0.25f, b.z + 0.5f,
                    color(0.18f, 0.88f, 0.80f, 0.78f));
        }

        if (lines.isEmpty()) return;

        PoseStack poseStack = context.matrixStack();
        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        var consumers = context.consumers();
        if (consumers != null) {
            VertexConsumer vertices = consumers.getBuffer(RenderType.lines());
            var pose = poseStack.last().pose();
            for (LineSegment line : lines) {
                vertices.addVertex(pose, line.x1, line.y1, line.z1).setColor(line.color);
                vertices.addVertex(pose, line.x2, line.y2, line.z2).setColor(line.color);
            }
        }
        poseStack.popPose();
    }

    private void drawBox(List<LineSegment> lines, AABB b, int color) {
        float x1 = (float) b.minX, y1 = (float) b.minY, z1 = (float) b.minZ;
        float x2 = (float) b.maxX, y2 = (float) b.maxY, z2 = (float) b.maxZ;

        // Bottom edges
        addLine(lines, x1, y1, z1, x2, y1, z1, color);
        addLine(lines, x2, y1, z1, x2, y1, z2, color);
        addLine(lines, x2, y1, z2, x1, y1, z2, color);
        addLine(lines, x1, y1, z2, x1, y1, z1, color);
        // Top edges
        addLine(lines, x1, y2, z1, x2, y2, z1, color);
        addLine(lines, x2, y2, z1, x2, y2, z2, color);
        addLine(lines, x2, y2, z2, x1, y2, z2, color);
        addLine(lines, x1, y2, z2, x1, y2, z1, color);
        // Vertical edges
        addLine(lines, x1, y1, z1, x1, y2, z1, color);
        addLine(lines, x2, y1, z1, x2, y2, z1, color);
        addLine(lines, x2, y1, z2, x2, y2, z2, color);
        addLine(lines, x1, y1, z2, x1, y2, z2, color);
    }

    private static void addLine(List<LineSegment> lines, float x1, float y1, float z1,
                                float x2, float y2, float z2, int color) {
        lines.add(new LineSegment(x1, y1, z1, x2, y2, z2, color));
    }

    private static int color(float r, float g, float b, float a) {
        return ARGB.colorFromFloat(a, r, g, b);
    }

    private record LineSegment(float x1, float y1, float z1, float x2, float y2, float z2, int color) {}
}
