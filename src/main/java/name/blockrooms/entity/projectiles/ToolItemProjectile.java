package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.CommonHooks;

public class ToolItemProjectile extends ItemProjectile {
    public ToolItemProjectile(EntityType<? extends ItemProjectile> type, Level level) {
        super(type, level);
    }

    protected ToolItemProjectile(Level level, Entity owner, ItemStack stack) {
        super(ModEntities.TOOL_PROJECTILE.get(), level, owner, stack);
        if (!stack.has(DataComponents.TOOL)) throw new IllegalArgumentException("Stack must have a tool component");
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!(level() instanceof ServerLevel server) || isRemoved() || ownedBy(result.getEntity())) return;
        if (result.getEntity() instanceof LivingEntity target) {
            target.hurtServer(server, damageSources().mobProjectile(this, getLivingOwner().orElse(null)), getToolATK() * 10);
            damageItem(20);
        }
        if (!isRemoved()) super.onHitEntity(result);
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        checkDiggableAndBreak(result);
    }

    private float getToolATK() {
        // Preserve the multiplier, but tools without an attack bonus (e.g. hoes) still hit.
        double bonus = getItemStack().getAttributeModifiers().compute(Attributes.ATTACK_DAMAGE, 0.0, EquipmentSlot.MAINHAND);
        return (float) Math.max(1.0, bonus);
    }

    private void damageItem(int count) {
        if (!(level() instanceof ServerLevel server) || isRemoved() || !getItemStack().isDamageableItem()) return;
        // Replace the synced stack rather than mutating its components in place.
        ItemStack stack = getItemStack().copy();
        stack.hurtAndBreak(count, server, getLivingOwner().orElse(null), this::onItemBreak);
        updateItemStack(stack);
        if (stack.isEmpty()) discard();
    }

    private void checkDiggableAndBreak(BlockHitResult result) {
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        BlockPos pos = result.getBlockPos();
        BlockState state = server.getBlockState(pos);
        // The owner may have logged out while the projectile's chunk was unloaded.
        if (!(getOwner() instanceof ServerPlayer player) || result.isWorldBorderHit() || !getItemStack().isCorrectToolForDrops(state)
                || state.getDestroySpeed(server, pos) < 0 || !state.canEntityDestroy(server, pos, this)
                || !server.getGameRules().get(GameRules.PROJECTILES_CAN_BREAK_BLOCKS) || !mayInteract(server, pos)
                || CommonHooks.fireBlockBreak(server, player.gameMode(), player, pos, state).isCanceled()) {
            dropAndDiscard();
            return;
        }

        // destroyBlock(..., true) would evaluate loot with an empty tool, ignoring enchantments.
        BlockEntity blockEntity = state.hasBlockEntity() ? server.getBlockEntity(pos) : null;
        if (!server.destroyBlock(pos, false, player)) {
            dropAndDiscard();
            return;
        }
        Block.dropResources(state, server, pos, blockEntity, player, getItemStack());
        damageItem(2);
        if (!isRemoved()) setDeltaMovement(getDeltaMovement().scale(0.9));
    }
}
