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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public final class NoclipPointRenderer {
    private record Echo(BlockModelRenderState model, int light, Vec3 offset, float tilt) {}
    record Fragment(BlockState state, int light, Vec3 offset) {}

    private static final ContextKey<List<Echo>> ECHOES = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Blockrooms.MODID, "noclip_echoes"));
    private static final Direction[] FACES = Direction.values();

    static List<Fragment> capture(Level level, Vec3 eye) {
        var center = BlockPos.containing(eye);
        var fragments = new ArrayList<Fragment>();
        for (var pos : BlockPos.betweenClosed(center.offset(-4, -3, -4), center.offset(4, 3, 4))) {
            var state = level.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || state.getRenderShape() != RenderShape.MODEL) continue;
            int light = exposedLight(level, pos);
            if (light >= 0) fragments.add(new Fragment(state, light, Vec3.atLowerCornerOf(pos).subtract(eye)));
        }
        return fragments;
    }

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        var camera = event.getRenderState().cameraRenderState;
        var eye = camera.pos;
        var echoes = new ArrayList<Echo>();
        event.getRenderState().setRenderData(ECHOES, echoes);
        var frame = NoclipCamera.currentFrame();
        if (frame != null) {
            event.getRenderState().blockOutlineRenderState = null;
            camera.smartCull = false;
            if (frame.departureOffset() != null && frame.shade() < 1) {
                var models = new IdentityHashMap<BlockState, BlockModelRenderState>();
                for (var block : NoclipCamera.fragments()) {
                    var offset = block.offset.subtract(frame.departureOffset());
                    var model = models.computeIfAbsent(block.state, NoclipPointRenderer::model);
                    echoes.add(new Echo(model, block.light, offset, 0));
                }
            }
            return;
        }
        double scale = Minecraft.getInstance().options.screenEffectScale().get();
        if (scale == 0) return;
        long now = level.getGameTime();
        double view = Math.toRadians(camera.yRot * 18.0 + camera.xRot * 23.0)
                + eye.x * 3.1 + eye.y * 4.3 + eye.z * 3.7;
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
                        if (!chunk.getPos().contains(pos)) continue;
                        var state = chunk.getBlockState(pos);
                        if (state.isAir() || state.hasBlockEntity() || state.getRenderShape() != RenderShape.MODEL
                                || !state.isCollisionShapeFullBlock(level, pos)) continue;
                        int light = exposedLight(level, pos);
                        if (light < 0) continue;
                        double phase = view + pos.getX() * 4.7 + pos.getY() * 2.5 + pos.getZ() * 5.3;
                        Vec3 offset = new Vec3(shift(pos.getX() - eye.x, phase, scale),
                                shift(pos.getY() - eye.y, phase + 2, scale), shift(pos.getZ() - eye.z, phase + 4, scale));
                        float tilt = (float) (scale * 0.012 * Math.rint(3 * Math.sin(phase - 0.7)));
                        echoes.add(new Echo(model(state), light, offset, tilt));
                        if (echoes.size() >= 96) return;
                    }
                }
            }
        }
    }

    private static double shift(double relative, double phase, double scale) {
        double wave = Math.sin(phase);
        double depth = 0.067 + Math.rint(3 * wave) / 96.0 + 0.006 * wave;
        return relative - scale * depth * Math.clamp((relative + 0.5) * 2, -1.0, 1.0);
    }

    private static int exposedLight(Level level, BlockPos pos) {
        int light = -1;
        for (var face : FACES) {
            var neighbour = pos.relative(face);
            if (level.getBlockState(neighbour).isSolidRender()) continue;
            light = LightCoordsUtil.max(Math.max(0, light), LightCoordsUtil.getLightCoords(level, neighbour));
        }
        return light;
    }

    private static BlockModelRenderState model(BlockState state) {
        var model = new BlockModelRenderState();
        Minecraft.getInstance().getBlockModelResolver().update(model, state, DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
        return model;
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var echoes = event.getLevelRenderState().getRenderData(ECHOES);
        if (echoes == null) return;
        var pose = event.getPoseStack();
        for (var echo : echoes) {
            pose.pushPose();
            pose.translate(echo.offset.x, echo.offset.y, echo.offset.z);
            if (echo.tilt != 0) {
                pose.translate(0.5, 0.5, 0.5);
                pose.mulPose(new Quaternionf().rotationXYZ(echo.tilt, -0.5F * echo.tilt, echo.tilt));
                pose.translate(-0.5, -0.5, -0.5);
            }
            echo.model.submit(pose, event.getSubmitNodeCollector(), echo.light, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}
