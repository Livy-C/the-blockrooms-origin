package name.blockrooms.util;

import name.blockrooms.block.ModBlocks;
import name.blockrooms.world.generator.BlockLevel1Generator;
import name.blockrooms.world.generator.BlockLevelNullGenerator;
import name.blockrooms.world.generator.TheGalleryGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

public class TeleportUtils {
    public static final Map<ResourceKey<Level>, UnaryOperator<Vec3>> STANDARD_TARGET = new HashMap<>();

    public static boolean teleportPlayer(Entity entity, ResourceKey<Level> level) {
        return teleportNear(entity, level, entity.position());
    }

    public static boolean noclip(Entity entity, ResourceKey<Level> level) {
        var random = entity.getRandom();
        if (level.equals(ModLevels.BLOCKLEVEL_NULL)) {
            int radius = BlockLevelNullGenerator.PLATFORM_HALF - 1;
            return teleportPlayer(entity, level, new Vec3(random.nextInt(2 * radius + 1) - radius,
                    BlockLevelNullGenerator.PLATFORM_Y + 1, random.nextInt(2 * radius + 1) - radius));
        }
        Vec3 center = new Vec3(random.nextInt(513) - 256, 0, random.nextInt(513) - 256);
        return teleportNear(entity, level, center);
    }

    private static boolean teleportNear(Entity entity, ResourceKey<Level> level, Vec3 origin) {
        Vec3 pos = STANDARD_TARGET.getOrDefault(level, UnaryOperator.identity()).apply(origin);
        if (level.equals(ModLevels.BLOCKLEVEL_4) || level.equals(Level.OVERWORLD)) {
            ServerLevel target = destination(entity, level);
            if (target == null) return false;
            BlockPos surface = findSurface(target, BlockPos.containing(pos));
            return surface != null && teleportTo(entity, target, Vec3.atBottomCenterOf(surface));
        }
        return teleportPlayer(entity, level, pos);
    }

    public static boolean teleportPlayer(Entity entity, ResourceKey<Level> level, Vec3 pos) {
        return teleportPlayer(entity, level, pos, true);
    }

    public static boolean teleportPlayer(Entity entity, ResourceKey<Level> level, Vec3 pos, boolean doFindSafeSpot) {
        ServerLevel target = destination(entity, level);
        if (target == null) return false;
        if (doFindSafeSpot) {
            BlockPos safe = findSafeSpot(target, BlockPos.containing(pos));
            if (safe == null) return false;
            pos = Vec3.atBottomCenterOf(safe);
        }
        return teleportTo(entity, target, pos);
    }

    private static @Nullable ServerLevel destination(Entity entity, ResourceKey<Level> level) {
        return entity.level() instanceof ServerLevel source ? source.getServer().getLevel(level) : null;
    }

    private static boolean teleportTo(Entity entity, ServerLevel level, Vec3 vec) {
        if (!entity.teleportTo(level, vec.x, vec.y, vec.z, Set.of(), entity.getYRot(), entity.getXRot(), true)) return false;
        entity.resetFallDistance();
        return true;
    }

    private static @Nullable BlockPos findSurface(ServerLevel level, BlockPos origin) {
        BlockPos water = null;
        for (BlockPos column : BlockPos.withinManhattan(origin, 16, 0, 16)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            int y = level.getChunkAt(column).getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()) + 1;
            BlockPos pos = column.atY(y);
            if (isSafe(level, pos)) return pos;
            if (water == null && level.getBlockState(pos.below()).is(Blocks.WATER)
                    && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())) water = pos;
        }
        return water;
    }

    @Nullable
    public static BlockPos findSafeSpot(Level level, BlockPos target) {
        for (BlockPos pos : BlockPos.withinManhattan(target, 16, 3, 16)) {
            if (isSafe(level, pos)) return pos.immutable();
        }
        return null;
    }

    public static boolean isSafe(Level level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos.below()) || level.isOutsideBuildHeight(pos.above())
                || !level.getWorldBorder().isWithinBounds(pos)) return false;
        BlockPos below = pos.below();
        BlockState floor = level.getBlockState(below);
        return (floor.isFaceSturdy(level, below, Direction.UP) || floor.is(BlockTags.WOOL_CARPETS))
                && !EntityTypes.PLAYER.isBlockDangerous(floor) && !floor.is(ModBlocks.HEATED_IRON_BLOCK)
                && isClear(level, pos) && isClear(level, pos.above())
                && !(level instanceof ServerLevel server && server.dimension() == ModLevels.BLOCKLEVEL_1
                && BlockLevel1Generator.walkInExit(server, pos) != null);
    }

    private static boolean isClear(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.isAir() || (state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty()
                && !state.is(ModBlocks.NOCLIP_POINT) && !state.is(ModBlocks.TELEPORTER_BLOCK)
                && !EntityTypes.PLAYER.isBlockDangerous(state));
    }

    static {
        STANDARD_TARGET.put(Level.OVERWORLD, pos -> new Vec3(pos.x(), 64, pos.z()));
        STANDARD_TARGET.put(Level.END, pos -> new Vec3(0, 4, 0));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_0, pos -> new Vec3(pos.x(), 64 + 1, pos.z()));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_1, pos -> new Vec3(pos.x(), 1, pos.z()));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_2, pos -> new Vec3(pos.x(), 1, pos.z()));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_3, pos -> new Vec3(pos.x(), 1, pos.z()));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_NULL, pos -> new Vec3(0, 1, 0));
        STANDARD_TARGET.put(ModLevels.BLOCKLEVEL_4, pos -> new Vec3(pos.x(), 64, pos.z()));
        STANDARD_TARGET.put(ModLevels.GALLERY, pos -> new Vec3(2, 1, TheGalleryGenerator.SPAWN_Z));

    }
}
