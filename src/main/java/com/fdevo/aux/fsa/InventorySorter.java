package com.fdevo.aux.fsa;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 简单的服务端物品栏整理：只排序主背包 9–35，快捷栏 0–8 保持不动。
 * 被锁定的槽位留在原位，不参与收集/回填。
 */
public final class InventorySorter {
    private InventorySorter() {
    }

    public static void sort(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<Integer> freeSlots = new ArrayList<>();
        List<ItemStack> collected = new ArrayList<>();

        for (int slot = 9; slot < 36; slot++) {
            if (LockedSlots.isLocked(player, slot)) {
                continue;
            }
            freeSlots.add(slot);
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                collected.add(stack.copy());
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }

        if (freeSlots.isEmpty()) {
            return;
        }

        List<ItemStack> merged = merge(collected);
        Fsa.LOGGER.info("FSA sorter slots={} collected={} merged={} free={}",
                freeSlots.size(), collected.size(), merged.size(), freeSlots.size());
        merged.sort(Comparator
                .comparingInt(InventorySorter::categoryRank)
                .thenComparing((ItemStack stack) -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())
                .thenComparing(ItemStack::getCount, Comparator.reverseOrder()));

        int index = 0;
        for (ItemStack stack : merged) {
            int remaining = stack.getCount();
            while (remaining > 0 && index < freeSlots.size()) {
                int max = Math.max(1, stack.getItem().getDefaultMaxStackSize());
                int amount = Math.min(remaining, max);
                inventory.setItem(freeSlots.get(index++), stack.copyWithCount(amount));
                remaining -= amount;
            }
        }

        player.inventoryMenu.broadcastChanges();
        if (player.containerMenu != player.inventoryMenu) {
            player.containerMenu.broadcastChanges();
        }
    }

    private static int categoryRank(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof BlockItem) {
            return 0;
        }
        if (stack.getMaxDamage() > 0) {
            return 1;
        }
        if (stack.get(DataComponents.FOOD) != null) {
            return 2;
        }
        return 3;
    }

    private static List<ItemStack> merge(List<ItemStack> stacks) {
        List<ItemStack> result = new ArrayList<>();
        for (ItemStack source : stacks) {
            int remaining = source.getCount();
            for (ItemStack target : result) {
                if (remaining <= 0) {
                    break;
                }
                if (!ItemStack.isSameItemSameComponents(source, target)) {
                    continue;
                }
                int max = Math.max(1, target.getItem().getDefaultMaxStackSize());
                int room = max - target.getCount();
                if (room <= 0) {
                    continue;
                }
                int moved = Math.min(room, remaining);
                target.setCount(target.getCount() + moved);
                remaining -= moved;
            }
            while (remaining > 0) {
                int max = Math.max(1, source.getItem().getDefaultMaxStackSize());
                int amount = Math.min(max, remaining);
                result.add(source.copyWithCount(amount));
                remaining -= amount;
            }
        }
        return result;
    }
}
