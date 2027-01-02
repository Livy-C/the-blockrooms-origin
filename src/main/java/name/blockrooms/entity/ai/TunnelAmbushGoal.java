package name.blockrooms.entity.ai;

import name.blockrooms.util.ModLevels;
import name.blockrooms.world.generator.BlockLevel2Generator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

import java.util.EnumSet;

@EventBusSubscriber
public final class TunnelAmbushGoal extends Goal {
    private static final String WAITING = "blockrooms.bl2_waiting";
    private final Mob mob;
    private long nextCheck;

    private TunnelAmbushGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.allOf(Flag.class));
    }

    @SubscribeEvent
    public static void onSpawn(FinalizeSpawnEvent event) {
        if (event.getSpawnType() != EntitySpawnReason.NATURAL || !(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(ModLevels.BLOCKLEVEL_2)) return;
        Mob mob = event.getEntity();
        if (canLurk(mob) && concealed(level, mob.blockPosition())) {
            mob.addTag(WAITING);
        }
    }

    private static boolean canLurk(Mob mob) {
        return mob.is(EntityTypes.ZOMBIE) || mob.is(EntityTypes.WITHER_SKELETON);
    }

    private static boolean waiting(Mob mob) {
        return mob.entityTags().contains(WAITING) && mob.getSpawnType() == EntitySpawnReason.NATURAL && canLurk(mob);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ModLevels.BLOCKLEVEL_2)
                || !(event.getEntity() instanceof Mob mob) || !waiting(mob)) return;
        var goal = new TunnelAmbushGoal(mob);
        mob.targetSelector.addGoal(0, goal);
        mob.goalSelector.addGoal(0, goal);
    }

    private static boolean concealed(ServerLevel level, BlockPos feet) {
        if (!BlockLevel2Generator.isDarkTunnel(level, feet) || level.getBrightness(LightLayer.BLOCK, feet) != 0) return false;
        boolean x = false, z = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = feet.relative(side);
            if (!level.isLoaded(wall)) continue;
            var state = level.getBlockState(wall.above());
            if (state.is(Blocks.IRON_BLOCK) || level.getBlockState(wall).is(Blocks.IRON_BLOCK)) return true;
            if (state.isSolidRender()) {
                if (side.getAxis() == Direction.Axis.X) x = true;
                else z = true;
            }
        }
        return x && z;
    }

    @Override
    public boolean canUse() {
        if (!mob.entityTags().contains(WAITING)) return false;
        if (!(mob.level() instanceof ServerLevel level) || !level.dimension().equals(ModLevels.BLOCKLEVEL_2)
                || mob.hurtTime > 0 || mob.isOnFire() || mob.isPassenger() || mob.isInLiquid() || mob.hasCustomName()) {
            mob.removeTag(WAITING);
            return false;
        }
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + 10;
            if (!concealed(level, mob.blockPosition())) {
                mob.removeTag(WAITING);
                return false;
            }
        }
        return true;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        mob.ambientSoundTime = -20;
    }

    public static void alert(ServerPlayer player, boolean opening) {
        ServerLevel level = player.level();
        int range = opening ? 12 : 4;
        var nearby = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(range),
                m -> waiting(m) && m.isAlive() && !m.isNoAi() && m.distanceToSqr(player) <= range * range);
        for (Mob mob : nearby) {
            if (!mob.canAttack(player) || !concealed(level, mob.blockPosition())) continue;
            if (!opening && !mob.hasLineOfSight(player)) continue;
            var path = mob.getNavigation().createPath(player.blockPosition(), 1, range + 4);
            if (path == null || !path.canReach() || path.getNodeCount() > range + 4) continue;
            mob.setTarget(player);
            if (mob.getTarget() != player) continue;
            mob.removeTag(WAITING);
            mob.playAmbientSound();
            mob.getNavigation().moveTo(path, 1.2);
        }
    }
}
