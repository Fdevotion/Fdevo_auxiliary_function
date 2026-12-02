package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.LockedSlots;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 服务端拦截：被锁定的玩家物品栏槽位不接受普通点击/拖动/丢弃/快捷移动。
 */
@Mixin(AbstractContainerMenu.class)
public class AbstractContainerMenuMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void fsa$blockLockedSlot(int slotId, int button, ContainerInput type, Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer && LockedSlots.blocksClick(serverPlayer, slotId)) {
            ci.cancel();
        }
    }
}
