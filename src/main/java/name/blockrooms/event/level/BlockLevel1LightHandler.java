package name.blockrooms.event.level;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import name.blockrooms.block.ModBlocks;
import name.blockrooms.util.ModLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

@EventBusSubscriber
public class BlockLevel1LightHandler {
    // Checks cost server time. Actual changes also trigger synchronous client relighting and
    // section rebuilds, even for floors nobody can see. Bound those separately from cheap checks.
    private static final int CHECKS_PER_TICK = 1536;
    private static final int CHANGES_PER_TICK = 96;
    private static final int SECTIONS_PER_TICK = 6;
    private static final long BUDGET_NS = 2_500_000L;
    private static final int VIEW_RADIUS_CHUNKS = 5;
    private static final int VIEW_HEIGHT_BLOCKS = 8;
    private static final Map<ChunkPos, ChunkLights> DETECTORS = new HashMap<>();
    private static final LinkedHashSet<ChunkPos> PENDING = new LinkedHashSet<>();
    private static final Map<ChunkPos, BitSet> WAITING_FOR_NEIGHBORS = new HashMap<>();
    private static volatile boolean wasDay = true;

    // Worldgen workers can seed the initial light pass without reading the live level or redstone.
    // Chunk load still reconciles powered lamps and any clock change during generation.
    public static BlockState initialLightState(BlockState state) {
        return !wasDay && isDetector(state) ? state.setValue(LIT, false) : state;
    }

    // Y-major local coordinates make a band of floors a contiguous range, even at negative X/Z.
    private static final class ChunkLights {
        // Keep the permanent index sparse; only the work queue needs fast range queries and deduplication.
        final IntArrayList detectors = new IntArrayList();
        final BitSet pending;
        boolean refreshAll;

        ChunkLights(LevelChunk chunk) {
            pending = new BitSet(chunk.getHeight() << 8);
            chunk.findBlocks(BlockLevel1LightHandler::isDetector, (pos, state) -> {
                int i = index(pos, chunk.getMinY());
                detectors.add(i);
                // A clock change queues everything next tick. Otherwise only fix mismatches and check night power.
                if (state.getValue(LIT) != wasDay || (!wasDay && state.is(ModBlocks.DETECTOR_REDSTONE_LAMP_BLOCK))) {
                    pending.set(i);
                }
            });
        }

