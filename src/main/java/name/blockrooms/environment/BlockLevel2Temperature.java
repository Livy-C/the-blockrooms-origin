package name.blockrooms.environment;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import name.blockrooms.item.HeatInsulationArmor;
import name.blockrooms.item.TemperatureSensorItem;
import name.blockrooms.world.generator.BlockLevel2Generator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;


public final class BlockLevel2Temperature {
    public static final float BASE_TEMPERATURE = 37.0F;
    public static final float DAMAGE_THRESHOLD = 40.0F;
    public static final float ENCLOSED_BONUS = 8.0F;
    public static final float MACHINE_RADIUS = 400.0F;
    public static final float MACHINE_EDGE_OVERHEAT = 4.0F;
    public static final float MACHINE_PEAK_OVERHEAT = 11.0F;
    public static final float DAMAGE_PER_HIT = 1.0F;
    public static final float PROTECTION_PER_PIECE = 0.25F;
    public static final int MAX_INTERVAL = 60;
    public static final int MIN_INTERVAL = 10;

    // Only generator positions are stable. Never cache distances, nearby blocks or level references.
    private static final int SEARCH_RADIUS = (int) Math.ceil(MACHINE_RADIUS / 16.0);
    private static final LoadingCache<MachineSearch, List<BlockPos>> MACHINES = CacheBuilder.newBuilder()
            .maximumSize(512)
            .build(CacheLoader.from(MachineSearch::findCenters));

    private record MachineSearch(long seed, int chunkX, int chunkZ) {
        List<BlockPos> findCenters() {
            List<BlockPos> centers = new ArrayList<>();
            for (int x = chunkX - SEARCH_RADIUS; x <= chunkX + SEARCH_RADIUS; x++) {
                for (int z = chunkZ - SEARCH_RADIUS; z <= chunkZ + SEARCH_RADIUS; z++) {
                    if (BlockLevel2Generator.isHeatMachineChunk(seed, x, z)) {
                        centers.add(BlockLevel2Generator.heatMachineCenter(x, z));
                    }
                }
            }
            return List.copyOf(centers);
        }
    }

    public static final Predicate<ServerPlayer> CAN_BE_HURT = player ->
            !player.isCreative() && !player.isSpectator() && !player.isDeadOrDying() && !player.isInvulnerable();
    public static final Predicate<ServerPlayer> IS_OVERHEATED = player ->
            temperatureAt(player.level(), player.blockPosition()) > DAMAGE_THRESHOLD;
    public static final Consumer<ServerPlayer> APPLY_HEAT_DAMAGE = player -> {
        int worn = HeatInsulationArmor.wornCount(player);
        float multiplier = Math.max(0.0F, 1.0F - PROTECTION_PER_PIECE * worn);
        var sl = player.level();
        if (multiplier <= 0.0F) {
            return;
        }
        player.hurtServer(sl, player.damageSources().onFire(), DAMAGE_PER_HIT * multiplier);
        Vec3 eye = player.getEyePosition();
        sl.sendParticles(new DustParticleOptions(0xFFFF5533, 1.0F),
                eye.x, eye.y, eye.z, 6, 0.25, 0.25, 0.25, 0.0);
    };

    public static float temperatureAt(Level level, BlockPos pos) {
        float t = BASE_TEMPERATURE + machineHeat(level, pos);
        if (isEnclosed(level, pos)) {
            t += ENCLOSED_BONUS;
        }
        return t;
    }

    private static float machineHeat(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return 0.0F;
        var search = new MachineSearch(server.getSeed(), pos.getX() >> 4, pos.getZ() >> 4);
        double distance = MACHINE_RADIUS;
        for (BlockPos center : MACHINES.getUnchecked(search)) {
            distance = Math.min(distance, Math.hypot(pos.getX() - center.getX(), pos.getZ() - center.getZ()));
        }
        if (distance >= MACHINE_RADIUS) return 0.0F;
        return MACHINE_EDGE_OVERHEAT + (MACHINE_PEAK_OVERHEAT - MACHINE_EDGE_OVERHEAT) * (float) (1.0 - distance / MACHINE_RADIUS);
    }

    public static boolean isEnclosed(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int blocked = 0;
        if (directionBlocked(level, cursor.set(pos), 1, 0)) blocked++;
        if (directionBlocked(level, cursor.set(pos), -1, 0)) blocked++;
        if (blocked == 0) return false;
        if (directionBlocked(level, cursor.set(pos), 0, 1)) blocked++;
        return blocked == 3 || (blocked == 2 && directionBlocked(level, cursor.set(pos), 0, -1));
    }

    private static boolean directionBlocked(Level level, BlockPos.MutableBlockPos cursor, int dx, int dz) {
        for (int i = 0; i < 3; i++) {
            if (!level.getBlockState(cursor.move(dx, 0, dz)).isAir()) {
                return true;
            }
        }
        return false;
    }

    public static int damageInterval(float temperature) {
        if (temperature <= DAMAGE_THRESHOLD) {
            return Integer.MAX_VALUE;
        }
        int interval = MAX_INTERVAL - Math.round((temperature - DAMAGE_THRESHOLD) * 5.0F);
        return Math.clamp(interval, MIN_INTERVAL, MAX_INTERVAL);
    }

    public static void onPlayerTick(ServerPlayer player) {
        boolean canBeHurt = CAN_BE_HURT.test(player);
        boolean syncSensor = TemperatureSensorItem.shouldSync(player);
        if (!canBeHurt && !syncSensor) return;

        float temperature = temperatureAt(player.level(), player.blockPosition());
        if (syncSensor) TemperatureSensorItem.sendReading(player, temperature);
        if (canBeHurt && temperature > DAMAGE_THRESHOLD && player.tickCount % damageInterval(temperature) == 0) {
            APPLY_HEAT_DAMAGE.accept(player);
        }
    }

    private BlockLevel2Temperature() {
    }
}
