package name.blockrooms.entity.projectiles;

import name.blockrooms.entity.ModEntities;
import name.blockrooms.util.VectorUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

public class DiscProjectile extends ItemProjectile {
    private static final double RETURN_DISTANCE_SQR = 16.0 * 16.0;
    private static final double RETURN_SPEED = 4.0;
    // Only the server steers the disc. Keep full precision even far from world spawn.
    private Vec3 shotPosition = Vec3.ZERO;
    private boolean returning;
    private boolean soundPlayed;

    public DiscProjectile(EntityType<? extends ItemProjectile> type, Level level) {
        super(type, level);
    }

    DiscProjectile(Level level, Entity owner, ItemStack stack) {
        super(ModEntities.DISC_PROJECTILE.get(), level, owner, stack);
        if (!stack.is(Tags.Items.MUSIC_DISCS) || !stack.has(DataComponents.JUKEBOX_PLAYABLE)) {
            throw new IllegalArgumentException("ItemStack must be a music disc");
        }
        shotPosition = position();
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.store("ShotPosition", Vec3.CODEC, shotPosition);
        output.putBoolean("Returning", returning);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        shotPosition = input.read("ShotPosition", Vec3.CODEC).orElse(position());
        returning = input.getBooleanOr("Returning", false);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        if (ownedBy(result.getEntity())) {
            if (returning) dropAndDiscard();
            return;
        }
        if (getOwner() instanceof LivingEntity owner && result.getEntity() instanceof LivingEntity target) {
            float damage = switch (getItemStack().getRarity()) {
                case UNCOMMON -> 3.0F;
                case RARE -> 5.0F;
                default -> 2.0F;
            };
            target.hurtServer(server, damageSources().mobProjectile(this, owner), damage);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        if (!result.isWorldBorderHit() && getOwner() != null && mayInteract(server, result.getBlockPos())
                && server.getBlockEntity(result.getBlockPos()) instanceof JukeboxBlockEntity jukebox) {
            jukebox.popOutTheItem();
            jukebox.setTheItem(getItemStack().copy());
            discard();
        } else {
            super.onHitBlock(result);
        }
    }

    @Override
    public void tick() {
        if (isRemoved()) return;
        if (!(level() instanceof ServerLevel server)) {
            super.tick();
            return;
        }
        ItemStack stack = getItemStack();
        JukeboxPlayable playable = stack.get(DataComponents.JUKEBOX_PLAYABLE);
        if (playable == null) {
            dropAndDiscard();
            return;
        }

        if (!returning && VectorUtils.horizontalDisSqr(position(), shotPosition) >= RETURN_DISTANCE_SQR) {
            returning = true;
            needsSync = true;
        }
        if (returning) {
            // Clamp the last step: a fixed speed can jump over the origin and oscillate forever.
            Vec3 remaining = shotPosition.subtract(position());
            setDeltaMovement(remaining.lengthSqr() <= RETURN_SPEED * RETURN_SPEED
                    ? remaining : remaining.normalize().scale(RETURN_SPEED));
        }
        super.tick();
        if (isRemoved()) return;

        if (returning && position().distanceToSqr(shotPosition) <= 1.0) {
            dropAndDiscard();
        } else if (stack.is(Items.MUSIC_DISC_11)) {
            if (returning) {
                server.explode(this, getX(), getY(), getZ(), 5.0F, Level.ExplosionInteraction.MOB);
                discard();
            }
        } else if (!soundPlayed && !isSilent()) {
            // Vanilla binds this sound to the entity and stops only this instance on removal.
            server.playSeededSound(null, this, playable.song().value().soundEvent(), getSoundSource(), 1.0F, 1.0F, random.nextLong());
            soundPlayed = true;
        }
    }

    @Override
    public void shoot(double x, double y, double z, float velocity, float inaccuracy) {
        super.shoot(x, y, z, velocity, inaccuracy);
        life = 0;
        shotPosition = position();
        returning = false;
    }
}
