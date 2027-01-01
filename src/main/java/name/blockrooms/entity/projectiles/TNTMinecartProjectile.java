package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class TNTMinecartProjectile extends MinecartTNT implements TraceableEntity {
    private @Nullable EntityReference<LivingEntity> shooter;

    public TNTMinecartProjectile(EntityType<? extends MinecartTNT> type, Level level) {
        super(type, level);
    }

    public TNTMinecartProjectile(Level level, LivingEntity owner) {
        this(ModEntities.GUNBOW_TNT_MINECART.get(), level);
        shooter = EntityReference.of(owner);
    }

    @Override
    public @Nullable LivingEntity getOwner() {
        return EntityReference.getLivingEntity(shooter, level());
    }

    @Override
    protected double getMaxSpeed(ServerLevel level) {
        // Do not clamp airborne shots to vanilla minecart rail speed.
        return isOnRails() ? super.getMaxSpeed(level) : Math.max(super.getMaxSpeed(level), getDeltaMovement().horizontalDistance());
    }

    @Override
    public void tick() {
        if (!isAlive()) return;
        if (!level().isClientSide() && GunbowExplosive.moveToImpact(this, getOwner())) {
            explode(null, getDeltaMovement().horizontalDistanceSqr());
            return;
        }
        super.tick();
        if (horizontalCollision || verticalCollision) {
            explode(null, getDeltaMovement().horizontalDistanceSqr());
        }
    }

    @Override
    protected void explode(@Nullable DamageSource source, double speedSqr) {
        // Vanilla may trigger both a fuse and a collision in the same tick.
        if (level().isClientSide() || !isAlive()) return;
        discard();
        GunbowExplosive.explode(this, source != null ? source : damageSources().explosion(this, getOwner()),
                (float) (6.0F * random.nextDouble() * 1.5));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        EntityReference.store(shooter, output, "gunbow_owner");
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        shooter = EntityReference.read(input, "gunbow_owner");
    }
}
