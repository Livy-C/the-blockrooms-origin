package name.blockrooms.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import name.blockrooms.Blockrooms;
import name.blockrooms.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public final class LanternHandRenderer {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderHandEvent event) {
        if (!event.getItemStack().is(ModItems.GLOWSTONE_LANTERN)) return;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || player.isScoping()) return;
        event.setCanceled(true);

        var arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        var context = arm == HumanoidArm.LEFT ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        var pose = event.getPoseStack();
        var collector = event.getSubmitNodeCollector();
        float side = context.leftHand() ? -1F : 1F;
        float swing = Mth.sqrt(event.getSwingProgress()) * Mth.PI;
        pose.pushPose();
        pose.translate(side * (0.56F - 0.09F * Mth.sin(swing)), -0.52F - 0.6F * event.getEquipProgress() + 0.09F * Mth.sin(2F * swing),
                -0.72F - 0.14F * Mth.sin(event.getSwingProgress() * Mth.PI));
        minecraft.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, event.getItemStack(), context,
                pose, collector, event.getPackedLight());
        if (!player.isInvisible()) renderArm(player, arm, pose, collector, event.getPackedLight(), side);
        pose.popPose();
    }

    private static void renderArm(LocalPlayer player, HumanoidArm arm, PoseStack pose, SubmitNodeCollector collector, int light, float side) {
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);
        var skin = player.getSkin();
        var texture = skin.body().texturePath();
        float handCenter = skin.model() == PlayerModelType.SLIM ? 0.5F : 1F;
        pose.translate(side * 0.1244F, 0.5182F, -0.0978F);
        pose.mulPose(Axis.YP.rotationDegrees(side * 22.5F));
        pose.mulPose(Axis.XP.rotationDegrees(-58F));
        pose.scale(0.76F, 0.76F, 0.76F);
        pose.translate(side * handCenter / 16F, -8.9F / 16F, 0F);
        pose.mulPose(Axis.ZP.rotation(-side * 0.1F));
        pose.translate(side * 5F / 16F, -2F / 16F, 0F);
        if (arm == HumanoidArm.LEFT) {
            renderer.renderLeftHand(pose, collector, light, texture, player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE), player);
        } else {
            renderer.renderRightHand(pose, collector, light, texture, player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), player);
        }
    }
}
