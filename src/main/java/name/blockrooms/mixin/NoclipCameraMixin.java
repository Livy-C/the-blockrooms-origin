package name.blockrooms.mixin;

import name.blockrooms.client.renderer.NoclipCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class NoclipCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch, float roll);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void blockrooms$noclipCamera(float partialTicks, CallbackInfo ci) {
        var frame = NoclipCamera.update((Camera) (Object) this);
        if (frame == null) return;
        setPosition(frame.position());
        setRotation(frame.yaw(), frame.pitch(), frame.roll());
    }
}
