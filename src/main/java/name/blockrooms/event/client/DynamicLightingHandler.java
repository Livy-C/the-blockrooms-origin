package name.blockrooms.event.client;

import name.blockrooms.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockAndLightGetter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;

@EventBusSubscriber(value = Dist.CLIENT)
public class DynamicLightingHandler {
    // Render workers read this snapshot; the client tick never mutates a published map.
    private static volatile Map<BlockPos, Integer> lightLevels = Map.of();

    public static int getLightWithOcclusion(BlockAndLightGetter level, BlockPos pos) {
        Map<BlockPos, Integer> lights = lightLevels;
        if (lights.isEmpty()) return 0;
        int light = lights.getOrDefault(pos, 0);
        return light > 0 && !level.getBlockState(pos).canOcclude() ? light : 0;
    }

    public static void setDirty(SectionPos section) {
        Minecraft.getInstance().levelExtractor.setSectionDirty(section.getX(), section.getY(), section.getZ());
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            lightLevels = Map.of();
            return;
        }
        Map<BlockPos, Integer> previous = lightLevels;
        Map<BlockPos, Integer> current = isPlayerLightSource(player)
                ? LanternLight.propagate(level, BlockPos.containing(player.getEyePosition()), mc.options.ambientOcclusion().get())
                : Map.of();
        if (current.equals(previous)) return;
        lightLevels = current;
        LanternLight.affectedSections(previous, current).forEach((long section) -> setDirty(SectionPos.of(section)));
    }

    private static boolean isPlayerLightSource(Player player) {
        return player.isHolding(stack -> stack.is(ModItems.GLOWSTONE_LANTERN) && !stack.nextDamageWillBreak());
    }
}
