package name.blockrooms.entity.projectiles;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

final class GunbowExplosive {
    private GunbowExplosive() {}

    // Trace from the current position to position + velocity, stopping at the first block or entity.
    static boolean moveToImpact(Entity shot, @Nullable LivingEntity owner) {
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(shot, target ->
                target.canBeHitByProjectile() && !target.isSpectator()
                        && (owner == null || !owner.isPassengerOfSameVehicle(target)));
        if (hit.getType() == HitResult.Type.MISS) return false;
        shot.setPos(hit.getLocation());
        return true;
    }

    static void explode(Entity shot, DamageSource source, float power) {
        if (shot.level() instanceof ServerLevel level && level.getGameRules().get(GameRules.TNT_EXPLODES)) {
            level.explode(shot, source, null, shot.getX(), shot.getY(0.0625), shot.getZ(), power,
                    false, Level.ExplosionInteraction.TNT);
        }
    }
}
