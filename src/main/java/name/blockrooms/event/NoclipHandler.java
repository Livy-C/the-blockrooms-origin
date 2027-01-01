package name.blockrooms.event;

import name.blockrooms.block.ModBlocks;
import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber
public class NoclipHandler {
    private static final int CHECK_INTERVAL = 20;
    private static final String LAST_ATTEMPT = "blockrooms.last_noclip_attempt";

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        if (player.level().dimension().equals(ModLevels.BLOCKLEVEL_3)) {
            if (player.horizontalCollision) {
                BlockPos wall = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(0.4)));
                if (isMineExit(player.level().getBlockState(wall))) {
                    TeleportUtils.teleportPlayer(player, ModLevels.BLOCKLEVEL_4);
                }
            }
        } else if (player.tickCount % CHECK_INTERVAL == 0) {
            tryNoclip(player);
        }
    }

    public static boolean tryNoclip(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) return false;
        Level level = player.level();
        if (!level.dimension().equals(Level.OVERWORLD) && !level.dimension().equals(ModLevels.BLOCKLEVEL_0)) return false;
        BlockPos pos = BlockPos.containing(player.getEyePosition());
        BlockState state = level.getBlockState(pos);
        if (!state.isSuffocating(level, pos)) return false;
        boolean overworld = level.dimension().equals(Level.OVERWORLD);
        if (!overworld && !state.is(ModBlocks.NOCLIP_POINT)) return false;
        long now = level.getGameTime();
        var data = player.getPersistentData();
        if (now - data.getLongOr(LAST_ATTEMPT, -CHECK_INTERVAL) < CHECK_INTERVAL) return false;
        data.putLong(LAST_ATTEMPT, now);
        if (player.getRandom().nextDouble() < (overworld ? 0.2 : 0.95)) {
            TeleportUtils.teleportPlayer(player, overworld ? ModLevels.BLOCKLEVEL_0 : ModLevels.BLOCKLEVEL_1);
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLeavesUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()
                || event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock().isFalse()
                || !player.level().dimension().equals(ModLevels.BLOCKLEVEL_3)
                || !isMineExit(player.level().getBlockState(event.getPos()))) return;
        if (TeleportUtils.teleportPlayer(player, ModLevels.BLOCKLEVEL_4)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    private static boolean isMineExit(BlockState state) {
        return state.is(Blocks.OAK_LEAVES) && state.getValue(LeavesBlock.PERSISTENT);
    }
}