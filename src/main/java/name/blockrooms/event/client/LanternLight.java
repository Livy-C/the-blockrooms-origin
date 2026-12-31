package name.blockrooms.event.client;

import it.unimi.dsi.fastutil.longs.LongConsumer;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

final class LanternLight {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int BRIGHTNESS = 10;

    private LanternLight() {}

    static Map<BlockPos, Integer> propagate(BlockAndLightGetter level, BlockPos source, boolean ambientOcclusion) {
        Map<BlockPos, Integer> lights = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        lights.put(source, BRIGHTNESS);
        queue.add(source);
        int minimum = ambientOcclusion ? 0 : 1;
        // Breadth-first order reaches each position at its brightest possible level first.
        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            int next = lights.get(pos) - 1;
            BlockState state = level.getBlockState(pos);
            for (Direction dir : DIRECTIONS) {
                BlockPos neighbor = pos.relative(dir);
                if (lights.containsKey(neighbor)) continue;
                if (Shapes.faceShapeOccludes(shape(level, state, pos, dir),
                        shape(level, level.getBlockState(neighbor), neighbor, dir.getOpposite()))) continue;
                lights.put(neighbor, next);
                if (next > minimum) queue.addLast(neighbor);
            }
        }
        return lights;
    }

    private static VoxelShape shape(BlockAndLightGetter level, BlockState state, BlockPos pos, Direction dir) {
        if (!state.isSolid() || (!state.canOcclude() && state.getLightEmission(level, pos) < 15)) return Shapes.empty();
        return state.getFaceOcclusionShape(dir);
    }

    static LongSet affectedSections(Map<BlockPos, Integer> previous, Map<BlockPos, Integer> current) {
        // Include the old footprint when the player moves or puts the lantern away, and faces across section edges.
        LongSet sections = new LongOpenHashSet();
        LongConsumer add = sections::add;
        for (BlockPos pos : previous.keySet()) SectionPos.aroundAndAtBlockPos(pos, add);
        for (BlockPos pos : current.keySet()) SectionPos.aroundAndAtBlockPos(pos, add);
        return sections;
    }
}
