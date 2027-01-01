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
        // BLOCK 阶段已通过右键权限与潜行检查；原版只在主手调用拉杆的 useWithoutItem。
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.BLOCK || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ModLevels.BLOCKLEVEL_2)
                || !(event.getPlayer() instanceof ServerPlayer player) || player.isSpectator()) return;

        BlockPos pos = event.getPos();
        if (!BlockLevel2Generator.isAnomalousLever(level, pos)) return;

        // 等原版交互和所有保护监听器执行完。两人可能在同一刻拨动同一拉杆，不能按最终通电状态判定。
        var server = level.getServer();
        server.schedule(server.wrapRunnable(() -> {
            if (!event.isCanceled() && player.level() == level && player.isAlive() && !player.isSpectator()
                    && BlockLevel2Generator.isAnomalousLever(level, pos)) {
                TeleportUtils.teleportPlayer(player, ModLevels.BLOCKLEVEL_3);
            }
        }));
    }
}
