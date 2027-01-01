package name.blockrooms.util;

import name.blockrooms.block.ModBlocks;
import name.blockrooms.block.TeleporterBlock;
import name.blockrooms.block.entity.TeleporterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

public final class TeleporterApi {
    private TeleporterApi() {
    }

    @Nullable
    public static TeleporterBlockEntity placeTeleporter(Level level, BlockPos pos, ResourceKey<Level> targetDimension) {
        return placeTeleporter(level, pos, targetDimension, null);
    }

    @Nullable
    public static TeleporterBlockEntity placeTeleporter(Level level, int x, int y, int z, ResourceKey<Level> targetDimension) {
        return placeTeleporter(level, new BlockPos(x, y, z), targetDimension, null);
    }

    @Nullable
    public static TeleporterBlockEntity placeTeleporter(Level level, BlockPos pos, ResourceKey<Level> targetDimension, @Nullable Vec3 destination) {
        if (level == null || pos == null || targetDimension == null) {
            return null;
        }
        level.setBlock(pos, ModBlocks.TELEPORTER_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        return setTarget(level, pos, new TeleporterBlockEntity.Target(targetDimension, destination));
    }

    @Nullable
    public static TeleporterBlockEntity placeTeleporter(Level level, int x, int y, int z, ResourceKey<Level> targetDimension, @Nullable Vec3 destination) {
        return placeTeleporter(level, new BlockPos(x, y, z), targetDimension, destination);
    }

    @Nullable
    public static TeleporterBlockEntity placeTeleporter(Level level, int x, int y, int z, ResourceKey<Level> targetDimension,
                                                        double destX, double destY, double destZ) {
        return placeTeleporter(level, new BlockPos(x, y, z), targetDimension, new Vec3(destX, destY, destZ));
    }

    @Nullable
    public static TeleporterBlockEntity setTarget(Level level, BlockPos pos, TeleporterBlockEntity.Target target) {
        return setTargets(level, pos, List.of(target));
    }

    @Nullable
    public static TeleporterBlockEntity setTargets(Level level, BlockPos pos, List<TeleporterBlockEntity.Target> targets) {
        if (level == null || pos == null || targets == null) {
            return null;
        }
        if (!(level.getBlockEntity(pos) instanceof TeleporterBlockEntity blockEntity)) {
            return null;
        }
        blockEntity.setTargets(targets);
        blockEntity.setChanged();
        return blockEntity;
    }
}
