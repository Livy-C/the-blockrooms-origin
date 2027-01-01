package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class TNTProjectile extends PrimedTnt {
    private static final int FUSE_TICKS = 30 * 20;
    private @Nullable EntityReference<LivingEntity> shooter;

    public TNTProjectile(EntityType<? extends PrimedTnt> type, Level level) {
        super(type, level);
        setFuse(FUSE_TICKS);
    }

    public TNTProjectile(Level level, LivingEntity owner) {
        this(ModEntities.GUNBOW_TNT.get(), level);
        shooter = EntityReference.of(owner);
    }

    @Override
    public @Nullable LivingEntity getOwner() {
        return shooter == null ? super.getOwner() : EntityReference.getLivingEntity(shooter, level());
    }

    @Override
    public void move(MoverType type, Vec3 delta) {
        // PrimedTnt calls move after gravity and decrements the fuse immediately afterwards.
        // Use that single discard/explode path even if impact coincides with fuse expiry.
        boolean checkImpact = type == MoverType.SELF && !level().isClientSide() && isAlive();
        if (checkImpact && GunbowExplosive.moveToImpact(this, getOwner())) {
            setFuse(1);
            return;
        }
        super.move(type, delta);
        if (checkImpact && (horizontalCollision || verticalCollision)) setFuse(1);
    }

    @Override
    protected void explode() {
        GunbowExplosive.explode(this, Explosion.getDefaultDamageSource(level(), this), 6.0F);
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
