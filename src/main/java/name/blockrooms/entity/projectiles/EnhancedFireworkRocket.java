package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class EnhancedFireworkRocket extends FireworkRocketEntity {
    private static final double RADIUS = 8.0;
    private static final float BURN_SECONDS = 15.0F;

    // Vanilla's launch constructors hardcode the vanilla type. The mixin supplies just the private launch data.
    public interface LaunchData {
        void blockrooms$initRocket(ItemStack item, boolean shotAtAngle, int lifetime);
    }

    public EnhancedFireworkRocket(EntityType<? extends EnhancedFireworkRocket> type, Level level) {
        super(type, level);
    }

    public EnhancedFireworkRocket(Level level, ItemStack stack, Entity shooter, double x, double y, double z, boolean shotAtAngle) {
        this(ModEntities.GUNBOW_FIREWORK.get(), level);
        setOwner(shooter);
        setPos(x, y, z);
        setDeltaMovement(random.triangle(0.0, 0.002297), 0.05, random.triangle(0.0, 0.002297));
        Fireworks fireworks = stack.get(DataComponents.FIREWORKS);
        int flight = fireworks == null ? 0 : fireworks.flightDuration();
        int lifetime = 10 * (1 + flight) + random.nextInt(6) + random.nextInt(7);
        ((LaunchData) this).blockrooms$initRocket(stack.copyWithCount(1), shotAtAngle, lifetime);
    }

    public void explodeGunbowRocket(ServerLevel level) {
        // An impact and fuse expiry can call the vanilla explosion entry point in the same tick.
        if (isRemoved()) return;

        Entity owner = getOwner();
        level.broadcastEntityEvent(this, (byte) 17);
        gameEvent(GameEvent.EXPLODE, owner);
        Fireworks fireworks = getItem().get(DataComponents.FIREWORKS);
        if (fireworks != null && !fireworks.explosions().isEmpty()) {
            float damage = (7.5F + fireworks.explosions().size() * 2) * 1.5F;
            DamageSource source = damageSources().fireworks(this, owner);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(RADIUS))) {
                if (target == owner || !target.isAlive()) continue;
                double distanceSq = distanceToSqr(target);
                if (distanceSq >= RADIUS * RADIUS || !hasClearPath(level, target)) continue;

                float falloff = (float) Math.sqrt(1.0 - Math.sqrt(distanceSq) / RADIUS);
                if (target.hurtServer(level, source, damage * falloff)) {
                    target.igniteForSeconds(BURN_SECONDS);
                }
            }
        }
        discard();
    }

    private boolean hasClearPath(ServerLevel level, LivingEntity target) {
        // Match vanilla fireworks: an unobstructed ray to either the feet or the torso suffices.
        for (int step = 0; step < 2; step++) {
            Vec3 to = new Vec3(target.getX(), target.getY(0.5 * step), target.getZ());
            ClipContext ray = new ClipContext(position(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this);
            if (level.clip(ray).getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }
}
