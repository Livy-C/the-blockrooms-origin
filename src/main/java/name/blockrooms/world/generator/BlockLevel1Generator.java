package name.blockrooms.world.generator;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.Blockrooms;
import name.blockrooms.block.ModBlocks;
import name.blockrooms.event.level.BlockLevel1LightHandler;
import name.blockrooms.mixin.StructureTemplateMixin;
import name.blockrooms.world.structure.BlockLevel1BetaBasePiece;
import name.blockrooms.world.structure.BlockLevel1BetaBaseStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.Palette;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureEntityInfo;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class BlockLevel1Generator extends SimpleGenerator {
    public static final MapCodec<BlockLevel1Generator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source").forGetter(BlockLevel1Generator::getBiomeSource)
            ).apply(instance, BlockLevel1Generator::new)
    );

    public static final ResourceKey<LootTable> BL1_LOOT_COMMON = ResourceKey.create(
            Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Blockrooms.MODID, "gameplay/blocklevel1_common"));
    public static final ResourceKey<LootTable> BL1_LOOT_RARE = ResourceKey.create(
            Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Blockrooms.MODID, "gameplay/blocklevel1_rare"));

    public static final int FLOOR_HEIGHT = 7;
    public static final int TPL_HEIGHT = 7;
    public static final int TPL_HEIGHT_48 = 8;
    public static final int FLOORS = 256 / FLOOR_HEIGHT;
    public static final int FLOORS_48 = 256 / TPL_HEIGHT_48;

    public static final int REGION_SIZE = 24;
    public static final int REGION_DENOM_48 = 4096;
    public static final int REGION_DENOM_32 = 64;

    private static final int EXIT_GRID = 8;
    private static final int EXIT_SPAN = EXIT_GRID - 2;
    private static final int LEGACY_EXIT_DENOM = 2048;
    private static final int CORRIDOR_WIDTH = 6;
    private static final int CORRIDOR_Z = (16 - CORRIDOR_WIDTH) / 2;
    public static final double LOBBY_CHANCE = 0.70;
    public static final double VAULT_CHANCE = 0.80;
    public static final int GALLERY_DENOM = 9;

    public static final int SHAFT_GRID = 4;
    public static final int FLOORS_PER_SHAFT = 3;
    public static final int SHAFT_SEG_HEIGHT = FLOORS_PER_SHAFT * FLOOR_HEIGHT;

    private static final Identifier TPL_LOBBY_PILLAR = id("bl1_quartz_lobby_pillar");
    private static final Identifier TPL_LOBBY_FOUNTAIN = id("bl1_quartz_lobby_fountain");
    private static final Identifier TPL_LOBBY_LIBRARY = id("bl1_quartz_lobby_library");
    private static final Identifier TPL_PLANT_ROOM = id("bl1_plant_room");
    private static final Identifier TPL_LOBBY_PILLAR_32 = id("bl1_quartz_lobby_pillar_32");
    private static final Identifier TPL_LOBBY_ARMOR_STAND_32 = id("bl1_quartz_lobby_armor_stand_32");
    private static final Identifier TPL_LOBBY_EMPTY_32 = id("bl1_quartz_lobby_empty_32");
    private static final Identifier TPL_CORRIDOR_SPRUCE = id("bl1_quartz_corridor_spruce");
    private static final Identifier TPL_CORRIDOR_IRON = id("bl1_quartz_corridor_iron");
    private static final Identifier TPL_GALLERY = id("bl1_calcite_gallery");
    private static final Identifier TPL_CAMP = id("bl1_abandoned_camp");
    private static final Identifier TPL_UNMANNED = id("bl1_unmanned_quartz_base");
    private static final Identifier TPL_ELEVATOR = id("bl1_elevator_room");
    private static final Identifier TPL_EXIT = id("bl1_concrete_corridor");
    private static final Identifier TPL_SANDSTONE = id("bl1_sandstone_room");
    private static final Identifier TPL_EXHIBIT = id("bl1_quartz_exhibition_hall");

    private static final Identifier[] LOBBY_16 = {TPL_LOBBY_PILLAR, TPL_LOBBY_FOUNTAIN, TPL_LOBBY_LIBRARY, TPL_PLANT_ROOM};
    private static final Identifier[] LOBBY_32 = {TPL_LOBBY_PILLAR_32, TPL_LOBBY_ARMOR_STAND_32, TPL_LOBBY_EMPTY_32};
    private static final Identifier[] CORRIDOR = {TPL_CORRIDOR_SPRUCE, TPL_CORRIDOR_IRON};
    private static final Identifier[] VAULT = {TPL_CAMP, TPL_UNMANNED};

    public enum RoomType { LOBBY, VAULT, CORRIDOR, GALLERY, EXIT, SANDSTONE }

    public enum RegionType { R16, R32, R48 }

    public BlockLevel1Generator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Blockrooms.MODID, path);
    }

    private static boolean isRareTemplate(Identifier tpl) {
        return tpl.equals(TPL_GALLERY) || tpl.equals(TPL_PLANT_ROOM)
                || tpl.equals(TPL_LOBBY_FOUNTAIN) || tpl.equals(TPL_LOBBY_LIBRARY)
                || tpl.equals(TPL_LOBBY_PILLAR_32) || tpl.equals(TPL_LOBBY_ARMOR_STAND_32)
                || tpl.equals(TPL_LOBBY_EMPTY_32) || tpl.equals(TPL_EXHIBIT);
    }

    private static long hash(long seed, int a, int b, long salt) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xBF58476D1CE4E5B9L) ^ salt;
        h = (h ^ (h >>> 33)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return (h ^ (h >>> 32)) & Long.MAX_VALUE;
    }

    private static long hash3(long seed, int a, int b, int c, long salt) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xBF58476D1CE4E5B9L) ^ (c * 0x165667B19E3779F9L) ^ salt;
        h = (h ^ (h >>> 33)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return (h ^ (h >>> 32)) & Long.MAX_VALUE;
    }

    public static RegionType regionType(long seed, int regionX, int regionZ) {
        long h = hash(seed, regionX, regionZ, 0x1B1L);
        if (h % REGION_DENOM_48 == 0) return RegionType.R48;
        if (h % REGION_DENOM_32 == 0) return RegionType.R32;
        return RegionType.R16;
    }

    private static @Nullable RoomType exitType(long seed, int floor, int chunkX, int chunkZ) {
        int x = Math.floorMod(chunkX, EXIT_GRID) - 1;
        int z = Math.floorMod(chunkZ, EXIT_GRID) - 1;
        if (x < 0 || z < 0 || x >= EXIT_SPAN || z >= EXIT_SPAN) return null;
        long layout = hash3(seed, floor, Math.floorDiv(chunkX, EXIT_GRID), Math.floorDiv(chunkZ, EXIT_GRID), 0x1B2L);
        int corridorX = (int) (layout % EXIT_SPAN);
        int corridorZ = (int) ((layout >>> 16) % EXIT_SPAN);
        if (x == corridorX && z == corridorZ) return RoomType.EXIT;
        if ((layout >>> 62) != 0 && x == (corridorX + EXIT_SPAN / 2) % EXIT_SPAN
                && z == (layout >>> 32) % EXIT_SPAN) return RoomType.SANDSTONE;
        return null;
    }

    public static RoomType roomType(long seed, int floor, int chunkX, int chunkZ) {
        RoomType exit = exitType(seed, floor, chunkX, chunkZ);
        if (exit != null) return exit;
        long h = hash3(seed, floor, chunkX, chunkZ, 0x1B4L);
        double r = (h & 0xFFFF) / 65536.0;
        if (r < LOBBY_CHANCE) return RoomType.LOBBY;
        if (r < VAULT_CHANCE) return RoomType.VAULT;
        if (isGallery(seed, floor, chunkX, chunkZ)
                && isGallery(seed, floor, chunkX + 1, chunkZ)) {
            return RoomType.GALLERY;
        }
        return RoomType.CORRIDOR;
    }

    private static boolean isGallery(long seed, int floor, int chunkX, int chunkZ) {
        return hash3(seed, floor, chunkX, chunkZ, 0x1B5L) % GALLERY_DENOM == 0;
    }

    private static Identifier pickTemplate(long seed, RoomType type, int floor, int chunkX, int chunkZ) {
        return switch (type) {
            case LOBBY -> {
                long h = hash3(seed, floor, chunkX, chunkZ, 0x1B6L);
                int r = (int) (h % 16);
                if (r < 13) yield TPL_LOBBY_PILLAR;
                yield LOBBY_16[1 + (r - 13)];
            }
            case VAULT -> VAULT[(int) (hash3(seed, floor, chunkX, chunkZ, 0x1B7L) % VAULT.length)];
            case CORRIDOR -> CORRIDOR[(int) (hash3(seed, floor, chunkX, chunkZ, 0x1B8L) % CORRIDOR.length)];
            case GALLERY -> TPL_GALLERY;
            case EXIT -> TPL_EXIT;
            case SANDSTONE -> TPL_SANDSTONE;
        };
    }

    public static @Nullable BlockPos shaftCenter(long seed, int segment, int chunkX, int chunkZ) {
        int gx = Math.floorDiv(chunkX, SHAFT_GRID);
        int gz = Math.floorDiv(chunkZ, SHAFT_GRID);
        long base = hash3(seed, gx, gz, segment, 0x1B9L);
        int count = SHAFT_GRID * SHAFT_GRID;
        for (int attempt = 0; attempt < count * 2; attempt++) {
            long h = base + attempt * 0x9E3779B97F4A7C15L;
            int cx = gx * SHAFT_GRID + (attempt < count ? (int) ((h >>> 16) % SHAFT_GRID) : (attempt - count) % SHAFT_GRID);
            int cz = gz * SHAFT_GRID + (attempt < count ? (int) ((h >>> 32) % SHAFT_GRID) : (attempt - count) / SHAFT_GRID);
            boolean usable = true;
            for (int f = 0; f < FLOORS_PER_SHAFT; f++) {
                int fl = segment * FLOORS_PER_SHAFT + f;
                if (fl >= FLOORS) break;
                RoomType t = roomType(seed, fl, cx, cz);
                if (t != RoomType.LOBBY
                        || !pickTemplate(seed, t, fl, cx, cz).equals(TPL_LOBBY_PILLAR)) {
                    usable = false;
                    break;
                }
            }
            if (usable) return new BlockPos(cx, 0, cz);
        }
        return null;
    }

    private static Rotation pickRotation(long seed, int floor, int chunkX, int chunkZ,
                                         RoomType type, boolean naturalX) {
        if (exitType(seed, floor, chunkX - 1, chunkZ) != null
                || exitType(seed, floor, chunkX + 1, chunkZ) == RoomType.SANDSTONE) {
            return naturalX ? Rotation.NONE : Rotation.CLOCKWISE_90;
        }
        if (exitType(seed, floor, chunkX, chunkZ - 1) != null
                || exitType(seed, floor, chunkX, chunkZ + 1) != null) {
            return naturalX ? Rotation.CLOCKWISE_90 : Rotation.NONE;
        }
        if (type != RoomType.LOBBY && chainOnAxis(seed, floor, chunkX, chunkZ, type, naturalX)) {
            return Rotation.NONE;
        }
        int scoreX = axisScore(seed, floor, chunkX, chunkZ, true);
        int scoreZ = axisScore(seed, floor, chunkX, chunkZ, false);
        if (scoreX > scoreZ) return naturalX ? Rotation.NONE : Rotation.CLOCKWISE_90;
        if (scoreZ > scoreX) return naturalX ? Rotation.CLOCKWISE_90 : Rotation.NONE;
        return Rotation.NONE;
    }

    private static boolean chainOnAxis(long seed, int floor, int chunkX, int chunkZ,
                                       RoomType type, boolean xAxis) {
        for (int sign = -1; sign <= 1; sign += 2) {
            int nx = chunkX + (xAxis ? sign : 0);
            int nz = chunkZ + (xAxis ? 0 : sign);
            if (roomType(seed, floor, nx, nz) == type) return true;
        }
        return false;
    }

    private static int axisScore(long seed, int floor, int chunkX, int chunkZ, boolean xAxis) {
        int score = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            int nx = chunkX + (xAxis ? sign : 0);
            int nz = chunkZ + (xAxis ? 0 : sign);
            RoomType t = roomType(seed, floor, nx, nz);
            switch (t) {
                case LOBBY -> {
                    if (!pickTemplate(seed, t, floor, nx, nz).equals(TPL_PLANT_ROOM)) {
                        score += 2;
                    } else if (xAxis) {
                        score += 2;
                    }
                }
                case VAULT -> {
                    if (pickTemplate(seed, t, floor, nx, nz).equals(TPL_UNMANNED)) {
                        score += 2;
                    } else if (!xAxis) {
                        score += 2;
                    }
                }
                case CORRIDOR, GALLERY -> {
                    if (xAxis) score += 2;
                }
                default -> { }
            }
        }
        return score;
    }

    private static void fillGallerySide(WorldGenLevel level, BlockPos origin, int baseY, boolean xAxis,
                                        @Nullable BoundingBox baseBox) {
        BlockState calcite = Blocks.CALCITE.defaultBlockState();
        int base = (xAxis ? origin.getX() : origin.getZ()) - 5;
        for (int strip = 0; strip < 16; strip++) {
            for (int d = 0; d < 16; d++) {
                for (int y = strip >= 5 && strip < 11 ? 6 : 0; y < FLOOR_HEIGHT; y++) {
                    BlockPos p = xAxis
                            ? new BlockPos(base + strip, baseY + y, origin.getZ() + d)
                            : new BlockPos(origin.getX() + d, baseY + y, base + strip);
                    if (baseBox != null && baseBox.isInside(p)) continue;
                    level.setBlock(p, calcite, Block.UPDATE_NONE);
                }
            }
        }
    }

    private static final int BASE_RANGE = 128 * 16;
    private static final long BASE_SEED_XOR = 0x7F3C9E21A4B5D6E7L;

    public static BlockPos betaBaseCenter(long seed) {
        var random = net.minecraft.util.RandomSource.create(seed ^ BASE_SEED_XOR);
        int x = random.nextInt(BASE_RANGE * 2) - BASE_RANGE;
        int z = random.nextInt(BASE_RANGE * 2) - BASE_RANGE;
        return new BlockPos(x, 1, z);
    }

    public static BoundingBox betaBaseBox(long seed) {
        BlockPos center = betaBaseCenter(seed);
        return BlockLevel1BetaBasePiece.bounds(center);
    }

    private StructureTemplate loadTemplate(WorldGenLevel level, Identifier tpl) {
        try {
            StructureTemplate t = level.getServer().getStructureManager().get(tpl).orElse(null);
            if (t == null) {
                Blockrooms.LOGGER.warn("BL1-TPL: template {} NOT FOUND", tpl);
            }
            return t;
        } catch (Exception e) {
            Blockrooms.LOGGER.error("BL1-TPL: failed to load template {}: {}", tpl, e.toString());
            return null;
        }
    }

    private void placeTemplateLocal(WorldGenLevel level, ChunkAccess chunk, Identifier tplId,
                                    BlockPos origin, Rotation rotation, @Nullable BoundingBox baseBox) {
        StructureTemplate tpl = loadTemplate(level, tplId);
        if (tpl == null) return;
        StructureTemplateMixin access = (StructureTemplateMixin) (Object) tpl;
        List<Palette> palettes = access.getPalettes();
        if (palettes.isEmpty()) return;

        ChunkPos cp = chunk.getPos();
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        BlockPos zero = tpl.getZeroPositionWithTransform(origin, Mirror.NONE, rotation);
        List<StructureBlockInfo> infos = palettes.getFirst().blocks();
        int endY = tplId.equals(TPL_ELEVATOR) ? origin.getY() + SHAFT_SEG_HEIGHT : getGenDepth();
        int placed = 0;
        for (StructureBlockInfo info : infos) {
            BlockPos p = StructureTemplate.calculateRelativePosition(settings, info.pos()).offset(zero);
            if (p.getX() >> 4 != cp.x() || p.getZ() >> 4 != cp.z()) continue;
            if (p.getY() < 0 || p.getY() >= endY) continue;
            if (baseBox != null && baseBox.isInside(p)) continue;
            BlockState state = BlockLevel1LightHandler.initialLightState(info.state().rotate(rotation));
            level.setBlock(p, state, Block.UPDATE_NONE);
            placed++;
            if (info.nbt() != null && state.getBlock() instanceof EntityBlock eb) {
                BlockEntity be = level.getBlockEntity(p);
                if (be == null) {
                    be = eb.newBlockEntity(p, state);
                    if (be != null) {
                        chunk.setBlockEntity(be);
                    }
                }
                if (be != null) {
                    be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING,
                            level.getLevel().registryAccess(), info.nbt()));
                    if (be instanceof RandomizableContainerBlockEntity container
                            && info.nbt().getListOrEmpty("Items").isEmpty()) {
                        container.setLootTable(isRareTemplate(tplId) ? BL1_LOOT_RARE : BL1_LOOT_COMMON);
                        container.setLootTableSeed(level.getSeed() ^ p.asLong());
                    }
                }
            }
        }
        Blockrooms.LOGGER.debug("BL1-TPL: {} origin={} zero={} rot={} infos={} placed={}",
                tplId, origin, zero, rotation, infos.size(), placed);

        for (StructureEntityInfo e : access.getEntityInfoList()) {
            Vec3 world = StructureTemplate.transform(e.pos, settings.getMirror(), settings.getRotation(),
                            settings.getRotationPivot())
                    .add(zero.getX(), zero.getY(), zero.getZ());
            int ex = Mth.floor(world.x) >> 4;
            int ez = Mth.floor(world.z) >> 4;
            if (ex != cp.x() || ez != cp.z()) continue;
            if (world.y < 0 || world.y >= endY) continue;
            if (baseBox != null && baseBox.isInside(BlockPos.containing(world))) continue;
            CompoundTag entityNbt = e.nbt.copy();
            entityNbt.remove("UUID");
            ListTag posTag = new ListTag();
            posTag.add(DoubleTag.valueOf(world.x));
            posTag.add(DoubleTag.valueOf(world.y));
            posTag.add(DoubleTag.valueOf(world.z));
            entityNbt.put("Pos", posTag);
            if (entityNbt.contains("block_pos")) {
                BlockPos attached = StructureTemplate.transform(e.blockPos, settings.getMirror(),
                        settings.getRotation(), settings.getRotationPivot()).offset(zero);
                BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, attached).result()
                        .ifPresent(tag -> entityNbt.put("block_pos", tag));
            }
            EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, level.getLevel().registryAccess(), entityNbt),
                            level.getLevel(), new EntitySpawnRequest(EntitySpawnReason.STRUCTURE, false))
                    .ifPresent(entity -> {
                        float yRot = entity.rotate(settings.getRotation());
                        yRot += entity.mirror(settings.getMirror()) - entity.getYRot();
                        entity.snapTo(world.x, world.y, world.z, yRot, entity.getXRot());
                        entity.setYBodyRot(yRot);
                        entity.setYHeadRot(yRot);
                        level.addFreshEntity(entity);
                    });
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        ChunkPos cp = chunk.getPos();
        long seed = level.getSeed();
        RegionType region = regionType(seed, Math.floorDiv(cp.x(), REGION_SIZE), Math.floorDiv(cp.z(), REGION_SIZE));
        boolean hasBase = structureManager.shouldGenerateStructures()
                && !structureManager.startsForStructure(cp, s -> s instanceof BlockLevel1BetaBaseStructure).isEmpty();
        BoundingBox baseBox = hasBase ? betaBaseBox(seed) : null;
        Blockrooms.LOGGER.debug("BL1-GEN: chunk {},{} region={}", cp.x(), cp.z(), region);
        switch (region) {
            case R48 -> placeRegion48(level, chunk, cp, baseBox);
            case R32 -> placeRegion32(level, chunk, cp, seed, baseBox);
            case R16 -> placeRegion16(level, chunk, cp, seed, baseBox);
        }
        super.applyBiomeDecoration(level, chunk, structureManager);
    }

    private void placeRegion16(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, long seed, @Nullable BoundingBox baseBox) {
        for (int floor = 0; floor < FLOORS; floor++) {
            int baseY = floor * FLOOR_HEIGHT;
            try {
                RoomType type = roomType(seed, floor, cp.x(), cp.z());
                if ((type == RoomType.EXIT || type == RoomType.SANDSTONE) && baseBox != null && baseY <= baseBox.maxY()) {
                    placeTemplateLocal(level, chunk, TPL_LOBBY_PILLAR, cp.getBlockAt(0, baseY, 0), Rotation.NONE, baseBox);
                    continue;
                }
                if (type == RoomType.EXIT) {
                    placeExitRoom(level, chunk, cp, baseY);
                    continue;
                }
                Identifier tpl = pickTemplate(seed, type, floor, cp.x(), cp.z());
                Rotation rotation = isTwoWay(type, tpl)
                        ? pickRotation(seed, floor, cp.x(), cp.z(), type, !tpl.equals(TPL_CAMP)) : Rotation.NONE;
                BlockPos origin = new BlockPos(cp.getMinBlockX(), baseY, cp.getMinBlockZ());
                if (tpl.equals(TPL_GALLERY)) {
                    origin = rotation == Rotation.NONE ? origin.offset(0, 0, 5) : origin.offset(5, 0, 0);
                    fillGallerySide(level, origin, baseY, rotation == Rotation.CLOCKWISE_90, baseBox);
                }
                placeTemplateLocal(level, chunk, tpl, origin, rotation, baseBox);
            } catch (Exception e) {
                Blockrooms.LOGGER.error("BL1-GEN: chunk {},{} floor {} EXCEPTION: {}", cp.x(), cp.z(), floor, e.toString());
                for (StackTraceElement el : e.getStackTrace()) {
                    if (el.getClassName().startsWith("name.blockrooms")) {
                        Blockrooms.LOGGER.error("  at {}", el);
                    }
                }
            }
        }
        int segments = (FLOORS + FLOORS_PER_SHAFT - 1) / FLOORS_PER_SHAFT;
        for (int segment = 0; segment < segments; segment++) {
            BlockPos center = shaftCenter(seed, segment, cp.x(), cp.z());
            if (center != null && center.getX() == cp.x() && center.getZ() == cp.z()) {
                int segY = segment * SHAFT_SEG_HEIGHT;
                if (baseBox != null && segY <= baseBox.maxY()
                        && baseBox.intersects(cp.getMinBlockX() + 3, cp.getMinBlockZ() + 3,
                        cp.getMinBlockX() + 11, cp.getMinBlockZ() + 11)) continue;
                placeTemplateLocal(level, chunk, TPL_ELEVATOR,
                        new BlockPos(cp.getMinBlockX() + 3, segY, cp.getMinBlockZ() + 3), Rotation.NONE, baseBox);
            }
        }
        sealTop(level, cp, FLOORS * FLOOR_HEIGHT);
    }

    private static boolean isTwoWay(RoomType type, Identifier tpl) {
        return type == RoomType.CORRIDOR || type == RoomType.GALLERY || tpl.equals(TPL_CAMP) || tpl.equals(TPL_PLANT_ROOM);
    }

    private static void connectSmallRooms(WorldGenLevel level, ChunkPos cp, long seed, @Nullable BoundingBox baseBox) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int x = cp.x() + side.getStepX();
            int z = cp.z() + side.getStepZ();
            if (regionType(seed, Math.floorDiv(x, REGION_SIZE), Math.floorDiv(z, REGION_SIZE)) != RegionType.R16) continue;
            boolean alongX = side.getAxis() == Direction.Axis.X;
            for (int floor = 0; floor < FLOORS; floor++) {
                RoomType type = roomType(seed, floor, x, z);
                Identifier tpl = pickTemplate(seed, type, floor, x, z);
                if (type == RoomType.EXIT && side == Direction.EAST) continue;
                if (isTwoWay(type, tpl)) {
                    boolean naturalX = !tpl.equals(TPL_CAMP);
                    Rotation rot = pickRotation(seed, floor, x, z, type, naturalX);
                    if ((naturalX == (rot == Rotation.NONE)) != alongX) continue;
                }
                for (int d = 7; d <= 8; d++) {
                    int dx = alongX ? (side == Direction.EAST ? 15 : 0) : d;
                    int dz = alongX ? d : (side == Direction.SOUTH ? 15 : 0);
                    for (int y = 1; y <= 3; y++) {
                        BlockPos p = new BlockPos(cp.getMinBlockX() + dx, floor * FLOOR_HEIGHT + y, cp.getMinBlockZ() + dz);
                        if ((baseBox == null || !baseBox.isInside(p)) && level.getBlockState(p).is(Blocks.QUARTZ_BRICKS)) {
                            level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_NONE);
                        }
                    }
                }
            }
        }
    }

    private void placeRegion32(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, long seed, @Nullable BoundingBox baseBox) {
        int gx = Math.floorDiv(cp.x(), 2);
        int gz = Math.floorDiv(cp.z(), 2);
        BlockPos groupOrigin = new BlockPos(gx * 32, 0, gz * 32);
        for (int floor = 0; floor < FLOORS; floor++) {
            int baseY = floor * FLOOR_HEIGHT;
            Identifier tpl = LOBBY_32[(int) (hash3(seed, gx, gz, floor, 0x1BBL) % LOBBY_32.length)];
            placeTemplateLocal(level, chunk, tpl, groupOrigin.offset(0, baseY, 0), Rotation.NONE, baseBox);
        }
        connectSmallRooms(level, cp, seed, baseBox);
        sealTop(level, cp, FLOORS * FLOOR_HEIGHT);
    }

    private void placeRegion48(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, @Nullable BoundingBox baseBox) {
        int gx = Math.floorDiv(cp.x(), 3);
        int gz = Math.floorDiv(cp.z(), 3);
        BlockPos groupOrigin = new BlockPos(gx * 48, 0, gz * 48);
        for (int floor = 0; floor < FLOORS_48; floor++) {
            int baseY = floor * TPL_HEIGHT_48;
            placeTemplateLocal(level, chunk, TPL_EXHIBIT, groupOrigin.offset(0, baseY, 0), Rotation.NONE, baseBox);
        }
        sealTop(level, cp, FLOORS_48 * TPL_HEIGHT_48);
    }

    private void placeExitRoom(WorldGenLevel level, ChunkAccess chunk, ChunkPos cp, int baseY) {
        int top = baseY + TPL_HEIGHT - 1;
        BlockState lamp = BlockLevel1LightHandler.initialLightState(ModBlocks.DETECTOR_REDSTONE_LAMP_BLOCK.get()
                .defaultBlockState().setValue(RedstoneLampBlock.LIT, true));
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                level.setBlock(cp.getBlockAt(x, baseY, z), Blocks.QUARTZ_BLOCK.defaultBlockState(), Block.UPDATE_NONE);
                boolean light = (x == 8 || x == 12) && (z == 7 || z == 8);
                level.setBlock(cp.getBlockAt(x, top, z), light ? lamp : Blocks.QUARTZ_BLOCK.defaultBlockState(), Block.UPDATE_NONE);
                boolean wall = x <= CORRIDOR_WIDTH || x == 15 || z == 0 || z == 15;
                boolean entrance = (x == 15 && (z == 7 || z == 8))
                        || ((z == 0 || z == 15) && (x == 7 || x == 8));
                for (int y = 1; y < TPL_HEIGHT - 1; y++) {
                    level.setBlock(cp.getBlockAt(x, baseY + y, z),
                            wall && !(entrance && y <= 3) ? Blocks.QUARTZ_BRICKS.defaultBlockState() : Blocks.CAVE_AIR.defaultBlockState(),
                            Block.UPDATE_NONE);
                }
            }
        }
        placeTemplateLocal(level, chunk, TPL_EXIT, cp.getBlockAt(1, baseY, CORRIDOR_Z), Rotation.NONE, null);
    }

    public static @Nullable RoomType walkInExit(ServerLevel level, BlockPos pos) {
        int floor = Math.floorDiv(pos.getY(), FLOOR_HEIGHT);
        int y = pos.getY() - floor * FLOOR_HEIGHT;
        if (floor < 0 || floor >= FLOORS || y < 1 || y > 3) return null;
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        if (x < 4 || x > 11 || z < 4 || z > 11) return null;
        ChunkPos cp = ChunkPos.containing(pos);
        int baseY = floor * FLOOR_HEIGHT;
        if (exitType(level.getSeed(), floor, cp.x(), cp.z()) == RoomType.SANDSTONE
                && level.getBlockState(cp.getBlockAt(7, baseY + 6, 7)).is(Blocks.OCHRE_FROGLIGHT)
                && level.getBlockState(cp.getBlockAt(7, baseY, 7)).is(Blocks.SMOOTH_SANDSTONE)) {
            return RoomType.SANDSTONE;
        }
        if (x == 5 && z >= 6 && z <= 8 && hash(level.getSeed(), cp.x(), cp.z(), 0x1B2L) % LEGACY_EXIT_DENOM == 0
                && level.getBlockState(cp.getBlockAt(5, baseY, 6)).is(Blocks.CONCRETE.white())
                && level.getBlockState(cp.getBlockAt(5, baseY, 8)).is(Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY))
                && level.getBlockState(cp.getBlockAt(0, baseY + 1, 6)).is(ModBlocks.TELEPORTER_BLOCK)) {
            return RoomType.EXIT;
        }
        return null;
    }

    private static void sealTop(WorldGenLevel level, ChunkPos cp, int y) {
        if (y >= 256) return;
        BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
        for (int yy = y; yy < 256; yy++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    level.setBlock(new BlockPos(cp.getMinBlockX() + x, yy, cp.getMinBlockZ() + z), bedrock, Block.UPDATE_NONE);
                }
            }
        }
    }

    @Override
    public void buildSurface(WorldGenRegion worldGenRegion, StructureManager structureManager, RandomState randomState, ChunkAccess chunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return 0;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(net.minecraft.world.level.levelgen.blending.Blender blender,
                                                        RandomState random, StructureManager structureManager, ChunkAccess chunk) {
        return CompletableFuture.completedFuture(chunk);
    }
}
