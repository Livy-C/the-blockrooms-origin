package name.blockrooms.world.generator;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.environment.NoclipPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;

import java.util.stream.Stream;

public class BlockLevel4Generator extends NoiseBasedChunkGenerator {
    public static final MapCodec<BlockLevel4Generator> CODEC = RecordCodecBuilder.mapCodec(
            p_255585_ -> p_255585_.group(
                            BiomeSource.CODEC.fieldOf("biome_source").forGetter(BlockLevel4Generator::getBiomeSource),
                            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(BlockLevel4Generator::generatorSettings)
                    )
                    .apply(p_255585_, p_255585_.stable(BlockLevel4Generator::new))
    );

    public BlockLevel4Generator(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        super(biomeSource, settings);
    }

    @Override
    public void buildSurface(WorldGenRegion worldGenRegion, StructureManager structureManager, RandomState randomState, ChunkAccess chunk) {
        super.buildSurface(worldGenRegion, structureManager, randomState, chunk);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for(int y = -64;y < -50;y++){
                    chunk.setBlockState(new BlockPos(x, y, z), Blocks.VOID_AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS);
                }
                chunk.setBlockState(new BlockPos(x, -50, z), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS);
            }
        }

    }

    @Override
    public void applyCarvers(WorldGenRegion p_224224_, long p_224225_, RandomState p_224226_, BiomeManager p_224227_, StructureManager p_224228_, ChunkAccess p_224229_) {
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        super.applyBiomeDecoration(level, chunk, structureManager);
        if (chunk.getAllReferences().isEmpty()) return;
        villageHouses(structureManager, chunk.getPos()).forEach(box -> markWall(chunk, box));
    }

    // 只认房屋模板，不把道路、水井、农田或整个村庄包围盒当作出口。
    private static Stream<BoundingBox> villageHouses(StructureManager manager, ChunkPos cp) {
        var registry = manager.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        return manager.startsForStructure(cp, s -> registry.get(registry.getId(s))
                        .map(holder -> holder.is(StructureTags.VILLAGE)).orElse(false)).stream()
                .flatMap(start -> start.getPieces().stream())
                .filter(piece -> piece instanceof PoolElementStructurePiece pool
                        && pool.getElement() instanceof SinglePoolElement single && isHouse(single))
                .map(piece -> piece.getBoundingBox());
    }

    private static boolean isHouse(SinglePoolElement single) {
        String path = single.getTemplateLocation().getPath();
        return path.contains("/houses/") && !path.contains("_farm_") && !path.contains("_animal_pen_");
    }

    public static boolean isVillageHouse(StructureManager manager, BlockPos pos) {
        return villageHouses(manager, ChunkPos.containing(pos)).anyMatch(box -> box.isInside(pos));
    }

    private static void markWall(ChunkAccess chunk, BoundingBox box) {
        var cp = chunk.getPos();
        if (!cp.contains(box.getCenter())) return;
        int y = box.minY() + 1;
        BlockPos fallback = null;
        for (var pos : BlockPos.betweenClosed(Math.max(box.minX(), cp.getMinBlockX() + 1), y,
                Math.max(box.minZ(), cp.getMinBlockZ() + 1), Math.min(box.maxX(), cp.getMaxBlockX() - 1),
                y + 1, Math.min(box.maxZ(), cp.getMaxBlockZ() - 1))) {
            if (!chunk.getBlockState(pos).isCollisionShapeFullBlock(chunk, pos)
                    || !chunk.getBlockState(pos.above()).isCollisionShapeFullBlock(chunk, pos.above())) continue;
            for (var dir : Direction.Plane.HORIZONTAL) {
                var front = pos.relative(dir);
                if (!canStand(chunk, front)) continue;
                // 村屋常有高出地表一格的地基。优先让玩家能从区域外平走进墙。
                if (canStand(chunk, front.relative(dir))) {
                    NoclipPoint.generate(chunk, pos);
                    return;
                }
                if (fallback == null) fallback = pos.immutable();
            }
        }
        if (fallback != null) NoclipPoint.generate(chunk, fallback);
    }

    private static boolean canStand(ChunkAccess chunk, BlockPos feet) {
        if (!chunk.getPos().contains(feet)) return false;
        var floor = feet.below();
        return chunk.getBlockState(floor).isCollisionShapeFullBlock(chunk, floor)
                && chunk.getBlockState(feet).isAir() && chunk.getBlockState(feet.above()).isAir();
    }
}
