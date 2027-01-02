package name.blockrooms.world.generator;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.Blockrooms;
import name.blockrooms.environment.InfestedWall;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class BlockLevel2Generator extends SimpleGenerator {
    public static final int FLOOR_Y = 0;
    public static final int CEILING_Y = 4;
    public static final int CAP_Y = CEILING_Y + 1;
    public static final int INTERIOR_MIN_Y = 1;
    public static final int INTERIOR_MAX_Y = 3;
    public static final int HEAT_MACHINE_DENOM = 1024;
    private static final int LEVER_DENOM = 24;
    private static final int LEVER_Y = INTERIOR_MIN_Y + 1;
    private static final int POST_REGION = 24;
    private static final int POST_VENT_Y = 6;
    private static final int MAIN_TUNNEL_SPACING = 12;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int NORTH = 1, EAST = 2, SOUTH = 4, WEST = 8;
    private static final int ALL = NORTH | EAST | SOUTH | WEST;
    public static final Identifier TPL_HEAT_MACHINE = id("heating_iron_block_machine");
    private static final Identifier OUTPOST = id("dark_tunnel_outpost");
    private static final Identifier[] SPECIAL_TEMPLATES = {id("coffin_room"), id("supplise_room"), id("sensing_room")};
    private static final BlockIgnoreProcessor DARK = new BlockIgnoreProcessor(List.of(Blocks.REDSTONE_WALL_TORCH));
    private static final BlockIgnoreProcessor LIT = new BlockIgnoreProcessor(List.of(Blocks.SHULKER_BOX));
    public static final ResourceKey<LootTable> BLOCKLEVEL2_LOOT = loot("blocklevel2");
    private static final ResourceKey<LootTable> POST_LOOT = loot("bl2_outpost");

    public static final MapCodec<BlockLevel2Generator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(BlockLevel2Generator::getBiomeSource))
                    .apply(instance, BlockLevel2Generator::new));

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Blockrooms.MODID, "bl2_" + name);
    }

    private static ResourceKey<LootTable> loot(String name) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Blockrooms.MODID, "gameplay/" + name));
    }

    public BlockLevel2Generator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    private enum Tunnel {
        STRAIGHT("corridor_x", EAST | WEST), CORNER("corner", EAST | SOUTH), TEE("tjunction", EAST | SOUTH | WEST),
        CROSS("crossroads", ALL), END("deadend", WEST);

        final int openings;
        final Identifier[] profiles;

        Tunnel(String name, int openings) {
            this.openings = openings;
            this.profiles = new Identifier[]{id(name), id(name + "_service"), id(name + "_vault")};
        }

        static Tunnel shape(int mask) {
            return switch (Integer.bitCount(mask)) {
                case 1 -> END;
                case 2 -> mask == (EAST | WEST) || mask == (NORTH | SOUTH) ? STRAIGHT : CORNER;
                case 3 -> TEE;
                case 4 -> CROSS;
                default -> throw new IllegalArgumentException("No tunnel openings");
            };
        }

        Rotation rotation(int mask, long hash) {
            int start = (int) (hash >>> 16) & 3;
            for (int i = 0; i < 4; i++) {
                int r = (start + i) & 3;
                if (((openings << r | openings >>> (4 - r)) & ALL) == mask) return Rotation.values()[r];
            }
            throw new IllegalArgumentException("Invalid openings for " + this + ": " + mask);
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        long seed = level.getSeed();
        ChunkPos cp = chunk.getPos();
        int x = cp.x(), z = cp.z();
        BlockPos base = cp.getBlockAt(0, FLOOR_Y, 0);
        BlockPos post = outpostAt(seed, x, z);
        int mask = post == null ? openings(seed, x, z) : ALL;
        var settings = new StructurePlaceSettings().setBoundingBox(BoundingBox.fromCorners(base, base.offset(15, 15, 15)));
        Identifier template;
        boolean machine = isHeatMachineChunk(seed, x, z);
        boolean special = post == null && (machine || isSpecialChunk(seed, x, z));
        boolean dark = post == null && !special && darkRegion(seed, x, z);
        if (post != null) {
            template = OUTPOST;
        } else if (special) {
            template = machine ? TPL_HEAT_MACHINE
                    : SPECIAL_TEMPLATES[(int) ((hashChunk(seed, x, z) >>> 8) % SPECIAL_TEMPLATES.length)];
        } else {
            Tunnel tunnel = Tunnel.shape(mask);
            long hash = hashChunk(seed ^ 0x4E205C39L, x, z);
            int roll = Math.floorMod(hash, 10);
            template = tunnel.profiles[roll < 5 ? 0 : roll < 8 ? 1 : 2];
            settings.setRotation(tunnel.rotation(mask, hash)).addProcessor(dark ? DARK : LIT);
        }
        boolean placed = place(level, template, post != null ? post : base, settings);
        if (!placed) {
            fallback(level, base, mask);
        } else {
            if (special) sealUnusedExits(level, base, mask);
            fillLoot(level, chunk, post != null);
        }
        super.applyBiomeDecoration(level, chunk, structureManager);
        if (post == null && isLeverChunk(seed, cp)) placeAnomalousLever(level, cp);
        if (dark && placed) InfestedWall.generate(level, chunk, hashChunk(seed ^ 0x2F15E57L, x, z));
    }

    private static boolean darkRegion(long seed, int x, int z) {
        return hashChunk(seed ^ 0xB12DA4CL, x >> 1, z >> 1) % 3 == 0;
    }

    public static boolean isDarkTunnel(ServerLevel level, BlockPos pos) {
        long seed = level.getSeed();
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        return pos.getY() >= INTERIOR_MIN_Y && pos.getY() <= INTERIOR_MAX_Y && darkRegion(seed, x, z)
                && !isSpecialChunk(seed, x, z) && !isHeatMachineChunk(seed, x, z) && outpostAt(seed, x, z) == null;
    }

    private static boolean place(WorldGenLevel level, Identifier id, BlockPos origin, StructurePlaceSettings settings) {
        StructureTemplate template = level.getServer().getStructureManager().get(id).orElse(null);
        int width = OUTPOST.equals(id) ? 32 : 16;
        if (template != null && template.getSize().getX() == width && template.getSize().getZ() == width
                && template.getSize().getY() > CAP_Y && template.getSize().getY() <= 16) {
            BlockPos zero = template.getZeroPositionWithTransform(origin, Mirror.NONE, settings.getRotation());
            if (template.placeInWorld(level, zero, origin, settings, level.getRandom(), Block.UPDATE_NONE)) return true;
        }
        Blockrooms.LOGGER.warn("BL2: missing or invalid template {} at {}, using connected tunnel", id, origin);
        return false;
    }

    private static void sealUnusedExits(WorldGenLevel level, BlockPos base, int mask) {
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) != 0) continue;
            Direction side = SIDES[i];
            BlockPos start = base.offset(side == Direction.EAST ? 15 : 0, 1, side == Direction.SOUTH ? 15 : 0);
            Direction across = side.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            for (int u = 6; u <= 9; u++) for (int y = 0; y < 3; y++) {
                level.setBlock(start.relative(across, u).above(y), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_NONE);
            }
        }
    }

    private static void fallback(WorldGenLevel level, BlockPos origin, int mask) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            boolean aisle = x >= 6 && x <= 9 || z >= 6 && z <= 9;
            for (int y = 0; y <= CAP_Y; y++) {
                Block b = y == CAP_Y ? Blocks.BEDROCK : !aisle || y == CEILING_Y ? Blocks.STONE_BRICKS
                        : y == FLOOR_Y ? Blocks.SMOOTH_STONE : Blocks.AIR;
                level.setBlock(origin.offset(x, y, z), b.defaultBlockState(), Block.UPDATE_NONE);
            }
        }
        sealUnusedExits(level, origin, mask);
    }

    private static void fillLoot(WorldGenLevel level, ChunkAccess chunk, boolean post) {
        for (BlockPos p : chunk.getBlockEntitiesPos()) {
            if (level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity container
                    && container.getLootTable() == null && container.isEmpty()) {
                container.setLootTable(post && level.getBlockState(p).is(Blocks.CHEST) ? POST_LOOT : BLOCKLEVEL2_LOOT);
                container.setLootTableSeed(level.getSeed() ^ p.asLong());
            }
        }
    }

    private static int openings(long seed, int x, int z) {
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            Direction side = SIDES[i];
            int nx = x + side.getStepX(), nz = z + side.getStepZ();
            if (outpostAt(seed, nx, nz) != null || openEdge(seed, Math.min(x, nx), Math.min(z, nz), side.getAxis() == Direction.Axis.X)) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    private static boolean openEdge(long seed, int x, int z, boolean east) {
        boolean row = z % MAIN_TUNNEL_SPACING == 0;
        boolean column = x % MAIN_TUNNEL_SPACING == 0;
        if (east ? row : column) return true;
        if (originalEdge(seed, x, z, east ? Direction.EAST : Direction.SOUTH)) return true;
        if (row || column || originalEdge(seed, x, z, east ? Direction.SOUTH : Direction.EAST)) return false;
        return east == ((hashChunk(seed, x, z) & 1) == 0);
    }

    private static boolean originalEdge(long seed, int x, int z, Direction dir) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ (dir.get2DDataValue() * 0x165667B19E3779F9L);
        h = (h ^ (h >>> 33)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 32)) & 0xFFFF) / 65536.0 < 0.7;
    }

    private static BlockPos candidate(long seed, int regionX, int regionZ) {
        long hash = hashChunk(seed ^ 0xB2E6B2E6L, regionX, regionZ);
        int x = regionX * POST_REGION + 3 + (int) (hash & 15);
        int z = regionZ * POST_REGION + 3 + (int) (hash >>> 8 & 15);
        return new BlockPos(x * 16, 0, z * 16);
    }

    public static @Nullable BlockPos outpostOrigin(long seed, int regionX, int regionZ) {
        return awayFromMachines(seed, candidate(seed, regionX, regionZ));
    }

    private static @Nullable BlockPos awayFromMachines(long seed, BlockPos base) {
        int x = base.getX() >> 4, z = base.getZ() >> 4;
        for (int dx = -6; dx <= 7; dx++) for (int dz = -6; dz <= 7; dz++) {
            if (isHeatMachineChunk(seed, x + dx, z + dz)) return null;
        }
        return base;
    }

    private static @Nullable BlockPos outpostCandidateAt(long seed, int x, int z) {
        int rx = Math.floorDiv(x, POST_REGION), rz = Math.floorDiv(z, POST_REGION);
        BlockPos base = candidate(seed, rx, rz);
        int dx = x - (base.getX() >> 4), dz = z - (base.getZ() >> 4);
        return dx >= 0 && dx < 2 && dz >= 0 && dz < 2 ? base : null;
    }

    private static @Nullable BlockPos outpostAt(long seed, int x, int z) {
        BlockPos base = outpostCandidateAt(seed, x, z);
        return base == null ? null : awayFromMachines(seed, base);
    }

    public static boolean isVentilatedOutpost(ServerLevel level, BlockPos pos) {
        if (pos.getY() < INTERIOR_MIN_Y || pos.getY() >= POST_VENT_Y) return false;
        ChunkPos cp = ChunkPos.containing(pos);
        return outpostCandidateAt(level.getSeed(), cp.x(), cp.z()) != null
                && level.getBlockState(cp.getBlockAt(7, POST_VENT_Y, 7)).is(Blocks.COPPER_GRATE.waxed().unaffected());
    }

    private static boolean isLeverChunk(long seed, ChunkPos cp) {
        long h = seed ^ (cp.x() * 0x9E3779B97F4A7C15L) ^ (cp.z() * 0xBF58476D1CE4E5B9L) ^ 0x2B5E17L;
        h = (h ^ (h >>> 33)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 29)) & Long.MAX_VALUE) % LEVER_DENOM == 0
                && !isSpecialChunk(seed, cp.x(), cp.z()) && !isHeatMachineChunk(seed, cp.x(), cp.z());
    }

    private static void placeAnomalousLever(WorldGenLevel level, ChunkPos cp) {
        for (int x = 2; x <= 13; x++) {
            for (int z = 2; z <= 13; z++) {
                BlockPos p = cp.getBlockAt(x, LEVER_Y, z);
                if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isAir()
                        || !level.getBlockState(p.below(2)).is(Blocks.SMOOTH_STONE)) continue;
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    BlockPos wall = p.relative(facing.getOpposite());
                    if (!level.getBlockState(wall).is(Blocks.STONE_BRICKS)) continue;
                    level.setBlock(wall, Blocks.LODESTONE.defaultBlockState(), Block.UPDATE_NONE);
                    level.setBlock(p, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                            .setValue(LeverBlock.FACING, facing), Block.UPDATE_NONE);
                    return;
                }
            }
        }
    }

    public static boolean isAnomalousLever(WorldGenLevel level, BlockPos pos) {
        if (pos.getY() != LEVER_Y) return false;
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.LEVER) && state.getValue(LeverBlock.FACE) == AttachFace.WALL
                && isLeverChunk(level.getSeed(), ChunkPos.containing(pos))
                && level.getBlockState(pos.relative(state.getValue(LeverBlock.FACING).getOpposite())).is(Blocks.LODESTONE);
    }

    private static boolean isSpecialChunk(long seed, int x, int z) {
        return hashChunk(seed, x, z) % 12 == 0;
    }

    private static long hashChunk(long seed, int chunkX, int chunkZ) {
        long h = seed ^ (chunkX * 0x9E3779B97F4A7C15L) ^ (chunkZ * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 33)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 29);
    }

    public static boolean isHeatMachineChunk(long seed, int chunkX, int chunkZ) {
        long h = hashChunk(seed, chunkX, chunkZ);
        return (h & Long.MAX_VALUE) % HEAT_MACHINE_DENOM == 0;
    }

    public static BlockPos heatMachineCenter(int chunkX, int chunkZ) {
        return new BlockPos(chunkX * 16 + 8, 0, chunkZ * 16 + 8);
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return 0;
    }
}
