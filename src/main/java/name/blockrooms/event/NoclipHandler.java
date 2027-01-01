package name.blockrooms.event;

import name.blockrooms.block.ModBlocks;
import name.blockrooms.environment.NoclipPoint;
import name.blockrooms.network.NoclipCameraPayload;
import name.blockrooms.util.ModLevels;
import name.blockrooms.util.TeleportUtils;
import name.blockrooms.world.generator.BlockLevel4Generator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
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
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.List;

@EventBusSubscriber
public class NoclipHandler {
    private static final int CHECK_INTERVAL = 20;
    private static final String LAST_ATTEMPT = "blockrooms.last_noclip_attempt";
    private static final List<ResourceKey<Level>> MAIN = List.of(ModLevels.BLOCKLEVEL_0, ModLevels.BLOCKLEVEL_1,
            ModLevels.BLOCKLEVEL_2, ModLevels.BLOCKLEVEL_3, ModLevels.BLOCKLEVEL_4);
    private record Exit(ResourceKey<Level> target, double chance) {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        var dimension = player.level().dimension();
        if (dimension.equals(ModLevels.BLOCKLEVEL_3) && player.horizontalCollision) {
            BlockPos wall = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(0.4)));
            if (isMineExit(player.level().getBlockState(wall))) {
                travel(player, ModLevels.BLOCKLEVEL_4);
                return;
            }
        }
        if (player.tickCount % 100 == 0 && MAIN.contains(dimension) && player.getRandom().nextInt(8) == 0) {
            spawnTransient(player);
        }
        if (player.tickCount % 4 == 0) tryNoclip(player);
    }

    private static void spawnTransient(ServerPlayer player) {
        var level = player.level();
        var random = player.getRandom();
        for (int attempt = 0; attempt < 16; attempt++) {
            var pos = player.blockPosition().offset(random.nextInt(31) - 15, 0, random.nextInt(31) - 15);
            if (pos.distSqr(player.blockPosition()) < 25 || !level.isLoaded(pos)) continue;
            var wall = level.getBlockState(pos);
            if (wall.is(Blocks.BEDROCK) || !wall.isCollisionShapeFullBlock(level, pos)) continue;
            for (var direction : Direction.Plane.HORIZONTAL) {
                var front = pos.relative(direction);
                if (!level.isLoaded(front) || !TeleportUtils.isSafe(level, front)) continue;
                long expiry = level.getGameTime() + 400 + random.nextInt(801);
                if (new NoclipPoint(pos, expiry).change(level, false)) return;
            }
        }
    }

    public static boolean tryNoclip(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive() || player.isSleeping()) return false;
        var level = player.level();
        boolean overworld = level.dimension().equals(Level.OVERWORLD);
        if (!overworld && !MAIN.contains(level.dimension())) return false;
        long now = level.getGameTime();
        var data = player.getPersistentData();
        long elapsed = now - data.getLongOr(LAST_ATTEMPT, -CHECK_INTERVAL);
        if (elapsed >= 0 && elapsed < CHECK_INTERVAL) return false;
        var exit = destination(player, now);
        if (exit == null) return false;
        data.putLong(LAST_ATTEMPT, now);
        if (player.getRandom().nextDouble() < exit.chance()) travel(player, exit.target());
        return true;
    }

    private static @Nullable Exit destination(ServerPlayer player, long now) {
        var level = player.level();
        var from = level.dimension();
        NoclipPoint inside = null;
        boolean overlaps = false;
        var box = player.getBoundingBox().deflate(1.0E-5);
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) continue;
            var state = chunk.getBlockState(pos);
            if (from.equals(ModLevels.BLOCKLEVEL_0) && state.is(ModBlocks.NOCLIP_POINT)) return new Exit(ModLevels.BLOCKLEVEL_1, 0.95);
            if (state.isAir() || !state.isCollisionShapeFullBlock(level, pos)) continue;
            overlaps = true;
            if (from.equals(Level.OVERWORLD)) return new Exit(ModLevels.BLOCKLEVEL_0, 0.2);
            if (from.equals(ModLevels.BLOCKLEVEL_3) && state.is(BlockTags.LEAVES)) return new Exit(ModLevels.BLOCKLEVEL_4, 0.95);
            if (from.equals(ModLevels.BLOCKLEVEL_4) && !chunk.getAllReferences().isEmpty()
                    && BlockLevel4Generator.isVillageHouse(level.structureManager(), pos)) return new Exit(ModLevels.BLOCKLEVEL_1, 0.95);
            if (inside == null) inside = NoclipPoint.at(chunk, pos, now);
        }
        if (!overlaps) return null;
        if (inside == null) return new Exit(randomTarget(from, player.getRandom()), 0.2);
        if (!inside.stable()) return new Exit(randomTarget(from, player.getRandom()), 0.95);
        if (from.equals(ModLevels.BLOCKLEVEL_0) || from.equals(ModLevels.BLOCKLEVEL_4)) {
            return new Exit(ModLevels.BLOCKLEVEL_1, 0.95);
        }
        if (from.equals(ModLevels.BLOCKLEVEL_3)) return new Exit(ModLevels.BLOCKLEVEL_4, 0.95);
        return new Exit(randomTarget(from, RandomSource.create(level.getSeed() ^ inside.base().asLong())), 0.95);
    }

    private static ResourceKey<Level> randomTarget(ResourceKey<Level> from, RandomSource random) {
        int roll = random.nextInt(100);
        if (roll == 0) return Level.OVERWORLD;
        if (roll == 1) return ModLevels.BLOCKLEVEL_NULL;
        return MAIN.get((MAIN.indexOf(from) + 1 + random.nextInt(MAIN.size() - 1)) % MAIN.size());
    }

    private static boolean travel(ServerPlayer player, ResourceKey<Level> target) {
        var source = player.level().dimension();
        if (!TeleportUtils.noclip(player, target)) return false;
        if (ModLevels.isInBlockrooms(source) && !player.isCreative()) {
            var food = player.getFoodData();
            food.setFoodLevel(target.equals(Level.OVERWORLD) ? 20 : Math.max(0, food.getFoodLevel() - 2));
            food.setSaturation(Math.min(food.getSaturationLevel(), food.getFoodLevel()));
        }
        if (player.connection.hasChannel(NoclipCameraPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new NoclipCameraPayload(source.identifier(), target.identifier()));
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLeavesUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()
                || event.getHand() != InteractionHand.MAIN_HAND || event.getUseBlock().isFalse()
                || !player.level().dimension().equals(ModLevels.BLOCKLEVEL_3)
                || !isMineExit(player.level().getBlockState(event.getPos()))) return;
        if (travel(player, ModLevels.BLOCKLEVEL_4)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    private static boolean isMineExit(BlockState state) {
        return state.is(Blocks.OAK_LEAVES) && state.getValue(LeavesBlock.PERSISTENT);
    }
}
