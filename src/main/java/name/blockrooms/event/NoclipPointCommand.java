package name.blockrooms.event;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import name.blockrooms.environment.NoclipPoint;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** 管理员测试入口。位置为区域底面中心；仅标记已有地形，不放置或删除方块。 */
@EventBusSubscriber
public final class NoclipPointCommand {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("noclippoint")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("stable").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> create(ctx, 0))))
                .then(Commands.literal("unstable").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> create(ctx, 20))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                .executes(ctx -> create(ctx, IntegerArgumentType.getInteger(ctx, "seconds"))))))
                .then(Commands.literal("remove").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(NoclipPointCommand::remove)))
                .then(Commands.literal("nearest").executes(ctx -> nearest(ctx.getSource()))));
    }

    private static int create(CommandContext<CommandSourceStack> ctx, int seconds) throws CommandSyntaxException {
        var source = ctx.getSource();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        var point = new NoclipPoint(pos, seconds == 0 ? 0 : source.getLevel().getGameTime() + seconds * 20L);
        if (!point.change(source.getLevel(), false)) {
            source.sendFailure(Component.literal("Overlapping point, full chunk or area not loaded."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Noclip point (3x3x3) at " + pos.toShortString()
                + (seconds == 0 ? " (stable)" : " (" + seconds + "s)")), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var source = ctx.getSource();
        var level = source.getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        var point = NoclipPoint.at(level.getChunkAt(pos), pos, level.getGameTime());
        if (point == null || !point.change(level, true)) {
            source.sendFailure(Component.literal("No active point here or area not fully loaded."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Removed noclip point at " + point.base().toShortString()), true);
        return 1;
    }

    private static int nearest(CommandSourceStack source) {
        var level = source.getLevel();
        var origin = BlockPos.containing(source.getPosition());
        BlockPos nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                var chunk = level.getChunkSource().getChunkNow((origin.getX() >> 4) + x, (origin.getZ() >> 4) + z);
                if (chunk == null) continue;
                for (var point : NoclipPoint.in(chunk)) {
                    double distance = point.base().distSqr(origin);
                    if (distance < best && point.active(level.getGameTime())) {
                        best = distance;
                        nearest = point.base();
                    }
                }
            }
        }
        if (nearest == null) {
            source.sendFailure(Component.literal("No active point in loaded chunks within 8 chunks."));
            return 0;
        }
        String coords = nearest.toShortString();
        source.sendSuccess(() -> Component.literal("Nearest noclip point: " + coords), false);
        return 1;
    }
}
