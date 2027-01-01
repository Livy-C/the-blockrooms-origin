package name.blockrooms.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import name.blockrooms.environment.NoclipPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockCollisions.class)
abstract class BlockCollisionsMixin {
    @Shadow private BlockGetter cachedBlockGetter;
    @Shadow @Final private CollisionContext context;
    @Shadow @Final private BlockPos.MutableBlockPos pos;

    // 只改变玩家移动及服务端移动校验。原版 isInWall、射线检测、方块支撑仍读原始形状。
    @ModifyExpressionValue(method = "computeNext", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/phys/shapes/CollisionContext;getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/CollisionGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape blockrooms$phase(VoxelShape shape) {
        if (shape.isEmpty() || !(cachedBlockGetter instanceof LevelChunk chunk) || !chunk.hasAttachments()
                || !(context instanceof EntityCollisionContext ctx) || !(ctx.getEntity() instanceof Player)) return shape;
        long now = chunk.getLevel().getGameTime();
        var point = NoclipPoint.at(chunk, pos, now);
        return point != null && point.flickers(pos, now) && Block.isShapeFullBlock(shape) ? Shapes.empty() : shape;
    }
}
