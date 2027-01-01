package name.blockrooms.event.client;

import name.blockrooms.Blockrooms;
import name.blockrooms.client.hud.TemperatureSensorLayer;
import name.blockrooms.client.renderer.ItemProjectileRenderer;
import name.blockrooms.client.renderer.LanternCoreModel;
import name.blockrooms.entity.ModEntities;
import net.minecraft.client.renderer.entity.FireworkEntityRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.TntMinecartRenderer;
import net.minecraft.client.renderer.entity.TntRenderer;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterItemModelsEvent;

@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public class ClientSetup {
    @SubscribeEvent
    public static void registerItemModels(RegisterItemModelsEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Blockrooms.MODID, "lantern_core"), LanternCoreModel.CODEC);
    }

    @SubscribeEvent
    public static void registerGunBowRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.TOOL_PROJECTILE.get(), ItemProjectileRenderer::new);
        event.registerEntityRenderer(ModEntities.DISC_PROJECTILE.get(), ItemProjectileRenderer::new);
        event.registerEntityRenderer(ModEntities.GUNBOW_TNT.get(), TntRenderer::new);
        event.registerEntityRenderer(ModEntities.GUNBOW_TNT_MINECART.get(), TntMinecartRenderer::new);
        event.registerEntityRenderer(ModEntities.GUNBOW_FIREWORK.get(), FireworkEntityRenderer::new);
        event.registerEntityRenderer(ModEntities.GUNBOW_PEARL.get(), ThrownItemRenderer::new);
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                Identifier.fromNamespaceAndPath(Blockrooms.MODID, "temperature_sensor"),
                TemperatureSensorLayer.instance());
    }
}
