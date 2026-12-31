package name.blockrooms.event.level;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

@EventBusSubscriber
public class BlockLevel1LightHandler {
    private static final int CHUNKS_PER_TICK = 8;
    private static final Map<ChunkPos, List<BlockPos>> DETECTORS = new HashMap<>();
    private static final LinkedHashSet<ChunkPos> PENDING = new LinkedHashSet<>();
    private static final Set<ChunkPos> WAITING_FOR_NEIGHBORS = new HashSet<>();
    private static boolean wasDay;

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        LevelChunk chunk = event.getChunk();
        if (!(chunk.getLevel() instanceof ServerLevel level) || level.dimension() != ModLevels.BLOCKLEVEL_1) {
            return;
        }
        // Load fires before FULL. Read the chunk itself, but defer world access until after the level tick.
        ChunkPos pos = chunk.getPos();
        List<BlockPos> found = new ArrayList<>();
        chunk.findBlocks(BlockLevel1LightHandler::isDetector, (p, state) -> found.add(p.immutable()));
        DETECTORS.put(pos, found);
        if (!found.isEmpty()) PENDING.add(pos);
        if (!WAITING_FOR_NEIGHBORS.isEmpty()) {
            for (int x = pos.x() - 1; x <= pos.x() + 1; x++) {
                for (int z = pos.z() - 1; z <= pos.z() + 1; z++) {
                    ChunkPos neighbor = new ChunkPos(x, z);
                    if (WAITING_FOR_NEIGHBORS.remove(neighbor)) PENDING.add(neighbor);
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
        List<BlockPos> positions = DETECTORS.get(chunk);
        if (positions == null) return; // The chunk's initial scan will pick it up.
        if (!oldState.is(block) && !positions.contains(pos)) positions.add(pos.immutable());
        PENDING.add(chunk);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DETECTORS.clear();
        PENDING.clear();
        WAITING_FOR_NEIGHBORS.clear();
        wasDay = false;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != ModLevels.BLOCKLEVEL_1) return;
        boolean day = level.isBrightOutside();
        if (wasDay != day) {
            wasDay = day;
            WAITING_FOR_NEIGHBORS.clear();
            DETECTORS.forEach((pos, lights) -> {
                if (lights.isEmpty()) return;
                if (level.areEntitiesActuallyLoadedAndTicking(pos)) PENDING.addFirst(pos);
                else PENDING.add(pos);
            });
            // A player should see the change locally even with a large view distance.
            for (var player : level.players()) {
                ChunkPos pos = player.chunkPosition();
                if (DETECTORS.containsKey(pos)) PENDING.addFirst(pos);
            }
        }
        int count = Math.min(PENDING.size(), CHUNKS_PER_TICK);
        for (int i = 0; i < count; i++) {
            ChunkPos pos = PENDING.removeFirst();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null) {
                PENDING.add(pos); // Not yet FULL; unload removes it if the ticket expires.
                continue;
            }
            applyDayState(level, chunk, day);
        }
    }

    private static void applyDayState(ServerLevel level, LevelChunk chunk, boolean day) {
        var it = DETECTORS.get(chunk.getPos()).iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            BlockState state = chunk.getBlockState(pos);
            if (!isDetector(state)) {
                it.remove();
                continue;
            }
            boolean lit = day;
            if (!day && state.is(ModBlocks.DETECTOR_REDSTONE_LAMP_BLOCK)) {
                // Redstone can read through a conductor. Never generate a neighboring chunk for a lamp.
                if (!canReadSignal(level, pos)) {
                    WAITING_FOR_NEIGHBORS.add(chunk.getPos());
                    continue;
                }
                lit = level.hasNeighborSignal(pos);
            }
            if (state.getValue(LIT) != lit) {
                // Only LIT changes. Notify clients and the light engine without re-queuing onPlace.
                level.setBlock(pos, state.setValue(LIT, lit),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE);
            }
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
