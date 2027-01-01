package name.blockrooms.event.level;

import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import name.blockrooms.world.generator.TheGalleryGenerator;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariants;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber
public class GalleryPassageHandler {
    private static final String LAST_PASSAGE_TAG = "blockrooms.last_gallery_passage";
    private static final int COOLDOWN_TICKS = 20;

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        ServerLevel level = player.level();
        boolean entrance = level.dimension().equals(ModLevels.BLOCKLEVEL_0);
        if (!entrance && !level.dimension().equals(ModLevels.GALLERY)) return;
        long now = level.getGameTime();
        if (now - player.getPersistentData().getLongOr(LAST_PASSAGE_TAG, -COOLDOWN_TICKS) < COOLDOWN_TICKS) return;

        for (Painting painting : level.getEntitiesOfClass(Painting.class, player.getBoundingBox().inflate(0.05))) {
            if (entrance) {
                // 0 层原有的小画中仅「冥想」通向画廊，兼容已生成的画。
                if (!painting.getVariant().is(PaintingVariants.MEDITATIVE)) continue;
                if (!TeleportUtils.teleportPlayer(player, ModLevels.GALLERY)) return;
            } else {
                var variant = painting.getVariant().value();
                if (variant.width() != 4 || variant.height() != 3) continue;
                int spacing = TheGalleryGenerator.CORRIDOR_SPACING;
                int corridor = Math.floorDiv(painting.getBlockZ(), spacing);
                int next = corridor + (painting.getDirection() == Direction.SOUTH ? -1 : 1);
                Vec3 destination = new Vec3(player.getX(), 1, next * spacing + TheGalleryGenerator.SPAWN_Z + 0.5);
                if (!TeleportUtils.teleportPlayer(player, ModLevels.GALLERY, destination)) return;
            }
            player.getPersistentData().putLong(LAST_PASSAGE_TAG, now);
            return;
        }
    }
}
