package name.blockrooms.entity.projectiles;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Optional;

public class ArrowLikeProjectile extends Projectile {
    protected long life;

    protected ArrowLikeProjectile(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    protected ArrowLikeProjectile(EntityType<? extends Projectile> type, Level level, Entity owner) {
        this(type, level);
        setOwner(owner);
        setPos(owner.getX(), owner.getEyeY() - 0.1F, owner.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        updateRotation();
        Vec3 start = position();
        Vec3 end = start.add(getDeltaMovement());
        if (!noPhysics && level() instanceof ServerLevel) {
            stepMoveAndHit(start, end);
        } else {
            setPos(end);
            applyEffectsFromBlocks(start, end);
        }
        if (isRemoved()) return;
        life++;
        applyGravity();
        if (level() instanceof ServerLevel && (getDeltaMovement().lengthSqr() <= 0.01 || life >= getMaxLife())) {
            dropAndDiscard();
        }
    }

    private void stepMoveAndHit(Vec3 start, Vec3 end) {
        BlockHitResult wall = level().clipIncludingBorder(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        // Discs can pierce several entities. Visit each intersection at most once this tick,
        // never re-query the same segment after a hit that didn't discard the projectile.
        var hits = new ArrayList<>(ProjectileUtil.getManyEntityHitResult(level(), this, start, wall.getLocation(),
                getBoundingBox().expandTowards(getDeltaMovement()).inflate(1.0), this::canHitEntity, false));
        hits.sort(Comparator.comparingDouble(hit -> start.distanceToSqr(hit.getLocation())));
        for (EntityHitResult hit : hits) {
            if (!hit.getEntity().isRemoved() && !moveToHit(hit)) return;
        }
        moveToHit(wall);
    }

    private boolean moveToHit(HitResult hit) {
        Vec3 previous = position();
        setPos(hit.getLocation());
        applyEffectsFromBlocks(previous, position());
        if (portalProcess != null && portalProcess.isInsidePortalThisTick()) {
            handlePortal();
        }
        if (isRemoved() || noPhysics || hit.getType() == HitResult.Type.MISS) return false;
        if (EventHooks.onProjectileImpact(this, hit)) return false;
        needsSync = true;
        return hitTargetOrDeflectSelf(hit) == ProjectileDeflection.NONE && !isRemoved();
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putLong("life", life);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        life = input.getLongOr("life", 0L);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    public final Optional<LivingEntity> getLivingOwner() {
        return getOwner() instanceof LivingEntity living ? Optional.of(living) : Optional.empty();
    }

    public void dropAndDiscard() {
        discard();
    }

    public int getMaxLife() {
        return 200;
    }
}
