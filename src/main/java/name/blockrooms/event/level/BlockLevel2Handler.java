package name.blockrooms.event.level;

import name.blockrooms.entity.ai.TunnelAmbushGoal;
import name.blockrooms.environment.InfestedWall;
import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import name.blockrooms.world.generator.BlockLevel2Generator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber
public class BlockLevel2Handler {
    private static boolean exposed(ServerPlayer player) {
        ServerLevel level = player.level();
        return level.dimension().equals(ModLevels.BLOCKLEVEL_2) && level.getDifficulty() != Difficulty.PEACEFUL
                && level.isSpawningMonsters() && player.isAlive() && !player.isInvulnerable()
                && !player.isCreative() && !player.isSpectator() && player.connection.hasClientLoaded()
                && unlitTunnel(level, player.blockPosition());
    }

    private static boolean unlitTunnel(ServerLevel level, BlockPos pos) {
        return BlockLevel2Generator.isDarkTunnel(level, pos) && level.getBrightness(LightLayer.BLOCK, pos) == 0;
    }

    @SubscribeEvent
    public static void onApproach(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 5 != 0 || !exposed(player)) return;
        InfestedWall.approach(player);
        TunnelAmbushGoal.alert(player, false);
    }

    @SubscribeEvent
    public static void onOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !exposed(player)) return;
        var menu = event.getContainer();
        if (!(menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu)) return;
        var inventory = menu.getSlot(0).container;
        BlockPos pos;
        if (inventory instanceof RandomizableContainerBlockEntity box) {
            pos = box.getBlockPos();
        } else if (inventory instanceof CompoundContainer pair
                && player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof ChestBlockEntity chest && pair.contains(chest)) {
            pos = hit.getBlockPos();
        } else return;
        if (unlitTunnel(player.level(), pos)) TunnelAmbushGoal.alert(player, true);
    }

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
