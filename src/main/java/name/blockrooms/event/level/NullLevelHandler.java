package name.blockrooms.event.level;

import name.blockrooms.item.ModItems;
import name.blockrooms.util.ModLevels;
import name.blockrooms.world.generator.BlockLevelNullGenerator;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 空值之室（Level Null）规则：
 * <ul>
 *   <li>生存玩家在本层临时切换为冒险模式，离开后恢复；</li>
 *   <li>平台中心上空灰色粒子柱（信标式），接触获得 5 秒急迫+速度；</li>
 *   <li>停留约 10 分钟（RT）后触发<b>精神危害</b>：周期性施加挖掘疲劳/缓慢/虚弱
 *       （空虚/无助/疲劳），饮用杏仁奶桶可暂时摆脱；</li>
 *   <li>中心木桶不断刷新杏仁奶桶（永不耗尽）；</li>
 *   <li>掉出虚空 → 穿鞘翅前往 1 层，否则前往 0 层。</li>
 * </ul>
 */
@EventBusSubscriber
public class NullLevelHandler {
    private static final String ENTER_TAG = "blockrooms.null.enter_time";
    private static final String RESTORE_SURVIVAL_TAG = "blockrooms.null.restore_survival";
    private static final long HAZARD_AFTER_TICKS = 12000L;
    private static final long HAZARD_INTERVAL = 800L;
    private static final double BEAM_RADIUS = 1.0;
    private static final int BEAM_HEIGHT = 48;
    private static final int BEAM_EFFECT_DURATION = 100;


    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel sl : event.getServer().getAllLevels()) {
            if (!sl.dimension().equals(ModLevels.BLOCKLEVEL_NULL)) {
                continue;
            }
            long time = sl.getGameTime();
            if (time % 5 != 0) {
                continue;
            }
            int baseY = BlockLevelNullGenerator.PLATFORM_Y + 1;
            for (int i = 0; i < 3; i++) {
                double py = baseY + ((double) time / 5 + i * 16) % BEAM_HEIGHT;
                sl.sendParticles(new DustParticleOptions(0xFF8C8C8C, 1.0F),
                        0.0, py, 0.0, 1, 0.3, 0.0, 0.3, 0.0);
            }
            if (time % 40 == 0 && sl.isLoaded(BlockLevelNullGenerator.BARREL_POS)
                    && sl.getBlockEntity(BlockLevelNullGenerator.BARREL_POS) instanceof BarrelBlockEntity barrel) {
                int count = 0;
                int emptySlot = -1;
                for (int i = 0; i < barrel.getContainerSize(); i++) {
                    var stack = barrel.getItem(i);
                    if (stack.is(ModItems.ALMOND_MILK_BUCKET.get())) {
                        count += stack.getCount();
                    } else if (stack.isEmpty() && emptySlot < 0) {
                        emptySlot = i;
                    }
                }
                if (count < BlockLevelNullGenerator.MILK_STOCK && emptySlot >= 0) {
                    barrel.setItem(emptySlot, new ItemStack(ModItems.ALMOND_MILK_BUCKET.get()));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        // 重生会继承游戏模式，但不继承普通持久数据；只保留待恢复标记，不继承计时。
        if (event.getEntity() instanceof ServerPlayer player
                && event.getOriginal().getPersistentData().getBooleanOr(RESTORE_SURVIVAL_TAG, false)) {
            player.getPersistentData().putBoolean(RESTORE_SURVIVAL_TAG, true);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getFrom().equals(ModLevels.BLOCKLEVEL_NULL)) {
            leaveNull(player);
        }
    }

    private static void leaveNull(ServerPlayer player) {
        var data = player.getPersistentData();
        data.remove(ENTER_TAG);
        boolean restore = data.getBooleanOr(RESTORE_SURVIVAL_TAG, false);
        data.remove(RESTORE_SURVIVAL_TAG);
        if (restore && player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE) {
            player.setGameMode(GameType.SURVIVAL);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.level();
        var data = player.getPersistentData();
        if (!level.dimension().equals(ModLevels.BLOCKLEVEL_NULL)) {
            // 重生或加载旧存档时可能没有跨维度事件。
            if (data.contains(ENTER_TAG) || data.contains(RESTORE_SURVIVAL_TAG)) {
                leaveNull(player);
            }
            return;
        }
        long time = level.getGameTime();

        long entered = data.getLongOr(ENTER_TAG, -1L);
        if (entered < 0L) {
            data.putLong(ENTER_TAG, time);
            if (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && player.setGameMode(GameType.ADVENTURE)) {
                data.putBoolean(RESTORE_SURVIVAL_TAG, true);
            }
            entered = time;
        }

        double dx = player.getX();
        double dz = player.getZ();
        if (Math.abs(dx) <= BEAM_RADIUS && Math.abs(dz) <= BEAM_RADIUS && player.getY() > BlockLevelNullGenerator.PLATFORM_Y) {
            player.addEffect(new MobEffectInstance(MobEffects.HASTE, BEAM_EFFECT_DURATION, 0, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.SPEED, BEAM_EFFECT_DURATION, 0, false, true));
        }
        if (time - entered >= HAZARD_AFTER_TICKS) {
            if ((time - entered) % HAZARD_INTERVAL < 20) {
                int duration = 30 * 20; // 30 秒
                player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, duration, 1, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, duration, 0, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 0, false, true));
            }
        }
    }


    @SubscribeEvent
    public static void onDrinkAlmondMilk(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!event.getItem().is(ModItems.ALMOND_MILK_BUCKET.get())) {
            return;
        }
        ServerLevel level = player.level();
        if (!level.dimension().equals(ModLevels.BLOCKLEVEL_NULL)) {
            return;
        }
        player.removeEffect(MobEffects.MINING_FATIGUE);
        player.removeEffect(MobEffects.SLOWNESS);
        player.removeEffect(MobEffects.WEAKNESS);
        player.getPersistentData().putLong(ENTER_TAG, level.getGameTime());
    }
}
