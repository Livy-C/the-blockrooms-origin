package name.blockrooms.event.level;

import name.blockrooms.block.TeleporterBlock;
import name.blockrooms.block.entity.TeleporterBlockEntity.Target;
import name.blockrooms.util.ModLevels;
import name.blockrooms.world.generator.BlockLevel1Generator;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

@EventBusSubscriber
public final class BlockLevel1ExitHandler {
    private static final List<Target> SANDSTONE_RETURN = List.of(new Target(ModLevels.BLOCKLEVEL_0, null));
    private static final List<Target> LEGACY_CORRIDOR = List.of(new Target(ModLevels.BLOCKLEVEL_2, null));

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()
                || player.level().dimension() != ModLevels.BLOCKLEVEL_1 || player.isChangingDimension()) return;
        var level = player.level();
        var exit = BlockLevel1Generator.walkInExit(level, player.blockPosition());
        if (exit == BlockLevel1Generator.RoomType.SANDSTONE) TeleporterBlock.tryTeleport(level, player, SANDSTONE_RETURN);
        if (exit == BlockLevel1Generator.RoomType.EXIT) TeleporterBlock.tryTeleport(level, player, LEGACY_CORRIDOR);
    }
}
