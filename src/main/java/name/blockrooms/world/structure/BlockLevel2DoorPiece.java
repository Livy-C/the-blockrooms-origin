package name.blockrooms.world.structure;

import name.blockrooms.block.ModBlocks;
import name.blockrooms.block.entity.TeleporterBlockEntity;
import name.blockrooms.util.ModLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.jspecify.annotations.Nullable;

/**
 * BlockLevel 2 的门结构：3×3×2 的门洞墙（宽 3、高 3、深 2），
 * 生成在 y=1..3（anchor y=1——writable area 从 minY+1 开始，y=0 的方块会被丢弃）。
 *
 * <p>墙面上开一个 1×2 的门洞：云杉门结构放一扇云杉木门（spruce door），
 * 石英门结构不放门板。门洞后方上下两格均为传送方块：云杉门通往空值之室，石英门通往 BlockLevel 1。</p>
 */
public class BlockLevel2DoorPiece extends StructurePiece {
    private static final String ANCHOR_X_TAG = "AX";
    private static final String ANCHOR_Y_TAG = "AY";
    private static final String ANCHOR_Z_TAG = "AZ";
    private static final String FACING_TAG = "FACING";
    private static final String QUARTZ_TAG = "QUARTZ";
    private static final String TARGET_TAG = "TARGET";

    /** 门洞墙尺寸 */
    private static final int WALL_WIDTH = 3;
    private static final int WALL_HEIGHT = 3;
    private static final int DEPTH = 2;

    private final BlockPos anchor;
    private final Direction facing;
    private final boolean quartz;
    private final ResourceKey<Level> targetDimension;

    public BlockLevel2DoorPiece(BlockPos anchor, Direction facing, boolean quartz, ResourceKey<Level> targetDimension) {
        super(ModStructures.BL2_DOOR_PIECE_TYPE.get(), 0,
                BoundingBox.fromCorners(anchor, anchor.offset(WALL_WIDTH - 1, WALL_HEIGHT - 1, DEPTH - 1)));
        this.anchor = anchor;
        this.facing = facing;
        this.quartz = quartz;
        this.targetDimension = targetDimension;
    }

    /** 反序列化 */
    public BlockLevel2DoorPiece(CompoundTag tag) {
        super(ModStructures.BL2_DOOR_PIECE_TYPE.get(), tag);
        this.anchor = new BlockPos(tag.getIntOr(ANCHOR_X_TAG, 0), tag.getIntOr(ANCHOR_Y_TAG, 0), tag.getIntOr(ANCHOR_Z_TAG, 0));
        this.facing = Direction.from2DDataValue(tag.getIntOr(FACING_TAG, 0));
        this.quartz = tag.getIntOr(QUARTZ_TAG, 0) != 0;
        String dim = tag.getStringOr(TARGET_TAG, "");
        this.targetDimension = dim.isEmpty()
                ? (quartz ? ModLevels.BLOCKLEVEL_1 : ModLevels.BLOCKLEVEL_NULL)
                : ResourceKey.create(Registries.DIMENSION, Identifier.parse(dim));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt(ANCHOR_X_TAG, anchor.getX());
        tag.putInt(ANCHOR_Y_TAG, anchor.getY());
        tag.putInt(ANCHOR_Z_TAG, anchor.getZ());
        tag.putInt(FACING_TAG, facing.get2DDataValue());
        tag.putInt(QUARTZ_TAG, quartz ? 1 : 0);
        tag.putString(TARGET_TAG, targetDimension.identifier().toString());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        // 门板朝向必须与墙的深度一致，否则开门反而会挡住通道。
        Direction depth = facing;
        BlockPos spot = findWallSpot(level, chunkPos, depth);
        for (int i = 1; spot == null && i < 4; i++) {
            depth = depth.getClockWise();
            spot = findWallSpot(level, chunkPos, depth);
        }
        if (spot == null) {
            return;
        }

        BlockState frame = quartz ? Blocks.SMOOTH_QUARTZ.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy < WALL_HEIGHT; dy++) {
                for (int dz = 0; dz < DEPTH; dz++) {
                    BlockPos p = spot.relative(depth.getClockWise(), dx).above(dy).relative(depth, dz);
                    BlockState state = frame;
                    if (dx == 0 && dy < 2) {
                        if (dz == 1) {
                            state = ModBlocks.TELEPORTER_BLOCK.get().defaultBlockState();
                        } else if (quartz) {
                            state = Blocks.CAVE_AIR.defaultBlockState();
                        } else {
                            state = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, depth)
                                    .setValue(DoorBlock.HALF, dy == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                        }
                    }
                    if (!box.isInside(p) || !level.setBlock(p, state, Block.UPDATE_CLIENTS)) continue;
                    // 逐格取生成区块自己的方块实体；不能通过 ServerLevel 强制加载尚未生成完的区块。
                    if (state.hasBlockEntity() && level.getBlockEntity(p) instanceof TeleporterBlockEntity teleporter) {
                        teleporter.setTarget(targetDimension);
                    }
                }
            }
        }
    }

    /** 门洞中心四周各留一格，确保门框和传送方块都在当前区块。 */
    private @Nullable BlockPos findWallSpot(WorldGenLevel level, ChunkPos chunkPos, Direction depth) {
        if (fitsInWall(level, anchor, depth)) {
            return anchor;
        }
        for (int z = 1; z <= 14; z++) {
            for (int x = 1; x <= 14; x++) {
                BlockPos p = chunkPos.getBlockAt(x, anchor.getY(), z);
                if (fitsInWall(level, p, depth)) {
                    return p;
                }
            }
        }
        return null;
    }

    private static boolean fitsInWall(WorldGenLevel level, BlockPos p, Direction depth) {
        BlockPos front = p.relative(depth.getOpposite());
        if (!level.getBlockState(front).isAir() || !level.getBlockState(front.above()).isAir()) {
            return false;
        }
        // 只替换完整的石砖墙，避免覆盖已有门、容器或模板机关。
        for (BlockPos wall : BlockPos.betweenClosed(p.relative(depth.getCounterClockWise()),
                p.relative(depth.getClockWise()).relative(depth).above(WALL_HEIGHT - 1))) {
            if (!level.getBlockState(wall).is(Blocks.STONE_BRICKS)) {
                return false;
            }
        }
        return true;
    }
}
