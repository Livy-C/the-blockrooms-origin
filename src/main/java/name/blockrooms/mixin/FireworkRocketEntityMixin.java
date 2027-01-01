package name.blockrooms.mixin;

import name.blockrooms.entity.projectiles.EnhancedFireworkRocket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireworkRocketEntity.class)
public abstract class FireworkRocketEntityMixin implements EnhancedFireworkRocket.LaunchData {
    @Shadow @Final private static EntityDataAccessor<ItemStack> DATA_ID_FIREWORKS_ITEM;
    @Shadow @Final private static EntityDataAccessor<Boolean> DATA_SHOT_AT_ANGLE;
    @Shadow private int lifetime;

    @Override
    public void blockrooms$initRocket(ItemStack item, boolean shotAtAngle, int lifetime) {
        SynchedEntityData data = ((FireworkRocketEntity) (Object) this).getEntityData();
        data.set(DATA_ID_FIREWORKS_ITEM, item);
        data.set(DATA_SHOT_AT_ANGLE, shotAtAngle);
        this.lifetime = lifetime;
    }

    // The private vanilla method is shared by entity hits, block hits and fuse expiry.
    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void blockrooms$explode(ServerLevel level, CallbackInfo ci) {
        if ((Object) this instanceof EnhancedFireworkRocket rocket) {
            rocket.explodeGunbowRocket(level);
            ci.cancel();
        }
    }
}
