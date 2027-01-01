package name.blockrooms.environment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import name.blockrooms.Blockrooms;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 3×3×3 区域，base 是底面中心。只记录空间范围，不替换原有方块或方块实体。 */
public record NoclipPoint(BlockPos base, long expiresAt) {
    public static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Blockrooms.MODID);
    private static final Codec<NoclipPoint> CODEC = RecordCodecBuilder.create(b -> b.group(
            BlockPos.CODEC.fieldOf("base").forGetter(NoclipPoint::base),
            Codec.LONG.fieldOf("expires_at").forGetter(NoclipPoint::expiresAt)
    ).apply(b, NoclipPoint::new));
    private static final Supplier<AttachmentType<List<NoclipPoint>>> POINTS = TYPES.register("noclip_points", () ->
            AttachmentType.<List<NoclipPoint>>builder(() -> List.of())
                    .serialize(CODEC.listOf().fieldOf("points"))
                    .sync(ByteBufCodecs.fromCodec(CODEC.listOf())).build());

    public NoclipPoint {
        base = base.immutable();
    }

    public boolean stable() {
        return expiresAt == 0;
    }

    public boolean active(long time) {
        return stable() || time < expiresAt;
    }

    private boolean contains(BlockPos pos) {
        return pos.getY() >= base.getY() && pos.getY() <= base.getY() + 2
                && Math.abs(pos.getX() - base.getX()) <= 1 && Math.abs(pos.getZ() - base.getZ()) <= 1;
    }

    // 同一区域的两端按游戏刻重算，不为每格发包，也不在碰撞查询中消耗随机数。
    public boolean flickers(BlockPos pos, long time) {
        long phase = mix(base.asLong() + time / 16);
        if ((phase & 7) == 0) return false; // 整个区域偶尔恢复正常
        return (mix(phase ^ pos.asLong()) & 7) < 5;
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }

    public static List<NoclipPoint> in(ChunkAccess chunk) {
        var points = chunk.hasAttachments() ? chunk.getExistingDataOrNull(POINTS) : null;
        return points == null ? List.of() : points;
    }

    public static @Nullable NoclipPoint at(ChunkAccess chunk, BlockPos pos, long time) {
        var points = in(chunk);
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            if (point.active(time) && point.contains(pos)) return point;
        }
        return null;
    }

    /** 生成阶段只可在当前区块内写入，不向相邻区块索取地形。 */
    public static void generate(ChunkAccess chunk, BlockPos base) {
        int x = base.getX() & 15, z = base.getZ() & 15;
        if (x == 0 || x == 15 || z == 0 || z == 15 || !chunk.getPos().contains(base)) return;
        var point = new NoclipPoint(base, 0);
        if (point.fits(chunk, 0)) point.update(chunk, 0, false);
    }

    private boolean fits(ChunkAccess chunk, long now) {
        int count = 0;
        for (var point : in(chunk)) {
            if (!point.active(now)) continue;
            if (base.distChessboard(point.base) <= 2 || ++count >= 16) return false;
        }
        return true;
    }

    /** 跨区块时先验证所有区块都在内存中，再一次写完所有副本。 */
    public boolean change(ServerLevel level, boolean remove) {
        BlockPos min = base.offset(-1, 0, -1), max = base.offset(1, 2, 1);
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) return false;
        long now = level.getGameTime();
        List<LevelChunk> chunks = new ArrayList<>(4);
        for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
            for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null || (!remove && !fits(chunk, now))) return false;
                chunks.add(chunk);
            }
        }
        for (var chunk : chunks) update(chunk, now, remove);
        return true;
    }

    private void update(ChunkAccess chunk, long now, boolean remove) {
        List<NoclipPoint> points = new ArrayList<>(in(chunk));
        points.removeIf(point -> !point.active(now) || point.equals(this));
        if (!remove) points.add(this);
        if (points.isEmpty()) chunk.removeData(POINTS);
        else chunk.setData(POINTS, List.copyOf(points));
    }
}
