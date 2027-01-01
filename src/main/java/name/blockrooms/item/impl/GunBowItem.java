package name.blockrooms.item.impl;

import name.blockrooms.entity.projectiles.*;
import name.blockrooms.item.components.GunBowMagazine;
import name.blockrooms.item.components.ModDataComponents;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class GunBowItem extends Item {
    public GunBowItem(Properties properties) {
        super(properties);
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
        if (entity instanceof Player player && !player.isSpectator() && level.getGameTime() % 20 == 0
                && player.getRandom().nextFloat() < 0.15F) {
            consumeRandomItem(player, stack);
        }
    }

    private static void consumeRandomItem(Player player, ItemStack gunbow) {
        Inventory inventory = player.getInventory();
        // Inventory.getContainerSize() also includes equipped armor and the offhand.
        List<ItemStack> candidates = new ArrayList<>();
        for (ItemStack stack : inventory.getNonEquipmentItems()) {
            if (!stack.isEmpty() && !(stack.getItem() instanceof GunBowItem)) candidates.add(stack);
        }
        if (candidates.isEmpty()) return;

        ItemStack target = candidates.get(player.getRandom().nextInt(candidates.size()));
        int count = player.getRandom().nextInt(target.getCount()) + 1;
        GunBowMagazine updated = magazine(gunbow).load(target.copyWithCount(count));
        gunbow.set(ModDataComponents.CHARGED_ITEMS, updated);
        target.shrink(count);
        inventory.setChanged();
    }

    private static GunBowMagazine magazine(ItemStack gunbow) {
        return gunbow.getOrDefault(ModDataComponents.CHARGED_ITEMS, GunBowMagazine.EMPTY);
    }

    public static boolean isCharged(ItemStack gunbow) {
        return !magazine(gunbow).items().isEmpty();
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand == InteractionHand.OFF_HAND) return InteractionResult.PASS;
        ItemStack gunbow = player.getItemInHand(hand);
        if (!isCharged(gunbow)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server && !shoot(server, player, gunbow)) return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }

    public boolean shoot(ServerLevel level, Player player, ItemStack gunbow) {
        GunBowMagazine magazine = magazine(gunbow);
        ItemStack ammo = magazine.peek();
        if (ammo.isEmpty()) return false;

        Entity shot = createShot(level, player, gunbow, ammo);
        if (shot == null) return false;
        if (!level.addFreshEntity(shot)) {
            // A cancelled spawn must also release any early owner registration (e.g. pearls).
            if (!shot.isRemoved()) shot.discard();
            return false;
        }

        GunBowMagazine remaining = magazine.consumeOne();
        if (remaining.items().isEmpty()) gunbow.remove(ModDataComponents.CHARGED_ITEMS);
        else gunbow.set(ModDataComponents.CHARGED_ITEMS, remaining);
        if (shot instanceof Projectile projectile) projectile.applyOnProjectileSpawned(level, ammo);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT,
                player.getSoundSource(), 1.0F, 1.0F);
        return true;
    }

    private static @Nullable Entity createShot(ServerLevel level, Player player, ItemStack gunbow, ItemStack ammo) {
        // Use the current pitch/yaw, not the head rotation from the last player tick.
        Vec3 aim = player.getLookAngle();
        Vec3 origin = player.getEyePosition().add(0, -0.1, 0);
        if (ammo.getItem() instanceof EggItem || ammo.is(Items.TNT_MINECART) || ammo.is(Items.TNT)) {
            Entity entity;
            if (ammo.getItem() instanceof EggItem) {
                Chicken chicken = EntityTypes.CHICKEN.create(level, EntitySpawnReason.TRIGGERED);
                if (chicken == null) return null;
                chicken.setAge(-24000);
                Optional.ofNullable(ammo.get(DataComponents.CHICKEN_VARIANT)).ifPresent(chicken::setVariant);
                entity = chicken;
            } else {
                entity = ammo.is(Items.TNT) ? new TNTProjectile(level, player) : new TNTMinecartProjectile(level, player);
            }
            entity.snapTo(origin.add(0, -entity.getBbHeight() / 2, 0), player.getYRot(), player.getXRot());
            entity.setDeltaMovement(aim.scale(6.0).offsetRandom(player.getRandom(), 0.5F));
            return entity;
        }

        Projectile projectile;
        float speed;
        if (ammo.getItem() instanceof ArrowItem arrow) {
            // Vanilla stores a copy of the firing weapon on each arrow, not its entire magazine.
            ItemStack weapon = gunbow.copy();
            weapon.remove(ModDataComponents.CHARGED_ITEMS);
            projectile = arrow.createArrow(level, ammo, player, weapon);
            speed = 6.0F;
        } else if (ammo.getItem() instanceof EnderpearlItem) {
            projectile = new UndamagedThrownEnderpearl(level, player, ammo);
            speed = 4.5F;
        } else if (ammo.getItem() instanceof FireworkRocketItem) {
            projectile = new EnhancedFireworkRocket(level, ammo, player, origin.x, origin.y, origin.z, true);
            speed = 3.0F + player.getRandom().nextFloat() * 4.5F;
        } else if (ammo.getItem() instanceof ProjectileItem item) {
            projectile = item.asProjectile(level, origin, ammo, Direction.getApproximateNearest(aim));
            if (projectile == null) return null;
            projectile.setOwner(player);
            speed = 3.0F + player.getRandom().nextFloat() * 4.5F;
        } else if (ammo.getItem() instanceof BlockItem block && ammo.isComponentsPatchEmpty()
                && block.getBlock().asItem() == block && !block.getBlock().defaultBlockState().hasBlockEntity()) {
            projectile = BlockProjectile.of(level, player, block.getBlock().defaultBlockState());
            speed = 3.5F;
        } else {
            // A bare BlockState cannot represent container contents, a custom name, etc.
            projectile = ItemProjectile.of(level, player, ammo);
            speed = 5.0F;
        }
        projectile.shoot(aim.x, aim.y, aim.z, speed, 0.0F);
        return projectile;
    }
}
