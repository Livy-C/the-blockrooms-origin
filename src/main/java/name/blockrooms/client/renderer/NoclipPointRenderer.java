package name.blockrooms.client.renderer;

import name.blockrooms.Blockrooms;
import name.blockrooms.environment.NoclipPoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.ArrayList;
import java.util.List;

/** 以原有方块模型叠出轻微错位，不随视角变化重建整个区块网格。 */
@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public final class NoclipPointRenderer {
    private record Echo(BlockModelRenderState model, int light, double x, double y, double z) {}

    private static final ContextKey<List<Echo>> ECHOES = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Blockrooms.MODID, "noclip_echoes"));
    private static final Direction[] FACES = Direction.values();

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        var camera = event.getRenderState().cameraRenderState;
        var eye = camera.pos;
        var echoes = new ArrayList<Echo>();
        event.getRenderState().setRenderData(ECHOES, echoes);
        long now = level.getGameTime();
        double view = camera.yRot * 0.91 + camera.xRot * 1.37 + eye.x * 3.1 + eye.y * 4.3 + eye.z * 3.7;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                var chunk = level.getChunkSource().getChunkNow((camera.blockPos.getX() >> 4) + x,
                        (camera.blockPos.getZ() >> 4) + z);
                if (chunk == null || !chunk.hasAttachments()) continue;
                for (var point : NoclipPoint.in(chunk)) {
                    var base = point.base();
                    if (!point.active(now) || base.distSqr(camera.blockPos) > 24 * 24
                            || !event.getFrustum().isVisible(new AABB(base.above()).inflate(1.1))) continue;
                    for (var pos : BlockPos.betweenClosed(base.offset(-1, 0, -1), base.offset(1, 2, 1))) {
                        // 跨界的点存于所有相关区块，每格只在其所属区块提交一次。
                        if (!chunk.getPos().contains(pos)) continue;
                        var state = chunk.getBlockState(pos);
                        if (state.isAir() || state.hasBlockEntity() || state.getRenderShape() != RenderShape.MODEL
                                || !state.isCollisionShapeFullBlock(level, pos)) continue;
                        int light = -1;
                        for (var face : FACES) {
                            var neighbour = pos.relative(face);
                            if (level.getBlockState(neighbour).isSolidRender()) continue;
                            light = LightCoordsUtil.max(Math.max(0, light), LightCoordsUtil.getLightCoords(level, neighbour));
                        }
                        if (light < 0) continue;
                        var model = new BlockModelRenderState();
                        Minecraft.getInstance().getBlockModelResolver().update(model, state, DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
                        double phase = view + pos.getX() * 4.7 + pos.getY() * 2.5 + pos.getZ() * 5.3;
                        echoes.add(new Echo(model, light, shift(pos.getX() - eye.x, phase),
                                shift(pos.getY() - eye.y, phase + 2), shift(pos.getZ() - eye.z, phase + 4)));
                        if (echoes.size() >= 96) return;
                    }
                }
            }
        }
    }

    private static double shift(double relative, double phase) {
        // 偏移始终稍朝镜头，避免与原面重合闪烁；不随游戏刻或碰撞状态变化。
        return relative - Math.copySign(0.025 + 0.021 * Math.sin(phase), relative + 0.5);
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var echoes = event.getLevelRenderState().getRenderData(ECHOES);
        if (echoes == null) return;
        var pose = event.getPoseStack();
        for (var echo : echoes) {
            pose.pushPose();
            pose.translate(echo.x, echo.y, echo.z);
            echo.model.submit(pose, event.getSubmitNodeCollector(), echo.light, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}
