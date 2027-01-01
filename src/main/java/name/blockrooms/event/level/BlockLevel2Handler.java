package name.blockrooms.event.level;

import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import name.blockrooms.world.generator.BlockLevel2Generator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;

@EventBusSubscriber
public class BlockLevel2Handler {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLeverUse(UseItemOnBlockEvent event) {
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.BLOCK || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ModLevels.BLOCKLEVEL_2)
                || !(event.getPlayer() instanceof ServerPlayer player) || player.isSpectator()) return;

        BlockPos pos = event.getPos();
        if (!BlockLevel2Generator.isAnomalousLever(level, pos)) return;

        var server = level.getServer();
        server.schedule(server.wrapRunnable(() -> {
            if (!event.isCanceled() && player.level() == level && player.isAlive() && !player.isSpectator()
                    && BlockLevel2Generator.isAnomalousLever(level, pos)) {
                TeleportUtils.teleportPlayer(player, ModLevels.BLOCKLEVEL_3);
            }
        }));
    }
}
