package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

public class BlockProjectile extends ArrowLikeProjectile {

    public BlockProjectile(EntityType<? extends Projectile> p_37248_, Level p_37249_) {
        super(p_37248_, p_37249_);
    }

    protected BlockProjectile(Level level, Entity owner, BlockState blockState) {
        super(ModEntities.BLOCK_PROJECTILE.get(), level, owner);
        this.setBlockState(blockState);
    }

    public static BlockProjectile of(Level level, Entity owner, BlockState state) {
        return new BlockProjectile(level, owner, state);
    }

    public static final String TAG_BLOCK_STATE = "block_state";
    private static final EntityDataAccessor<BlockState> DATA_BLOCK_STATE_ID = SynchedEntityData.defineId(
            BlockProjectile.class, EntityDataSerializers.BLOCK_STATE
    );
    private BlockRenderState blockRenderState;

    private boolean updateRenderState = false;

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder p_326452_) {
        p_326452_.define(DATA_BLOCK_STATE_ID, Blocks.AIR.defaultBlockState());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (accessor.equals(DATA_BLOCK_STATE_ID)) {
            this.updateRenderState = true;
        }
    }
    protected void updateRenderSubState() {
        this.blockRenderState = new BlockRenderState(this.getBlockState());
    }
    private BlockState getBlockState() {
        return this.entityData.get(DATA_BLOCK_STATE_ID);
    }

    private void setBlockState(BlockState blockState) {
        this.entityData.set(DATA_BLOCK_STATE_ID, blockState);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput p_422259_) {
        super.readAdditionalSaveData(p_422259_);
        this.setBlockState(p_422259_.read(TAG_BLOCK_STATE, BlockState.CODEC).orElse(Blocks.AIR.defaultBlockState()));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput p_422670_) {
        super.addAdditionalSaveData(p_422670_);
        p_422670_.store(TAG_BLOCK_STATE, BlockState.CODEC, this.getBlockState());
    }

    @Override
    public void tick() {
        if (updateRenderState) {
            updateRenderSubState();
            updateRenderState = false;
        }

        super.tick();
    }

    public BlockRenderState blockRenderState() {
        return this.blockRenderState;
    }

    public record BlockRenderState(BlockState blockState) {
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (ownedBy(result.getEntity())) return;
        if (getOwner() instanceof LivingEntity owner && level() instanceof ServerLevel server) {
            result.getEntity().hurtServer(server, damageSources().mobProjectile(this, owner), 5.0F);
        }
        dropAndDiscard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        land(result.getBlockPos().relative(result.getDirection()));
    }

    @Override
    protected double getDefaultGravity() {
        return 0.05;
    }

    @Override
    public void dropAndDiscard() {
        land(blockPosition());
    }

    private void land(BlockPos pos) {
        if (isRemoved() || !(level() instanceof ServerLevel server)) return;
        BlockState state = getBlockState();
        discard();
        if (state.isAir()) return;
        // fall() replaces its source block with fluid/air. Never pass the impacted wall or an occupied cell.
        if (server.isInWorldBounds(pos) && server.getWorldBorder().isWithinBounds(pos)
                && server.hasChunkAt(pos) && server.getBlockState(pos).isAir() && state.getFluidState().isEmpty()
                && getOwner() != null && mayInteract(server, pos)) {
            FallingBlockEntity falling = FallingBlockEntity.fall(server, pos, state);
            if (falling.isAddedToLevel() || falling.isRemoved()) return;
        }
        spawnAtLocation(server, state.getBlock());
    }
}
