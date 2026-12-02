package com.fdevo.aux.fsa.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * 替换工具增强：
 * - 普通方块的工具切换完全交给 Tweakeroo 的自动替换工具；
 * - 只有当前选中的镐子带精准采集、且目标方块是深板岩时，
 *   才自动换成快捷栏里最好的非精准采集镐子。
 */
public final class AutoToolSwitch {
    private static boolean enabled = true;

    private AutoToolSwitch() {
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoToolSwitch::tick);
    }

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    private static void tick(Minecraft mc) {
        if (!enabled) {
            return;
        }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            return;
        }
        if (mc.gui != null && mc.gui.screen() != null) {
            return;
        }
        if (!mc.options.keyAttack.isDown()) {
            return;
        }

        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult blockHit)) {
            return;
        }

        BlockPos pos = blockHit.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        if (!state.is(Blocks.DEEPSLATE)) {
            // 其他方块交给 Tweakeroo 处理
            return;
        }

        Inventory inventory = mc.player.getInventory();
        int current = inventory.getSelectedSlot();
        ItemStack held = inventory.getItem(current);
        if (!held.is(ItemTags.PICKAXES) || !hasSilkTouch(held)) {
            // 当前不是精准采集镐：不干预 Tweakeroo 的选择
            return;
        }

        int best = findPickaxe(inventory, state, false);
        if (best < 0 || best == current) {
            return;
        }

        inventory.setSelectedSlot(best);
        if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundSetCarriedItemPacket(best));
        }
    }

    /**
     * @param silk true = 需要精准采集，false = 需要非精准采集，null = 不限制附魔
     * @return 最合适的快捷栏槽位；没有符合条件的镐子时返回 -1
     */
    private static int findPickaxe(Inventory inventory, BlockState state, Boolean silk) {
        int bestSlot = -1;
        float bestSpeed = -1.0F;

        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !stack.is(ItemTags.PICKAXES)) {
                continue;
            }
            // 避免选到等级不够、挖了也不掉落的镐子（例如用木镐挖深板岩）
            if (!stack.isCorrectToolForDrops(state)) {
                continue;
            }
            boolean hasSilk = hasSilkTouch(stack);
            if (silk != null && silk != hasSilk) {
                continue;
            }
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private static boolean hasSilkTouch(ItemStack stack) {
        ItemEnchantments enchantments = stack.getEnchantments();
        for (var holder : enchantments.keySet()) {
            if (holder.is(Enchantments.SILK_TOUCH)) {
                return true;
            }
        }
        return false;
    }
}
