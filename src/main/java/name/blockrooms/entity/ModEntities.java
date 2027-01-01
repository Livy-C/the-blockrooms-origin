package name.blockrooms.entity;

import name.blockrooms.Blockrooms;
import name.blockrooms.entity.projectiles.BlockProjectile;
import name.blockrooms.entity.projectiles.DiscProjectile;
import name.blockrooms.entity.projectiles.EnhancedFireworkRocket;
import name.blockrooms.entity.projectiles.ItemProjectile;
import name.blockrooms.entity.projectiles.TNTMinecartProjectile;
import name.blockrooms.entity.projectiles.TNTProjectile;
import name.blockrooms.entity.projectiles.ToolItemProjectile;
import name.blockrooms.entity.projectiles.UndamagedThrownEnderpearl;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModEntities {
    private static final DeferredRegister.Entities ENTITY_TYPES = DeferredRegister.createEntities(Blockrooms.MODID);
    private static ResourceKey<EntityType<?>> entityId(Identifier id) {
        return ResourceKey.create(Registries.ENTITY_TYPE, id);
    }
    public static final DeferredHolder<EntityType<?>, EntityType<ItemProjectile>> ITEM_PROJECTILE =
            ENTITY_TYPES.register("item_projectile",id ->
                    EntityType.Builder.of(ItemProjectile::new, MobCategory.MISC).sized(0.5F, 0.5F).build(entityId(id)));

    public static final DeferredHolder<EntityType<?>, EntityType<BlockProjectile>> BLOCK_PROJECTILE =
            ENTITY_TYPES.register("block_projectile", id ->
                    EntityType.Builder.of(BlockProjectile::new, MobCategory.MISC).sized(1.0f,1.0f).build(entityId(id)));

    // Distinct factories preserve each projectile's behavior across chunk reloads.
    public static final DeferredHolder<EntityType<?>, EntityType<ToolItemProjectile>> TOOL_PROJECTILE =
            ENTITY_TYPES.register("tool_projectile", id -> EntityType.Builder.<ToolItemProjectile>of(ToolItemProjectile::new, MobCategory.MISC)
                    .noLootTable().sized(0.5F, 0.5F).build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<DiscProjectile>> DISC_PROJECTILE =
            ENTITY_TYPES.register("disc_projectile", id -> EntityType.Builder.<DiscProjectile>of(DiscProjectile::new, MobCategory.MISC)
                    .noLootTable().sized(0.5F, 0.5F).build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<TNTProjectile>> GUNBOW_TNT =
            ENTITY_TYPES.register("gunbow_tnt", id -> EntityType.Builder.<TNTProjectile>of(TNTProjectile::new, MobCategory.MISC)
                    .noLootTable().fireImmune().sized(0.98F, 0.98F).eyeHeight(0.15F).clientTrackingRange(10).build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<TNTMinecartProjectile>> GUNBOW_TNT_MINECART =
            ENTITY_TYPES.register("gunbow_tnt_minecart", id -> EntityType.Builder.<TNTMinecartProjectile>of(TNTMinecartProjectile::new, MobCategory.MISC)
                    .noLootTable().sized(0.98F, 0.7F).passengerAttachments(0.1875F).clientTrackingRange(8).build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<EnhancedFireworkRocket>> GUNBOW_FIREWORK =
            ENTITY_TYPES.register("gunbow_firework", id -> EntityType.Builder.<EnhancedFireworkRocket>of(EnhancedFireworkRocket::new, MobCategory.MISC)
                    .noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<UndamagedThrownEnderpearl>> GUNBOW_PEARL =
            ENTITY_TYPES.register("gunbow_pearl", id -> EntityType.Builder.<UndamagedThrownEnderpearl>of(UndamagedThrownEnderpearl::new, MobCategory.MISC)
                    .noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).build(entityId(id)));

    public static final DeferredHolder<EntityType<?>, EntityType<BloodZombie>> BLOOD_ZOMBIE =
            ENTITY_TYPES.register("blood_zombie", id ->
                    EntityType.Builder.of(BloodZombie::new, MobCategory.MONSTER)
                            .sized(0.6F, 1.95F)
                            .build(entityId(id)));
    public static final DeferredHolder<EntityType<?>, EntityType<EnhancedSkeleton>> SKELETON = ENTITY_TYPES.register("skeleton", id -> EntityType.Builder.of(EnhancedSkeleton::new, MobCategory.MONSTER)
            .sized(0.6F, 1.95F)
            .build(entityId(id)));

    public static final DeferredHolder<EntityType<?>, EntityType<BlackstoneShulker>> BLACKSTONE_SHULKER =
            ENTITY_TYPES.register("blackstone_shulker", id ->
                    EntityType.Builder.of(BlackstoneShulker::new, MobCategory.MONSTER)
                            .sized(1.0F, 1.0F)
                            .fireImmune()
                            .clientTrackingRange(10)
                            .build(entityId(id)));


    public static void register(IEventBus bus){
        ENTITY_TYPES.register(bus);
    }
}
