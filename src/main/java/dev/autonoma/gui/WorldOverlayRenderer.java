package dev.autonoma.gui;

import dev.autonoma.core.BotConfig;
import dev.autonoma.core.BotController;
import dev.autonoma.core.ConfigManager;
import dev.autonoma.pathfinding.PathNode;
import dev.autonoma.util.BlockPosKey;
import dev.autonoma.util.RaytraceTagger;
import dev.autonoma.util.SafeTickHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Toggleable 3D world overlay rendering translucent path previews and color-coded boxes for
 * Storage Chests, Supply Chests, Drop Zone, Mining Area Pos1-Pos2, and registered Villagers.
 */
public final class WorldOverlayRenderer {

    public void render(WorldRenderContext context, BotController controller) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!SafeTickHelper.isInWorld(client)) return;
        BotConfig cfg = ConfigManager.getInstance().getConfig();
        if (!cfg.worldOverlayEnabled) return;

        VertexConsumerProvider consumers = context.consumers();
        MatrixStack matrices = context.matrixStack();
        if (consumers == null || matrices == null) return;

        Vec3d cam = context.camera().getPos();
        String dim = SafeTickHelper.getCurrentDimension(client);
        VertexConsumer lines = consumers.getBuffer(RenderLayer.getLines());

        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        MatrixStack.Entry entry = matrices.peek();

        // 1. Storage Chests (Emerald Green)
        for (BlockPosKey key : cfg.storageChests) {
            if (key.sameDimension(dim)) {
                drawBox(lines, entry, new Box(key.toBlockPos()), 0.20f, 0.90f, 0.55f, 0.85f);
            }
        }

        // 2. Supply Chests (Cyan Blue)
        for (BlockPosKey key : cfg.supplyChests) {
            if (key.sameDimension(dim)) {
                drawBox(lines, entry, new Box(key.toBlockPos()), 0.18f, 0.78f, 0.98f, 0.85f);
            }
        }

        // 3. Drop Zone / Lava (Orange Red)
        if (cfg.dropZone != null && cfg.dropZone.sameDimension(dim)) {
            drawBox(lines, entry, new Box(cfg.dropZone.toBlockPos()), 1.0f, 0.40f, 0.20f, 0.92f);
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
            drawBox(lines, entry, new Box(minX, minY, minZ, maxX, maxY, maxZ), 0.98f, 0.80f, 0.08f, 0.75f);
        }

        // 5. Active target block highlight (Bright White/Cyan)
        BlockPos active = controller.getActiveTargetPos();
        if (active != null) {
            drawBox(lines, entry, new Box(active).expand(0.01), 0.95f, 0.98f, 1.0f, 0.95f);
        }

        // 6. Registered Villagers (Violet Purple)
        for (BotConfig.VillagerRecord rec : cfg.registeredVillagers) {
            VillagerEntity v = RaytraceTagger.findVillagerByUuid(client, rec.uuid);
            if (v != null && v.isAlive()) {
                drawBox(lines, entry, v.getBoundingBox().expand(0.05), 0.78f, 0.45f, 0.98f, 0.88f);
            }
        }

        // 7. A* Path preview polyline (Translucent Teal)
        List<PathNode> path = controller.getPathFollower().getCurrentPath();
        int startIdx = Math.max(0, controller.getPathFollower().getCurrentIndex() - 1);
        for (int i = startIdx; i < path.size() - 1; i++) {
            PathNode a = path.get(i);
            PathNode b = path.get(i + 1);
            drawLine(lines, entry,
                    a.x + 0.5f, a.y + 0.25f, a.z + 0.5f,
                    b.x + 0.5f, b.y + 0.25f, b.z + 0.5f,
                    0.18f, 0.88f, 0.80f, 0.78f);
        }

        matrices.pop();
    }

    private void drawBox(VertexConsumer vc, MatrixStack.Entry entry, Box b,
                         float r, float g, float bl, float a) {
        float x1 = (float) b.minX, y1 = (float) b.minY, z1 = (float) b.minZ;
        float x2 = (float) b.maxX, y2 = (float) b.maxY, z2 = (float) b.maxZ;

        // Bottom edges
        drawLine(vc, entry, x1, y1, z1, x2, y1, z1, r, g, bl, a);
        drawLine(vc, entry, x2, y1, z1, x2, y1, z2, r, g, bl, a);
        drawLine(vc, entry, x2, y1, z2, x1, y1, z2, r, g, bl, a);
        drawLine(vc, entry, x1, y1, z2, x1, y1, z1, r, g, bl, a);
        // Top edges
        drawLine(vc, entry, x1, y2, z1, x2, y2, z1, r, g, bl, a);
        drawLine(vc, entry, x2, y2, z1, x2, y2, z2, r, g, bl, a);
        drawLine(vc, entry, x2, y2, z2, x1, y2, z2, r, g, bl, a);
        drawLine(vc, entry, x1, y2, z2, x1, y2, z1, r, g, bl, a);
        // Vertical edges
        drawLine(vc, entry, x1, y1, z1, x1, y2, z1, r, g, bl, a);
        drawLine(vc, entry, x2, y1, z1, x2, y2, z1, r, g, bl, a);
        drawLine(vc, entry, x2, y1, z2, x2, y2, z2, r, g, bl, a);
        drawLine(vc, entry, x1, y1, z2, x1, y2, z2, r, g, bl, a);
    }

    private void drawLine(VertexConsumer vc, MatrixStack.Entry entry,
                          float x1, float y1, float z1, float x2, float y2, float z2,
                          float r, float g, float b, float a) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0.0f;
        float ny = len > 1e-5f ? dy / len : 1.0f;
        float nz = len > 1e-5f ? dz / len : 0.0f;

        Matrix4f mat = entry.getPositionMatrix();
        vc.vertex(mat, x1, y1, z1).color(r, g, b, a).normal(entry, nx, ny, nz);
        vc.vertex(mat, x2, y2, z2).color(r, g, b, a).normal(entry, nx, ny, nz);
    }
}
