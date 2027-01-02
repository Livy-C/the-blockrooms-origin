package name.blockrooms.block;

import name.blockrooms.block.entity.TeleporterBlockEntity;
import name.blockrooms.util.TeleportUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class TeleporterBlock extends Block implements EntityBlock {
    public static final String LAST_USE_TAG = "blockrooms.last_teleporter_use";
    private static final int COOLDOWN_TICKS = 10;

    public TeleporterBlock(Properties properties) {
        super(properties);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TeleporterBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getEntityInsideCollisionShape(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return Shapes.block();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
                                InsideBlockEffectApplier applier, boolean isInside) {
        if (level instanceof ServerLevel serverLevel && level.getBlockEntity(pos) instanceof TeleporterBlockEntity blockEntity) {
            tryTeleport(serverLevel, entity, blockEntity.getTargets());
        }
    }

    public static void tryTeleport(ServerLevel level, Entity entity, List<TeleporterBlockEntity.Target> targets) {
        if (entity.level() != level) return;
        CompoundTag data = entity.getPersistentData();
        long now = level.getGameTime();
        long elapsed = now - data.getLongOr(LAST_USE_TAG, -COOLDOWN_TICKS);
        if (elapsed >= 0 && elapsed < COOLDOWN_TICKS) return;
        for (TeleporterBlockEntity.Target target : targets) {
            if (level.getServer().getLevel(target.dimension()) == null) continue;
            data.putLong(LAST_USE_TAG, now);
            boolean moved = target.position() == null
                    ? TeleportUtils.teleportPlayer(entity, target.dimension())
                    : TeleportUtils.teleportPlayer(entity, target.dimension(), target.position());
            if (moved) return;
        }
    }
}
