package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.Tags;

public class ItemProjectile extends ArrowLikeProjectile {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM_STACK_ID = SynchedEntityData.defineId(
            ItemProjectile.class, EntityDataSerializers.ITEM_STACK
    );
    private ItemRenderState itemRenderState;

    protected ItemStack getItemStack() {
        return this.entityData.get(DATA_ITEM_STACK_ID);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_ITEM_STACK_ID.equals(accessor)) {
            itemRenderState = new ItemRenderState(getItemStack(), ItemDisplayContext.FIXED);
        }
    }

    public ItemProjectile(EntityType<? extends ItemProjectile> type, Level level) {
        super(type, level);
    }

    protected ItemProjectile(EntityType<? extends ItemProjectile> type, Level level, Entity owner, ItemStack stack) {
        super(type, level, owner);
        updateItemStack(stack.copyWithCount(1));
    }

    public static ItemProjectile of(Level level, Entity owner, ItemStack stack) {
        if (stack.is(Tags.Items.MUSIC_DISCS) && stack.has(DataComponents.JUKEBOX_PLAYABLE)) {
            return new DiscProjectile(level, owner, stack);
        } else if (stack.has(DataComponents.TOOL)) {
            return new ToolItemProjectile(level, owner, stack);
        }
        return new ItemProjectile(ModEntities.ITEM_PROJECTILE.get(), level, owner, stack);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ITEM_STACK_ID, ItemStack.EMPTY);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (!getItemStack().isEmpty()) {
            output.store("Item", ItemStack.CODEC, getItemStack());
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        updateItemStack(input.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY));
    }

    public ItemRenderState itemRenderState() {
        return this.itemRenderState;
    }

    @Override
    public void tick() {
        // Older saves did not persist the payload. Never invent a replacement item.
        if (level() instanceof ServerLevel && getItemStack().isEmpty()) {
            discard();
            return;
        }
        super.tick();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide() || isRemoved()) return;
        super.onHitBlock(result);
        dropAndDiscard();
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide() || isRemoved() || ownedBy(result.getEntity())) return;
        super.onHitEntity(result);
        dropAndDiscard();
    }

    protected final void updateItemStack(ItemStack stack) {
        this.entityData.set(DATA_ITEM_STACK_ID, stack);
    }

    public record ItemRenderState(ItemStack itemStack, ItemDisplayContext itemTransform) {
    }

    @Override
    protected double getDefaultGravity() {
        return 0.05;
    }

    @Override
    public void dropAndDiscard() {
        if (isRemoved() || !(level() instanceof ServerLevel server)) return;
        ItemStack stack = getItemStack();
        discard();
        if (!stack.isEmpty()) {
            server.addFreshEntity(new ItemEntity(server, getX(), getY(), getZ(), stack.copy()));
        }
    }
}
