package name.blockrooms.event.level;

import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber
public class GalleryExitHandler {
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof ItemFrame frame && frame.getItem().is(Items.PAINTING))) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || !player.level().dimension().equals(ModLevels.GALLERY)) return;
        if (TeleportUtils.teleportPlayer(player, ModLevels.BLOCKLEVEL_0)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }
}
