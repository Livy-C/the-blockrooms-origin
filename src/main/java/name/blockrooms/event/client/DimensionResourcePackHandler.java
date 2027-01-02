package name.blockrooms.event.client;

import name.blockrooms.Blockrooms;
import name.blockrooms.util.ModLevels;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = Blockrooms.MODID, value = Dist.CLIENT)
public class DimensionResourcePackHandler {

    private static final Map<ResourceKey<Level>, String> DIMENSION_PACKS = Map.of(
            ModLevels.BLOCKLEVEL_1, "high_contrast"
    );

    private static final Set<ResourceKey<Level>> FRONTROOMS = Set.of(Level.OVERWORLD, Level.NETHER, Level.END);
    private static final Set<String> ENABLED_BY_MOD = new LinkedHashSet<>();

    private static boolean stateLoaded;
    private static Path stateFile;

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        applyDimension(event.getPlayer().level().dimension(), false);
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        var from = event.getOldPlayer().level().dimension();
        var to = event.getNewPlayer().level().dimension();
        if (from.equals(to)) return;

        boolean crossing = (FRONTROOMS.contains(from) && ModLevels.isInBlockrooms(to))
                || (ModLevels.isInBlockrooms(from) && FRONTROOMS.contains(to));
        applyDimension(to, crossing);
    }

    private static void applyDimension(ResourceKey<Level> current, boolean crossing) {
        Minecraft mc = Minecraft.getInstance();
        if (!stateLoaded) {
            stateLoaded = true;
            ENABLED_BY_MOD.addAll(loadState());
            ENABLED_BY_MOD.retainAll(DIMENSION_PACKS.values());
            ENABLED_BY_MOD.removeAll(mc.options.resourcePacks);
        }

        PackRepository repo = mc.getResourcePackRepository();
        String targetPack = DIMENSION_PACKS.get(current);

        boolean packsChanged = targetPack == null ? restorePacks(repo) : enablePack(repo, targetPack);
        if (crossing || packsChanged) {
            mc.delayTextureReload();
        }
    }

    private static boolean enablePack(PackRepository repo, String packId) {
        if (!repo.isAvailable(packId)) {
            Blockrooms.LOGGER.warn("DimensionResourcePack: pack '{}' not found", packId);
            return false;
        }
        if (!repo.addPack(packId)) return false;
        ENABLED_BY_MOD.add(packId);
        saveState();
        return true;
    }

    private static boolean restorePacks(PackRepository repo) {
        if (ENABLED_BY_MOD.isEmpty()) return false;
        boolean changed = false;
        for (String packId : ENABLED_BY_MOD) {
            changed |= repo.removePack(packId);
        }
        ENABLED_BY_MOD.clear();
        saveState();
        return changed;
    }

    private static Path stateFile() {
        if (stateFile == null) {
            stateFile = Minecraft.getInstance().gameDirectory.toPath().resolve("blockrooms_dimension_packs.txt");
        }
        return stateFile;
    }

    private static Set<String> loadState() {
        Set<String> ids = new LinkedHashSet<>();
        try {
            Path f = stateFile();
            if (Files.isRegularFile(f)) {
                for (String line : Files.readAllLines(f)) {
                    String s = line.trim();
                    if (!s.isEmpty()) {
                        ids.add(s);
                    }
                }
            }
        } catch (IOException e) {
            Blockrooms.LOGGER.warn("DimensionResourcePack: failed to read state file", e);
        }
        return ids;
    }

    private static void saveState() {
        try {
            Files.write(stateFile(), ENABLED_BY_MOD);
        } catch (IOException e) {
            Blockrooms.LOGGER.warn("DimensionResourcePack: failed to write state file", e);
        }
    }
}
