package name.blockrooms.world.generator;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.Blockrooms;
import name.blockrooms.environment.NoclipPoint;
import name.blockrooms.mixin.StructureTemplateMixin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * BlockLevel 3「矿井」——从 1.21.11 移植的分层隧道生成器。
 *
 * <p>每 5 格高度生成一层独立的矿井网络。相邻区块共享边哈希，保证隧道
 * 在区块边界处保持连通；模板、红石线、矿车、竖井和特殊房间均按源版本
 * 的确定性规则放置。</p>
 */
public class BlockLevel3Generator extends SimpleGenerator {

    public static final int LAYER_HEIGHT = 5;
    public static final int TUNNEL_MIN = 5;
    public static final int TUNNEL_MAX = 9;
    public static final int TRAP_MIN_Y = 60;

    private static final Identifier DRIVE_BOX = id("bl3_drive3_box");
    private static final Identifier[] DRIVE_TEMPLATES = {
            id("bl3_drive1"), id("bl3_drive2"), id("bl3_drive2_notramcar"), id("bl3_drive3"),
            DRIVE_BOX, id("bl3_drive4_button"), id("bl3_drive4_button2"),
            id("bl3_drive_dark1"), id("bl3_drive_dark2"), id("bl3_drive_dark2_notramcar")
    };
    private static final Identifier[] ACROSS_TEMPLATES = {
            id("bl3_across_drive1"), id("bl3_across_drive2"), id("bl3_across_drive2_notramcar"),
            id("bl3_across_drive2_notramcar2"), id("bl3_across_drive3_button"),
            id("bl3_across_drive3_button2"), id("bl3_across_drive_dark"), id("bl3_across_drive_dark2")
    };
    private static final Identifier JUNCTION = id("bl3_junction");
    private static final Identifier[] SPECIAL_X = {id("bl3_fake_exit"), id("bl3_music")};
    private static final Identifier SPECIAL_Z = id("bl3_award");
    private static final Identifier TRAP = id("bl3_trap");
    private static final Block[] ORES = {
            Blocks.REDSTONE_ORE, Blocks.REDSTONE_ORE, Blocks.REDSTONE_ORE, Blocks.COAL_ORE,
            Blocks.COAL_ORE, Blocks.LAPIS_ORE, Blocks.IRON_ORE, Blocks.EMERALD_ORE
    };

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Blockrooms.MODID, name);
    }

    public static final MapCodec<BlockLevel3Generator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source").forGetter(BlockLevel3Generator::getBiomeSource)
            ).apply(instance, BlockLevel3Generator::new)
    );

    public BlockLevel3Generator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState,
                                                         StructureManager structureManager, ChunkAccess chunk) {
        // 已有地形的区块不能直接替换区段（例如升级存档或重跑生成阶段）。
        if (chunk.isUpgrading() || chunk.getPersistedStatus().isOrAfter(ChunkStatus.NOISE)) {
            ChunkPos cp = chunk.getPos();
            for (BlockPos pos : BlockPos.betweenClosed(cp.getMinBlockX(), getMinY(), cp.getMinBlockZ(),
                    cp.getMaxBlockX(), getMinY() + getGenDepth() - 1, cp.getMaxBlockZ())) {
                chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_NONE);
            }
            return CompletableFuture.completedFuture(chunk);
        }
        // BL3 的 0..255 恰好是完整的区段。NOISE 阶段保留已生成的群系，
        // 每段独立使用单值调色板，直到挖出第一格矿道时才展开。
        LevelChunkSection[] sections = chunk.getSections();
        Strategy<BlockState> strategy = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
        int first = Math.max(0, chunk.getSectionIndex(getMinY()));
        int end = Math.min(sections.length, chunk.getSectionIndex(getMinY() + getGenDepth()));
        for (int i = first; i < end; i++) {
            var stone = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), strategy);
            sections[i] = new LevelChunkSection(stone, sections[i].getBiomes());
        }
        Heightmap.primeHeightmaps(chunk, ChunkStatus.NOISE.heightmapsAfter());
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        ChunkPos cp = chunk.getPos();
        long seed = level.getSeed();
        // A layer occupies baseY..baseY+4.  The old source expression included
        // baseY=255 and then wrote blocks above the 0..255 build height.
        int maxLayer = (this.getGenDepth() - LAYER_HEIGHT) / LAYER_HEIGHT;
        for (int layer = 0; layer <= maxLayer; layer++) {
            int baseY = layer * LAYER_HEIGHT;
            generateLayer(level, chunk, cp, seed, layer, baseY);
        }
        super.applyBiomeDecoration(level, chunk, structureManager);
    }

    private void generateLayer(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, long seed,
                               int layer, int baseY) {
        boolean east = edgeOpen(seed, cp.x(), cp.z(), layer, Direction.EAST);
        boolean west = edgeOpen(seed, cp.x(), cp.z(), layer, Direction.WEST);
        boolean south = edgeOpen(seed, cp.x(), cp.z(), layer, Direction.SOUTH);
        boolean north = edgeOpen(seed, cp.x(), cp.z(), layer, Direction.NORTH);
        boolean xTunnel = east || west;
        boolean zTunnel = south || north;

        if (xTunnel) {
            for (int x = 0; x < 16; x++) {
                // 交叉处由 Z 轴一次挖好，避免重复开挖并保留原有红石和火把布局。
                if (zTunnel && x >= TUNNEL_MIN && x <= TUNNEL_MAX) continue;
                boolean closed = (x == 0 && !west) || (x == 15 && !east);
                for (int z = TUNNEL_MIN; z <= TUNNEL_MAX; z++) {
                    carveColumn(level, chunk, x, baseY, z, closed);
                }
            }
        }
        if (zTunnel) {
            for (int z = 0; z < 16; z++) {
                boolean closed = (z == 0 && !north) || (z == 15 && !south);
                for (int x = TUNNEL_MIN; x <= TUNNEL_MAX; x++) {
                    carveColumn(level, chunk, x, baseY, z, closed);
                    if (!closed && hash(seed, cp, layer, x * 16 + z, 0x22) % 100 < 35) {
                        setGeneratedBlock(level, cp, x, baseY + 1, z, Blocks.REDSTONE_WIRE.defaultBlockState());
                    }
                }
                if (!closed && z % 4 == 0) {
                    setGeneratedBlock(level, cp, 7, baseY + 3, z, Blocks.TORCH.defaultBlockState());
                }
            }
        }

        placeOres(level, cp, seed, layer, baseY, xTunnel, zTunnel);

        if (hash(seed, cp, layer, 0, 0x33) % 28 == 0 && (xTunnel || zTunnel)) {
            int mx;
            int mz;
            if (xTunnel) {
                mx = 2 + (int) (hash(seed, cp, layer, 1, 0x44) % 12);
                mz = 7;
            } else {
                mx = 7;
                mz = 2 + (int) (hash(seed, cp, layer, 2, 0x44) % 12);
            }
            BlockPos railPos = new BlockPos(cp.getMinBlockX() + mx, baseY + 1, cp.getMinBlockZ() + mz);
            level.setBlock(railPos, Blocks.RAIL.defaultBlockState(), Block.UPDATE_NONE);
            MinecartChest cart = new MinecartChest(EntityTypes.CHEST_MINECART, level.getLevel());
            cart.setPos(railPos.getX() + 0.5, railPos.getY(), railPos.getZ() + 0.5);
            cart.setLootTable(BuiltInLootTables.ABANDONED_MINESHAFT, hash(seed, cp, layer, 0, 0xA1));
            level.addFreshEntity(cart);
        }

        placeLayerTemplates(level, chunk, cp, seed, layer, baseY, xTunnel, zTunnel);
        if (hash(seed, cp, layer, 3, 0x55) % 100 < 30 && (xTunnel || zTunnel)) {
            int sx = 2 + (int) (hash(seed, cp, layer, 4, 0x66) % 12);
            int sz = 7;
            if (!xTunnel) {
                sx = 7;
                sz = 2 + (int) (hash(seed, cp, layer, 5, 0x66) % 12);
            }
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                level.setBlock(new BlockPos(cp.getMinBlockX() + sx, y, cp.getMinBlockZ() + sz),
                        Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_NONE);
            }
            for (int y = baseY + 1; y <= baseY + 4; y++) {
                level.setBlock(new BlockPos(cp.getMinBlockX() + sx, y, cp.getMinBlockZ() + sz - 1),
                        Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.SOUTH),
                        Block.UPDATE_NONE);
            }
        }

        // 只替换开放通道末端的石墙，避开模板、矿石和竖井，并确保出口前能站人。
        if ((east || south) && hash(seed, cp, layer, 0, 0xA2) % 24 == 0) {
            BlockPos exit = cp.getBlockAt(east ? 13 : TUNNEL_MIN - 1, baseY + 2, east ? TUNNEL_MIN - 1 : 13);
            BlockPos front = exit.relative(east ? Direction.SOUTH : Direction.EAST);
            if (chunk.getBlockState(exit).is(Blocks.STONE) && chunk.getBlockState(front).isAir()
                    && chunk.getBlockState(front.below()).isAir() && chunk.getBlockState(front.below(2)).is(Blocks.STONE)) {
                level.setBlock(exit, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_NONE);
                NoclipPoint.generate(chunk, exit.below());
            }
        }
    }

    private static void carveColumn(WorldGenLevel level, ChunkAccess chunk, int x, int baseY, int z, boolean closed) {
        BlockState target = (closed ? Blocks.STONE : Blocks.CAVE_AIR).defaultBlockState();
        // 上方仍有实心顶板时，挖石头不会改变任何高度图。只在光照初始化前走这条路径。
        boolean underRoof = !closed && !chunk.isUpgrading()
                && chunk.getPersistedStatus().isBefore(ChunkStatus.INITIALIZE_LIGHT)
                && chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) > baseY + 3;
        for (int y = baseY + 1; y <= baseY + 3; y++) {
            if (chunk.isOutsideBuildHeight(y)) continue;
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            BlockState old = section.getBlockState(x, y & 15, z);
            if (old == target) continue;
            if (underRoof && old.is(Blocks.STONE)) {
                section.setBlockState(x, y & 15, z, target);
            } else {
                // 跨层模板仍需清理方块实体和 POI。
                setGeneratedBlock(level, chunk.getPos(), x, y, z, target);
            }
        }
    }

    private static void placeOres(WorldGenLevel level, ChunkPos cp, long seed, int layer, int baseY,
                                  boolean xTunnel, boolean zTunnel) {
        for (int x = 0; x < 16; x++) {
            boolean zWall = zTunnel && (x == TUNNEL_MIN - 1 || x == TUNNEL_MAX + 1);
            for (int z = 0; z < 16; z++) {
                boolean xWall = xTunnel && (z == TUNNEL_MIN - 1 || z == TUNNEL_MAX + 1);
                if (!xWall && !zWall) continue;
                if (hash(seed, cp, layer, x * 16 + z, 0x77) % 100 >= 10) continue;
                int y = 1 + (int) (hash(seed, cp, layer, x * 16 + z, 0x88) % 3);
                Block ore = ORES[(int) (hash(seed, cp, layer, x * 16 + z, 0x99) % ORES.length)];
                setGeneratedBlock(level, cp, x, baseY + y, z, ore.defaultBlockState());
            }
        }
    }

    /**
     * Decoration can overlap the six-block music template and the taller trap
     * template across adjacent five-block layers.  Go through WorldGenRegion
     * instead of ChunkAccess so replacing a template block also removes its
     * pending block-entity NBT.
     */
    private static void setGeneratedBlock(WorldGenLevel level, ChunkPos chunkPos, int localX, int y, int localZ,
                                          BlockState state) {
        level.setBlock(new BlockPos(chunkPos.getMinBlockX() + localX, y,
                chunkPos.getMinBlockZ() + localZ), state, Block.UPDATE_NONE);
    }

    private void placeLayerTemplates(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, long seed,
                                     int layer, int baseY, boolean xTunnel, boolean zTunnel) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        StructureTemplateManager manager = level.getLevel().getServer().getStructureManager();

        if (xTunnel && zTunnel && hash(seed, cp, layer, 2, 0xAA) % 3 == 0) {
            placeTemplateSafe(manager, level, chunk, JUNCTION, new BlockPos(minX + TUNNEL_MIN, baseY, minZ + TUNNEL_MIN));
        }
        if (xTunnel && hash(seed, cp, layer, 3, 0xBB) % 100 < 40) {
            Identifier tpl = DRIVE_TEMPLATES[(int) (hash(seed, cp, layer, 4, 0xCC) % DRIVE_TEMPLATES.length)];
            placeTemplateSafe(manager, level, chunk, tpl, new BlockPos(minX, baseY, minZ + TUNNEL_MIN));
        }
        if (zTunnel && hash(seed, cp, layer, 5, 0xDD) % 100 < 40) {
            Identifier tpl = ACROSS_TEMPLATES[(int) (hash(seed, cp, layer, 6, 0xEE) % ACROSS_TEMPLATES.length)];
            placeTemplateSafe(manager, level, chunk, tpl, new BlockPos(minX + TUNNEL_MIN, baseY, minZ));
        }
        if (hash(seed, cp, layer, 7, 0x11) % 30 == 0) {
            int pick = (int) (hash(seed, cp, layer, 8, 0x22) % 4);
            if (pick == 0 && xTunnel) {
                placeTemplateSafe(manager, level, chunk, SPECIAL_X[0], new BlockPos(minX, baseY, minZ + TUNNEL_MIN));
            } else if (pick == 1 && zTunnel) {
                placeTemplateSafe(manager, level, chunk, SPECIAL_Z, new BlockPos(minX + TUNNEL_MIN, baseY, minZ + 3));
            } else if (pick == 2 && xTunnel) {
                placeTemplateSafe(manager, level, chunk, SPECIAL_X[1], new BlockPos(minX + 3, baseY, minZ + TUNNEL_MIN));
            } else if (pick == 3 && baseY >= TRAP_MIN_Y) {
                placeTemplateSafe(manager, level, chunk, TRAP, new BlockPos(minX + 4, baseY, minZ + TUNNEL_MIN));
            }
        }
    }

    private static void placeTemplateSafe(StructureTemplateManager manager, WorldGenLevel level, ChunkAccess chunk,
                                          Identifier id, BlockPos origin) {
        StructureTemplate template = manager.get(id).orElse(null);
        if (template == null) {
            Blockrooms.LOGGER.warn("BL3-TPL: template {} missing", id);
            return;
        }
        if (origin.getY() < level.getMinY()
                || origin.getY() + template.getSize().getY() - 1 > level.getMaxY()) {
            Blockrooms.LOGGER.debug("BL3-TPL: skipping {} at {} because it exceeds build height", id, origin);
            return;
        }
        if (level instanceof WorldGenRegion region && placeDryTunnel(region, chunk, template, origin)) return;
        StructurePlaceSettings settings = new StructurePlaceSettings();
        if (!template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_NONE)) return;
        Block reward = id.equals(DRIVE_BOX) ? Blocks.CHEST : id.equals(SPECIAL_Z) ? Blocks.BARREL : null;
        if (reward == null) return;
        for (var info : template.filterBlocks(origin, settings, reward)) {
            if (chunk.getPos().contains(info.pos()) && level.getBlockEntity(info.pos()) instanceof RandomizableContainer container
                    && container.getLootTable() == null && container.isEmpty()) {
                // 保留原版放置模板时写入的 LootTableSeed。
                container.setLootTable(BuiltInLootTables.ABANDONED_MINESHAFT);
            }
        }
    }

    /**
     * 普通矿道没有旋转、处理器或 NBT。先完整检查模板，再开始写入，
     * 让特殊房间以及数据包替换的复杂模板始终可以回退到原版放置流程。
     */
    private static boolean placeDryTunnel(WorldGenRegion level, ChunkAccess chunk, StructureTemplate template, BlockPos origin) {
        Vec3i size = template.getSize();
        int dx = size.getX(), dy = size.getY(), dz = size.getZ();
        if (chunk.isUpgrading() || dy != LAYER_HEIGHT || dx <= 0 || dz <= 0
                || dx > 16 - (origin.getX() & 15) || dz > 16 - (origin.getZ() & 15)) {
            return false;
        }
        for (int i = chunk.getSectionIndex(origin.getY()); i <= chunk.getSectionIndex(origin.getY() + dy - 1); i++) {
            if (chunk.getSection(i).hasFluid()) return false;
        }
        if (!(template instanceof StructureTemplateMixin access)
                || access.getPalettes().size() != 1 || !access.getEntityInfoList().isEmpty()) return false;
        List<StructureTemplate.StructureBlockInfo> blocks = access.getPalettes().getFirst().blocks();
        if (blocks.size() != dx * dy * dz) return false;
        var shape = new BitSetDiscreteVoxelShape(dx, dy, dz);
        for (var info : blocks) {
            BlockPos p = info.pos();
            if (info.nbt() != null || info.state().hasBlockEntity() || !info.state().getFluidState().isEmpty()
                    || !isTunnelBlock(info.state())) return false;
            if (p.getX() < 0 || p.getX() >= dx || p.getY() < 0 || p.getY() >= dy
                    || p.getZ() < 0 || p.getZ() >= dz || shape.isFull(p.getX(), p.getY(), p.getZ())) return false;
            shape.fill(p.getX(), p.getY(), p.getZ());
        }

        // 仍由 WorldGenRegion 清理被覆盖的方块实体，并保留模板边界的双向形状更新。
        var pos = new BlockPos.MutableBlockPos();
        for (var info : blocks) {
            pos.setWithOffset(origin, info.pos());
            if (chunk.getBlockState(pos) != info.state()) level.setBlock(pos, info.state(), Block.UPDATE_NONE);
        }
        StructureTemplate.updateShapeAtEdge(level, Block.UPDATE_NONE, shape, origin);
        for (var info : blocks) {
            // 石头和空气的 updateShape 恒为自身；栅栏、铁轨、红石等仍按原顺序计算。
            if (info.state().is(Blocks.STONE) || info.state().is(Blocks.AIR)) continue;
            pos.setWithOffset(origin, info.pos());
            BlockState state = chunk.getBlockState(pos);
            BlockState updated = Block.updateFromNeighbourShapes(state, level, pos);
            if (updated != state) level.setBlock(pos, updated, Block.UPDATE_NONE | Block.UPDATE_KNOWN_SHAPE);
        }
        return true;
    }

    private static boolean isTunnelBlock(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.AIR) || state.is(Blocks.OAK_PLANKS)
                || state.is(Blocks.OAK_FENCE) || state.is(Blocks.DARK_OAK_FENCE) || state.is(Blocks.RAIL)
                || state.is(Blocks.REDSTONE_WIRE) || state.is(Blocks.STONE_BUTTON)
                || state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH);
    }

    private static boolean edgeOpen(long seed, int chunkX, int chunkZ, int layer, Direction dir) {
        int ex = chunkX;
        int ez = chunkZ;
        if (dir == Direction.WEST) {
            ex = chunkX - 1;
            dir = Direction.EAST;
        } else if (dir == Direction.NORTH) {
            ez = chunkZ - 1;
            dir = Direction.SOUTH;
        }
        long h = seed ^ (ex * 0x9E3779B97F4A7C15L) ^ (ez * 0xC2B2AE3D27D4EB4FL)
                ^ (layer * 0x165667B19E3779F9L) ^ (dir.get2DDataValue() * 0x94D049BB133111EBL);
        h = (h ^ (h >>> 33)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 32)) & 0xFFFF) / 65536.0 < 0.65;
    }

    private static long hash(long seed, ChunkPos cp, int layer, int a, long salt) {
        long h = seed ^ (cp.x() * 0x9E3779B97F4A7C15L) ^ (cp.z() * 0xBF58476D1CE4E5B9L)
                ^ (layer * 0x165667B19E3779F9L) ^ (a * 0x94D049BB133111EBL) ^ salt;
        h = (h ^ (h >>> 33)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return (h ^ (h >>> 32)) & Long.MAX_VALUE;
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk) {
    }

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structureManager, RandomState random,
                             ChunkAccess chunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return 0;
    }
}
