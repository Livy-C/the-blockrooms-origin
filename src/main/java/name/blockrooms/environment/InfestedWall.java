package name.blockrooms.environment;

import name.blockrooms.Blockrooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.function.Supplier;

public final class InfestedWall {
    public static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Blockrooms.MODID);
    private static final Supplier<AttachmentType<InfestedWall>> WALL = TYPES.register("bl2_infested_wall", () ->
            AttachmentType.builder(() -> new InfestedWall(BlockPos.ZERO))
                    .serialize(BlockPos.CODEC.xmap(InfestedWall::new, wall -> wall.pos).fieldOf("pos")).build());
    private static final int WARNING_TICKS = 15;
    private final BlockPos pos;
    private long readyAt = -1;
    private long retryAfter;

    private InfestedWall(BlockPos pos) {
        this.pos = pos.immutable();
    }

    public static void generate(WorldGenLevel level, ChunkAccess chunk, long hash) {
        if (hash % 5 != 0) return;
        int start = Math.floorMod(hash >>> 8, 100);
        for (int i = 0; i < 100; i++) {
            int cell = (start + i * 23) % 100;
            BlockPos feet = chunk.getPos().getBlockAt(3 + cell % 10, 1, 3 + cell / 10);
            if (!clear(chunk, feet)) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!clear(chunk, feet.relative(side.getOpposite()))) continue;
                BlockPos wall = feet.relative(side);
                if (chunk.getBlockState(wall.above()).is(Blocks.STONE_BRICKS)) wall = wall.above();
                if (!chunk.getBlockState(wall).is(Blocks.STONE_BRICKS)) continue;
                if (level.setBlock(wall, Blocks.INFESTED_STONE_BRICKS.defaultBlockState(), Block.UPDATE_NONE)) {
                    chunk.setData(WALL, new InfestedWall(wall));
                    return;
                }
            }
        }
    }

    private static boolean clear(ChunkAccess chunk, BlockPos p) {
        return chunk.getBlockState(p).isAir() && chunk.getBlockState(p.above()).isAir()
                && chunk.getBlockState(p.below()).isSolidRender();
    }

    public static void approach(ServerPlayer player) {
        ServerLevel level = player.level();
        LevelChunk chunk = level.getChunkAt(player.blockPosition());
        InfestedWall wall = chunk.getExistingDataOrNull(WALL);
        if (wall == null) return;
        if (!chunk.getBlockState(wall.pos).is(Blocks.INFESTED_STONE_BRICKS)) {
            chunk.removeData(WALL);
            return;
        }
        long now = level.getGameTime();
        if (now < wall.retryAfter || !wall.pos.closerToCenterThan(player.getEyePosition(), 4.0)) return;
        var hit = level.clip(new ClipContext(player.getEyePosition(), Vec3.atBottomCenterOf(wall.pos).add(0, 0.25, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(wall.pos)
                || hit.getDirection().getAxis().isVertical()) return;
        BlockPos entry = wall.pos.relative(hit.getDirection()).atY(1);
        if (!clear(chunk, entry) || level.getBrightness(LightLayer.BLOCK, entry) > 0) return;
        if (wall.readyAt < 0 || now > wall.readyAt + 10) {
            level.playSound(null, wall.pos, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 0.5F, 0.8F);
            wall.readyAt = now + WARNING_TICKS;
        } else if (now >= wall.readyAt) {
            wall.readyAt = -1;
            wall.retryAfter = now + 60;
            wall.release(player, chunk, entry);
        }
    }

    private void release(ServerPlayer player, LevelChunk chunk, BlockPos entry) {
        ServerLevel level = player.level();
        int count = 2 + level.getRandom().nextInt(3);
        var queue = new ArrayList<BlockPos>();
        var zombies = new ArrayList<Zombie>(count);
        queue.add(entry);
        for (int i = 0; i < queue.size() && zombies.size() < count; i++) {
            BlockPos p = queue.get(i);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = p.relative(side);
                if (entry.distManhattan(next) <= 3 && chunk.getPos().contains(next) && !queue.contains(next)
                        && clear(chunk, next) && level.getBrightness(LightLayer.BLOCK, next) == 0) queue.add(next);
            }
            Vec3 at = Vec3.atBottomCenterOf(p);
            var box = EntityTypes.ZOMBIE.getDimensions().makeBoundingBox(at);
            if (player.distanceToSqr(at) < 2.25 || level.hasNearbyAlivePlayer(at.x, at.y, at.z, 1.5) || !level.noCollision(box)
                    || !level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()) continue;
            Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.TRIGGERED);
            if (zombie == null) continue;
            zombie.snapTo(at, level.getRandom().nextFloat() * 360, 0);
            EventHooks.finalizeMobSpawn(zombie, level, level.getCurrentDifficultyAt(p), EntitySpawnReason.TRIGGERED,
                    new Zombie.ZombieGroupData(false, false));
            if (level.addFreshEntity(zombie)) zombies.add(zombie);
        }
        if (zombies.size() < 2 || !level.getBlockState(pos).is(Blocks.INFESTED_STONE_BRICKS)
                || !level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL)) {
            zombies.forEach(Zombie::discard);
            return;
        }
        chunk.removeData(WALL);
        level.playSound(null, pos, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
        for (Zombie zombie : zombies) zombie.setTarget(player);
    }
}
