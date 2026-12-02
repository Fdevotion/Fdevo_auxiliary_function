package com.fdevo.aux.feature;

import com.fdevo.aux.config.FdevoConfig;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * 自动补种：玩家破坏**成熟**作物后，若背包里有对应种子、且作物上方为空气，
 * 就地把作物种回去并消耗一个种子。创造模式不消耗。
 * 未成熟的作物不补种（被打掉就是打掉，不会凭空长回来）。
 */
public final class AutoReplant {

    private static final Map<Block, Item> SEEDS = new HashMap<>();

    static {
        SEEDS.put(Blocks.WHEAT, Items.WHEAT_SEEDS);
        SEEDS.put(Blocks.CARROTS, Items.CARROT);
        SEEDS.put(Blocks.POTATOES, Items.POTATO);
        SEEDS.put(Blocks.BEETROOTS, Items.BEETROOT_SEEDS);
        SEEDS.put(Blocks.NETHER_WART, Items.NETHER_WART);
    }

    private AutoReplant() {
    }

    public static void register() {
        PlayerBlockBreakEvents.AFTER.register(AutoReplant::afterBreak);
    }

    private static void afterBreak(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity) {
        FdevoConfig config = FdevoConfig.get();
        if (!config.autoReplant || player == null || level.isClientSide()) {
            return;
        }
        Block cropBlock = state.getBlock();
        Item seed = SEEDS.get(cropBlock);
        if (seed == null) {
            return;
        }
        if (!isHarvestable(state, cropBlock)) {
            return;
        }
        if (!level.getBlockState(pos.above()).isAir()) {
            return;
        }
        ItemStack seeds = findSeeds(player, seed);
        if (seeds.isEmpty()) {
            return;
        }
        level.setBlockAndUpdate(pos, cropBlock.defaultBlockState());
        if (!player.isCreative()) {
            seeds.shrink(1);
        }
    }

    private static boolean isHarvestable(BlockState state, Block cropBlock) {
        if (cropBlock instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        if (cropBlock == Blocks.NETHER_WART) {
            return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
        }
        return false;
    }

    private static ItemStack findSeeds(Player player, Item seed) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && stack.getItem() == seed) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
