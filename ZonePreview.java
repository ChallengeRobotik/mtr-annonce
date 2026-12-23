package fr.mtrcityrail.annonces.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.mtrcityrail.annonces.MtrMod;
import fr.mtrcityrail.annonces.Size;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Contour de la zone, dessiné uniquement sur l'écran de la personne qui configure. */
@Mod.EventBusSubscriber(modid = MtrMod.ID, value = Dist.CLIENT)
public final class ZonePreview {
    private static BlockPos pos;
    private static Size size;
    private static String dim;

    static void show(BlockPos p, Size s) {
        pos = p;
        size = s;
        dim = Minecraft.getInstance().level.dimension().location().toString();
    }

    static void hide(BlockPos p) { if (p.equals(pos)) pos = null; }

    static boolean shows(BlockPos p) { return p.equals(pos); }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { pos = null; }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || pos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !dim.equals(mc.level.dimension().location().toString())) return;
        if (mc.level.isLoaded(pos) && !mc.level.getBlockState(pos).is(MtrMod.SPEAKER.get())) { pos = null; return; }

        AABB b = size.box(pos);
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        // Quadrillage sur les murs, pour bien voir les limites même de près
        double stepX = Math.max(5, b.getXsize() / 20), stepY = Math.max(5, b.getYsize() / 20), stepZ = Math.max(5, b.getZsize() / 20);
        for (double x = b.minX + stepX; x < b.maxX; x += stepX) {
            line(pose, lines, new AABB(x, b.minY, b.minZ, x, b.maxY, b.minZ));
            line(pose, lines, new AABB(x, b.minY, b.maxZ, x, b.maxY, b.maxZ));
        }
        for (double z = b.minZ + stepZ; z < b.maxZ; z += stepZ) {
            line(pose, lines, new AABB(b.minX, b.minY, z, b.minX, b.maxY, z));
            line(pose, lines, new AABB(b.maxX, b.minY, z, b.maxX, b.maxY, z));
        }
        for (double y = b.minY + stepY; y < b.maxY; y += stepY)
            line(pose, lines, new AABB(b.minX, y, b.minZ, b.maxX, y, b.maxZ));
        LevelRenderer.renderLineBox(pose, lines, b, 1f, 0.8f, 0f, 1f);   // arêtes en jaune

        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void line(PoseStack pose, VertexConsumer lines, AABB box) {
        LevelRenderer.renderLineBox(pose, lines, box, 0.1f, 0.75f, 0.75f, 0.6f);
    }
}