        static int index(BlockPos pos, int minY) {
            return ((pos.getY() - minY) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        LevelChunk chunk = event.getChunk();
        if (!(chunk.getLevel() instanceof ServerLevel level) || level.dimension() != ModLevels.BLOCKLEVEL_1) {
            return;
        }
        // Load fires before FULL. Read the chunk itself, but defer world access until after the level tick.
        ChunkPos pos = chunk.getPos();
        ChunkLights lights = new ChunkLights(chunk);
        DETECTORS.put(pos, lights);
        if (!lights.pending.isEmpty()) PENDING.add(pos);
        if (!WAITING_FOR_NEIGHBORS.isEmpty()) {
            for (int x = pos.x() - 1; x <= pos.x() + 1; x++) {
                for (int z = pos.z() - 1; z <= pos.z() + 1; z++) {
                    ChunkPos neighbor = new ChunkPos(x, z);
                    BitSet waiting = WAITING_FOR_NEIGHBORS.remove(neighbor);
                    if (waiting != null) {
                        DETECTORS.get(neighbor).pending.or(waiting);
                        PENDING.add(neighbor);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        LevelChunk chunk = event.getChunk();
        if (chunk.getLevel() instanceof ServerLevel level && level.dimension() == ModLevels.BLOCKLEVEL_1) {
            DETECTORS.remove(chunk.getPos());
            PENDING.remove(chunk.getPos());
            WAITING_FOR_NEIGHBORS.remove(chunk.getPos());
        }
    }

    // Called from onPlace so commands and pistons are covered as well as players.
    public static void onDetectorPlaced(Level level, BlockPos pos, Block block, BlockState oldState) {
        if (level.isClientSide()) return;
        if (level.dimension() != ModLevels.BLOCKLEVEL_1) {
            if (!oldState.is(block)) level.scheduleTick(pos, block, 1);
            return;
        }
        ChunkPos chunk = ChunkPos.containing(pos);
        ChunkLights lights = DETECTORS.get(chunk);
        if (lights == null) return; // The chunk's initial scan will pick it up.
        int index = ChunkLights.index(pos, level.getMinY());
        if (!lights.detectors.contains(index)) lights.detectors.add(index);
        lights.pending.set(index);
        PENDING.add(chunk);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DETECTORS.clear();
        PENDING.clear();
        WAITING_FOR_NEIGHBORS.clear();
        wasDay = true;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != ModLevels.BLOCKLEVEL_1) return;
        boolean day = level.isBrightOutside();
        if (wasDay == day && PENDING.isEmpty()) return;
        Batch batch = new Batch(level, day);
        if (wasDay != day) {
            wasDay = day;
            WAITING_FOR_NEIGHBORS.clear();
            // Mark only. Copy each chunk's index when it is actually visited, not all at once at dusk.
            DETECTORS.forEach((pos, lights) -> {
                if (lights.detectors.isEmpty()) return;
                lights.refreshAll = true;
                if (level.areEntitiesActuallyLoadedAndTicking(pos)) PENDING.addFirst(pos);
                else PENDING.add(pos);
            });
        }
        batch.run();
    }

    // One batch per active tick. Queued positions never carry a stale day/night value.
    private static final class Batch {
        private final ServerLevel level;
        private final boolean day;
        private final long start = System.nanoTime();
        private int remaining = CHECKS_PER_TICK;
        private int changesLeft = CHANGES_PER_TICK;
        private int sectionsLeft = SECTIONS_PER_TICK;

        Batch(ServerLevel level, boolean day) {
            this.level = level;
            this.day = day;
        }

        void run() {
            // Rotate the first player each tick so a moving player cannot monopolize the budget.
            var players = level.players();
            int first = players.isEmpty() ? 0 : Math.floorMod(level.getGameTime(), players.size());
            for (int radius = 0; radius <= VIEW_RADIUS_CHUNKS; radius++) {
                for (int i = 0; i < players.size(); i++) {
                    var player = players.get((first + i) % players.size());
                    visitRing(player.chunkPosition(), player.getBlockY() - level.getMinY(), radius);
                    if (remaining == 0) return;
                }
            }
            // Resume partial chunks first. A chunk not yet FULL gets at most one background attempt.
            int count = PENDING.size();
            for (int i = 0; i < count && remaining > 0; i++) {
                ChunkPos pos = PENDING.removeFirst();
                ChunkLights lights = DETECTORS.get(pos);
                apply(pos, lights, 0, level.getHeight() << 8);
                if (lights.pending.isEmpty()) continue;
                if (remaining == 0) PENDING.addFirst(pos);
                else PENDING.add(pos);
            }
        }

        private void visitRing(ChunkPos center, int y, int radius) {
            if (y < -VIEW_HEIGHT_BLOCKS || y >= level.getHeight() + VIEW_HEIGHT_BLOCKS) return;
            int from = Math.max(0, y - VIEW_HEIGHT_BLOCKS) << 8;
            int to = Math.min(level.getHeight(), y + VIEW_HEIGHT_BLOCKS + 1) << 8;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    ChunkPos pos = new ChunkPos(center.x() + dx, center.z() + dz);
                    if (!PENDING.contains(pos)) continue;
                    ChunkLights lights = DETECTORS.get(pos);
                    apply(pos, lights, from, to);
                    if (lights.pending.isEmpty()) PENDING.remove(pos);
                    if (remaining == 0) return;
                }
            }
        }

        private void apply(ChunkPos pos, ChunkLights lights, int from, int to) {
            if (lights.refreshAll) {
                for (int i = 0; i < lights.detectors.size(); i++) {
                    lights.pending.set(lights.detectors.getInt(i));
                }
                lights.refreshAll = false;
            }
            int first = lights.pending.nextSetBit(from);
            if (first < 0 || first >= to) return;
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null) return;
            int changedSection = -1;
            for (int i = first; i >= 0 && i < to; i = lights.pending.nextSetBit(i + 1)) {
                // The bitset is Y-major: finish the current section before yielding. Leave
                // the first bit of the next section queued for the next tick.
                int section = i >>> 12;
                if (section != changedSection && sectionsLeft == 0) {
                    remaining = 0;
                    return;
                }
                lights.pending.clear(i);
                if (updateLight(chunk, lights, i)) {
                    if (section != changedSection) {
                        changedSection = section;
                        sectionsLeft--;
                    }
                    changesLeft--;
                }
                if (--remaining == 0 || changesLeft == 0) {
                    remaining = 0;
                    return;
                }
                // Sample the clock in small batches, always allowing forward progress on busy ticks.
                if (remaining % 64 == 0 && System.nanoTime() - start >= BUDGET_NS) {
                    remaining = 0;
                    return;
                }
            }
        }

        private boolean updateLight(LevelChunk chunk, ChunkLights lights, int i) {
            ChunkPos chunkPos = chunk.getPos();
            BlockPos pos = chunkPos.getBlockAt(i & 15, level.getMinY() + (i >> 8), (i >> 4) & 15);
            BlockState state = chunk.getBlockState(pos);
            if (!isDetector(state)) {
                lights.detectors.rem(i);
                return false;
            }
            boolean lit = day;
            if (!day && state.is(ModBlocks.DETECTOR_REDSTONE_LAMP_BLOCK)) {
                // Redstone can read through a conductor. Never generate a neighboring chunk for a lamp.
                if (!canReadSignal(level, pos)) {
                    WAITING_FOR_NEIGHBORS.computeIfAbsent(chunkPos, key -> new BitSet()).set(i);
                    return false;
                }
                lit = level.hasNeighborSignal(pos);
            }
            if (state.getValue(LIT) == lit) return false;
            // Only LIT changes. Notify clients and the light engine without re-queuing onPlace.
            return level.setBlock(pos, state.setValue(LIT, lit),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE);
        }
    }

    private static boolean canReadSignal(ServerLevel level, BlockPos pos) {
        int minX = (pos.getX() - 2) >> 4, maxX = (pos.getX() + 2) >> 4;
        int minZ = (pos.getZ() - 2) >> 4, maxZ = (pos.getZ() + 2) >> 4;
        if (minX == maxX && minZ == maxZ) return true;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    private static boolean isDetector(BlockState state) {
        return state.is(ModBlocks.DETECTOR_TORCH) || state.is(ModBlocks.DETECTOR_WALL_TORCH)
                || state.is(ModBlocks.DETECTOR_REDSTONE_LAMP_BLOCK);
    }
}
