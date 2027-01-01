package name.blockrooms.item.components;

import com.mojang.serialization.Codec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.ArrayList;
import java.util.List;

/** A FIFO of immutable stacks. The on-disk component is still a list of {id, count, components}. */
public record GunBowMagazine(List<ItemStackTemplate> items) {
    public static final GunBowMagazine EMPTY = new GunBowMagazine(List.of());
    public static final Codec<GunBowMagazine> CODEC = ItemStackTemplate.CODEC.listOf()
            .xmap(GunBowMagazine::fromSaved, GunBowMagazine::items);

    public GunBowMagazine {
        items = List.copyOf(items);
    }

    private static GunBowMagazine fromSaved(List<ItemStackTemplate> saved) {
        // Older guns may contain a valid codec count that exceeds this item's stack limit.
        List<ItemStackTemplate> stacks = new ArrayList<>(saved.size());
        for (ItemStackTemplate entry : saved) {
            splitInto(stacks, entry, stackLimit(entry.withCount(1).create()));
        }
        return new GunBowMagazine(stacks);
    }

    private static int stackLimit(ItemStack stack) {
        return stack.isStackable() ? Math.min(99, stack.getMaxStackSize()) : 1;
    }

    private static void splitInto(List<ItemStackTemplate> stacks, ItemStackTemplate entry, int limit) {
        for (int left = entry.count(); left > 0; left -= limit) {
            stacks.add(entry.withCount(Math.min(left, limit)));
        }
    }

    public GunBowMagazine load(ItemStack ammo) {
        if (ammo.isEmpty()) return this;
        List<ItemStackTemplate> stacks = new ArrayList<>(items);
        int limit = stackLimit(ammo);
        int remaining = ammo.getCount();
        // Only merge at the tail: loading A, B, A must never shoot A, A, B.
        if (limit > 1 && !stacks.isEmpty() && ItemStack.isSameItemSameComponents(ammo, stacks.getLast())) {
            ItemStackTemplate last = stacks.getLast();
            int merged = Math.min(limit - last.count(), remaining);
            stacks.set(stacks.size() - 1, last.withCount(last.count() + merged));
            remaining -= merged;
        }
        if (remaining > 0) splitInto(stacks, ItemStackTemplate.fromStack(ammo).withCount(remaining), limit);
        return new GunBowMagazine(stacks);
    }

    public ItemStack peek() {
        return items.isEmpty() ? ItemStack.EMPTY : items.getFirst().withCount(1).create();
    }

    public GunBowMagazine consumeOne() {
        if (items.isEmpty()) return this;
        List<ItemStackTemplate> stacks = new ArrayList<>(items);
        ItemStackTemplate first = stacks.getFirst();
        if (first.count() == 1) stacks.removeFirst();
        else stacks.set(0, first.withCount(first.count() - 1));
        return new GunBowMagazine(stacks);
    }
}
