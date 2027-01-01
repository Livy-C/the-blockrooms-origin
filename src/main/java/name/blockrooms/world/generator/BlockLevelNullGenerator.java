package name.blockrooms.world.generator;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.Blockrooms;
import name.blockrooms.entity.ModEntities;
import name.blockrooms.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.concurrent.CompletableFuture;

public class BlockLevelNullGenerator extends SimpleGenerator {

    public static final int PLATFORM_HALF = 16;
    /** 平台石头层 y */
    public static final int PLATFORM_Y = 0;
    /** 中心木桶位置（平台正中心上方） */
    public static final BlockPos BARREL_POS = new BlockPos(0, 1, 0);
    public static final int MILK_STOCK = 9;

    /** 虚无之船锚点（平台南方虚空上方，悬浮） */
    public static final BlockPos VOID_BOAT_ORIGIN = new BlockPos(0, 24, 96);
    /** 虚无之船模板 */
    private static final Identifier VOID_BOAT_TEMPLATE = Identifier.fromNamespaceAndPath(Blockrooms.MODID, "void_boat");
    /** 船舱、主甲板和后甲板上方各留两格净空，供潜伏者开壳。 */
    private static final BlockPos[] SHULKER_SPOTS = {
            new BlockPos(6, 2, 9), new BlockPos(3, 7, 13), new BlockPos(9, 9, 22)
    };

    public static final MapCodec<BlockLevelNullGenerator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source").forGetter(BlockLevelNullGenerator::getBiomeSource)
            ).apply(instance, BlockLevelNullGenerator::new)
    );

    public BlockLevelNullGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structureManager, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        for (int x = 0; x < 16; x++) {
            int wx = cp.getMinBlockX() + x;
            if (Math.abs(wx) > PLATFORM_HALF) continue;
            for (int z = 0; z < 16; z++) {
                int wz = cp.getMinBlockZ() + z;
                if (Math.abs(wz) > PLATFORM_HALF) continue;
                chunk.setBlockState(new BlockPos(x, PLATFORM_Y, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_NONE);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        // 平台中心放置木桶（SPAWN 阶段禁止 WorldGenRegion.setBlock，直接写 ChunkAccess）
        ChunkPos cp = level.getCenter();
        if (cp.x() == 0 && cp.z() == 0) {
            ChunkAccess chunk = level.getChunk(0, 0);
            var state = Blocks.BARREL.defaultBlockState();
            chunk.setBlockState(BARREL_POS, state, Block.UPDATE_CLIENTS);
            BarrelBlockEntity barrel = new BarrelBlockEntity(BARREL_POS, state);
            for (int i = 0; i < MILK_STOCK; i++) {
                barrel.setItem(i, new ItemStack(ModItems.ALMOND_MILK_BUCKET.get()));
            }
            chunk.setBlockEntity(barrel);
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        ChunkPos cp = chunk.getPos();
        if (cp.x() == VOID_BOAT_ORIGIN.getX() >> 4 && cp.z() == VOID_BOAT_ORIGIN.getZ() >> 4) {
            placeVoidBoat(level);
        }
        super.applyBiomeDecoration(level, chunk, structureManager);
    }

    private void placeVoidBoat(WorldGenLevel level) {
        StructureTemplateManager manager = level.getLevel().getServer().getStructureManager();
        StructureTemplate template = manager.get(VOID_BOAT_TEMPLATE).orElse(null);
        if (template == null) {
            Blockrooms.LOGGER.warn("NULL-DIAG: void_boat template missing");
            return;
        }
        BlockPos origin = VOID_BOAT_ORIGIN;
        // 按模板的 final_state 清除定位用拼图方块，避免实体与船体重叠。
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
                .addProcessor(JigsawReplacementProcessor.INSTANCE);
        if (!template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_NONE)) {
            return;
        }

        // 当前模板只有 elytra 标记，守卫和展示框必须独立兜底。
        boolean hasFrame = false;
        boolean hasSentry = false;
        for (StructureTemplate.JigsawBlockInfo jigsaw : template.getJigsaws(origin, Rotation.NONE)) {
            BlockPos p = jigsaw.info().pos();
            String name = jigsaw.name().getPath();
            if (name.contains("elytra") && !hasFrame) {
                hasFrame = placeFrame(level, p, JigsawBlock.getFrontFacing(jigsaw.info().state()));
            } else if (name.contains("sentry")) {
                hasSentry |= placeSentry(level, p);
            }
        }

        if (!hasSentry) {
            for (BlockPos spot : SHULKER_SPOTS) {
                placeSentry(level, origin.offset(spot));
            }
        }
        if (!hasFrame) {
            findFrameSpot(level, origin);
        }
    }

    private static boolean placeSentry(WorldGenLevel level, BlockPos pos) {
        BlockPos floor = pos.below();
        if (!level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) {
            return false;
        }
        var shulker = ModEntities.BLACKSTONE_SHULKER.get().create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (shulker == null) return false;
        shulker.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        return level.addFreshEntity(shulker);
    }

    private static boolean placeFrame(WorldGenLevel level, BlockPos pos, Direction facing) {
        if (!level.isEmptyBlock(pos) || !level.getBlockState(pos.relative(facing.getOpposite())).isSolid()) {
            return false;
        }
        ItemFrame frame = new ItemFrame(level.getLevel(), pos, facing);
        frame.setSilent(true);
        frame.setItem(new ItemStack(Items.ELYTRA), false);
        frame.setSilent(false);
        return level.addFreshEntity(frame);
    }

    private static void findFrameSpot(WorldGenLevel level, BlockPos origin) {
        for (int z = 27; z >= 10; z--) {
            for (int y = 14; y >= 4; y--) {
                for (int x = 0; x < 13; x++) {
                    if (placeFrame(level, origin.offset(x, y, z).north(), Direction.NORTH)) {
                        return;
                    }
                }
            }
        }
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return 0;
    }
}
