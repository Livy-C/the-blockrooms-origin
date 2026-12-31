package name.blockrooms.item;

import name.blockrooms.network.TemperaturePayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

public class TemperatureSensorItem extends Item {

    private static final int PUSH_INTERVAL = 20;

    public TemperatureSensorItem(Properties properties) {
        super(properties);
    }

    // Share the BL2 player tick's sample, even when both hands hold a sensor.
    public static boolean shouldSync(ServerPlayer player) {
        return player.tickCount % PUSH_INTERVAL == 0 && player.isHolding(ModItems.TEMPERATURE_SENSOR.get());
    }

    public static void sendReading(ServerPlayer player, float temperature) {
        PacketDistributor.sendToPlayer(player, new TemperaturePayload(temperature));
    }
}
