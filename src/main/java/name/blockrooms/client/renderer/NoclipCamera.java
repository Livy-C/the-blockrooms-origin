package name.blockrooms.client.renderer;

import name.blockrooms.Blockrooms;
import name.blockrooms.network.NoclipCameraPayload;
import name.blockrooms.util.ModLevels;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;

@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public final class NoclipCamera {
    private static final long LEAVE_MS = 1050;
    private static final long ARRIVE_MS = 1300;
    private record Departure(NoclipCameraPayload route, float yaw, float pitch, double height,
                             List<NoclipPointRenderer.Fragment> blocks) {}
    public record Frame(Vec3 position, float yaw, float pitch, float roll, double shade,
                        @Nullable Vec3 departureOffset) {}

    private static @Nullable Departure departure;
    private static @Nullable Frame frame;
    private static boolean confirmed;
    private static long deadline;
    private static long lastFrameAt;
    private static long elapsed;

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(NoclipCameraPayload.TYPE, (route, context) -> {
            if (departure != null && route.equals(departure.route) && !confirmed && Util.getMillis() < deadline) {
                confirmed = true;
                deadline = Util.getMillis() + 60_000;
            }
        });
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        reset();
        var player = event.getOldPlayer();
        var from = player.level().dimension();
        var to = event.getNewPlayer().level().dimension();
        if (from.equals(to) || !player.isAlive() || (!ModLevels.isInBlockrooms(from) && !ModLevels.isInBlockrooms(to))
                || Minecraft.getInstance().options.screenEffectScale().get() == 0) return;
        departure = new Departure(new NoclipCameraPayload(from.identifier(), to.identifier()),
                player.getYRot(), player.getXRot(), Math.max(0, player.getEyeY() - player.level().getMinY()),
                NoclipPointRenderer.capture(player.level(), player.getEyePosition()));
        deadline = Util.getMillis() + 5000;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        departure = null;
        frame = null;
        confirmed = false;
        elapsed = 0;
    }

    public static @Nullable Frame update(Camera camera) {
        if (departure == null) return null;
        var mc = Minecraft.getInstance();
        if (camera != mc.gameRenderer.mainCamera()) return null;
        long now = Util.getMillis();
        double scale = mc.options.screenEffectScale().get();
        if (now > deadline || scale == 0 || mc.level == null || mc.player == null || !mc.player.isAlive()
                || !mc.level.dimension().identifier().equals(departure.route.to()) || camera.entity() != mc.player) {
            reset();
            return null;
        }
        if (!confirmed) return null;
        if (frame == null && (!mc.player.connection.hasClientLoaded()
                || mc.gui.screen() instanceof LevelLoadingScreen || mc.gui.overlay() != null)) return null;
        if (mc.gui.screen() != null || mc.gui.overlay() != null || mc.player.hurtTime > 0) {
            reset();
            return null;
        }
        if (frame == null) {
            deadline = now + 4000;
        } else {
            elapsed += Math.clamp(now - lastFrameAt, 0L, 75L);
        }
        lastFrameAt = now;
        if (elapsed >= LEAVE_MS + ARRIVE_MS) {
            reset();
            return null;
        }
        if (elapsed < LEAVE_MS) {
            frame = leave(camera.position(), mc.level.getMinY(), elapsed / (double) LEAVE_MS, scale);
        } else {
            frame = arrive(camera, mc.level.getMaxY(), (elapsed - LEAVE_MS) / (double) ARRIVE_MS, scale);
        }
        return frame;
    }

    private static Frame leave(Vec3 eye, int minY, double t, double scale) {
        double pull = 0.25 + 2.2 * scale * smooth(t / 0.64);
        double yaw = Math.toRadians(departure.yaw);
        double fall = scale * (9 * t * t * t + (departure.height + 12) * Math.pow(t, 10));
        Vec3 offset = new Vec3(Math.sin(yaw) * pull, -fall, -Math.cos(yaw) * pull);
        Vec3 position = new Vec3(eye.x, minY - 640, eye.z).add(offset);
        float pitch = Mth.lerp((float) (scale * smooth(t)), departure.pitch, -68F);
        float roll = (float) (scale * 7 * Math.sin(t * Math.PI));
        double shade = departure.blocks.isEmpty() ? 1 : smooth((t - 0.63) / 0.34);
        return new Frame(position, departure.yaw, pitch, roll, shade, offset);
    }

    private static Frame arrive(Camera camera, int maxY, double t, double scale) {
        Vec3 eye = camera.position();
        double height = scale * Math.max(0, maxY + 1 - eye.y) * Math.pow(1 - t, 5);
        float blend = (float) (scale * (1 - smooth((t - 0.34) / 0.66)));
        float pitch = Mth.lerp(blend, camera.xRot(), 76F);
        float roll = camera.getRoll() - (float) (scale * 5 * Math.sin(t * Math.PI));
        double shade = Math.max(1 - smooth(t / 0.32), 0.76 * smooth(height / 22));
        return new Frame(eye.add(0, height, 0), camera.yRot(), pitch, roll, shade, null);
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    static @Nullable Frame currentFrame() {
        return frame;
    }

    static List<NoclipPointRenderer.Fragment> fragments() {
        return departure.blocks;
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Pre event) {
        if (frame == null) return;
        event.setCanceled(true);
        var graphics = event.getGuiGraphics();
        int alpha = (int) Math.round(255 * frame.shade);
        if (alpha > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24);
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (frame != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onOverlay(RenderBlockScreenEffectEvent event) {
        if (frame != null) event.setCanceled(true);
    }
}
