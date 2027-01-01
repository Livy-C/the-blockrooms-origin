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

/**
 * Structure-void-like teleporter: no collision volume, pure black texture.
 * Any player or entity whose bounding box overlaps the block is teleported
 * according to the data stored in its {@link TeleporterBlockEntity}, which
 * mirrors the {@link TeleportUtils#STANDARD_TARGET} format (target dimension
 * -> destination). The first valid entry wins.
 */
public class TeleporterBlock extends Block implements EntityBlock {
    /** Persistent-data key holding the last teleport tick per entity (cooldown). */
    public static final String LAST_USE_TAG = "blockrooms.last_teleporter_use";
    /** Minimum ticks between two teleports of the same entity. */
    private static final int COOLDOWN_TICKS = 10;

    public TeleporterBlock(Properties properties) {
        super(properties);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TeleporterBlockEntity(pos, state);
    }

    /**
     * The block has no physical collision, but must still register entity
     * overlaps: returning a full shape makes the entity-tracking system call
     * {@link #entityInside} while an entity is inside the cell.
     */
    @Override
    protected VoxelShape getEntityInsideCollisionShape(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return Shapes.block();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
                                InsideBlockEffectApplier applier, boolean isInside) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof TeleporterBlockEntity blockEntity)) {
            return;
        }
        // Per-entity cooldown: entityInside fires every tick while overlapping.
        CompoundTag data = entity.getPersistentData();
        long now = serverLevel.getGameTime();
        if (now - data.getLongOr(LAST_USE_TAG, -COOLDOWN_TICKS) < COOLDOWN_TICKS) return;
        for (TeleporterBlockEntity.Target target : blockEntity.getTargets()) {
            if (serverLevel.getServer().getLevel(target.dimension()) == null) continue;
            data.putLong(LAST_USE_TAG, now);
            boolean moved = target.position() == null
                    ? TeleportUtils.teleportPlayer(entity, target.dimension())
                    : TeleportUtils.teleportPlayer(entity, target.dimension(), target.position());
            if (moved) return;
        }
    }
}
