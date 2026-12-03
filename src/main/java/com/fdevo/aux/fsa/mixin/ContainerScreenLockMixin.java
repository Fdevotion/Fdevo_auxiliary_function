package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.Fsa;

import com.fdevo.aux.fsa.client.ContainerScreenAccess;
import com.fdevo.aux.fsa.client.FsaConfigs;
import com.fdevo.aux.fsa.client.LockMode;
import com.fdevo.aux.fsa.client.LockedSlotsClient;
import com.fdevo.aux.fsa.client.MalilibInit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 容器界面里的两件事：
 * <ol>
 *   <li>给锁定的玩家物品栏槽位画标记，并把 hoveredSlot 暴露给锁定热键；</li>
 *   <li>在这层再转发一次「绑定的快捷键」——malilib 的热键派发在个别界面里可能被吞掉，
 *       这里直接看按下的是不是我们绑的键，保证按了就有反应。</li>
 * </ol>
 *
 * <p>整理不再在界面上画按钮，只保留按键触发。</p>
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenLockMixin implements ContainerScreenAccess {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    protected int imageWidth;
    @Shadow
    protected Slot hoveredSlot;

    @Override
    public Slot fsa$hoveredSlot() {
        return this.hoveredSlot;
    }

    @Override
    public int fsa$guiLeft() {
        return this.leftPos;
    }

    @Override
    public int fsa$guiTop() {
        return this.topPos;
    }

    private boolean fsa$isSupportedScreen() {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        return screen.getMenu() instanceof InventoryMenu || screen.getMenu() instanceof ChestMenu
                || screen instanceof CreativeModeInventoryScreen;
    }

    private Slot fsa$slotAt(double mouseX, double mouseY) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        for (Slot slot : screen.getMenu().slots) {
            int x = this.leftPos + slot.x;
            int y = this.topPos + slot.y;
            if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) {
                return slot;
            }
        }
        return null;
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void fsa$screenHotkey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (!this.fsa$isSupportedScreen()) {
            return;
        }
        if (MalilibInit.handleScreenKey(event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void fsa$clickLock(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!this.fsa$isSupportedScreen()) {
            return;
        }
        if (event.button() != 0 && event.button() != 1) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (FsaConfigs.ENABLE_LOCKING.getBooleanValue() && LockMode.isActive()) {
            Slot target = this.fsa$slotAt(event.x(), event.y());
            if (target != null && mc.player != null && target.container == mc.player.getInventory()) {
                int index = target.getContainerSlot();
                if (index >= 0 && index < 36) {
                    // 和热键走同一套逻辑（客户端先改 + 通知服务端 + 动作栏提示）
                    MalilibInit.toggleLockAt(index);
                }
                // 点到自己物品栏的槽位：这一下只用来锁定/解锁，不再搬物品
                cir.setReturnValue(true);
            }
            // 点到别的槽位（箱子那半、合成格）就放行，保持界面原本的手感
            return;
        }

        // 客户端也拦截锁定槽位的点击，避免服务端拒绝后客户端短暂显示物品被拿走
        if (FsaConfigs.ENABLE_LOCKING.getBooleanValue() && mc.player != null && this.hoveredSlot != null
                && this.hoveredSlot.container == mc.player.getInventory()
                && LockedSlotsClient.isLocked(this.hoveredSlot.getContainerSlot())) {
            Fsa.LOGGER.info(
                    "FSA client blocked locked slot click index={}", this.hoveredSlot.getContainerSlot());
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void fsa$drawSlotLock(GuiGraphicsExtractor ctx, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!this.fsa$isSupportedScreen() || mc.player == null
                || !FsaConfigs.ENABLE_LOCKING.getBooleanValue()
                || slot.container != mc.player.getInventory()) {
            return;
        }
        int index = slot.getContainerSlot();
        // extractSlot 在 extractContents 已经平移到 GUI 左上角后的坐标系中调用，
        // 因此这里只需要槽位局部坐标，不能再加 leftPos/topPos。
        int x = slot.x;
        int y = slot.y;
        if (LockMode.isActive()) {
            // 点选模式：给所有可锁槽位画红框（不受「显示槽位锁」影响，进模式就一定看得见）
            ctx.outline(x, y, 16, 16, 0xFFFF5555);
        }
        if (LockedSlotsClient.isLocked(index)) {
            // 已锁定的槽位：铺半透明红底。这一针打在 extractSlot 的 HEAD，
            // 槽位底图已经画完、物品还没画，所以物品会盖在红色之上（这就是要的效果）。
            ctx.fill(x, y, x + 16, y + 16, 0x88FF5555);
            // 点选模式下、或「显示槽位锁」开着时，再描一圈更亮的红边
            if (LockMode.isActive() || FsaConfigs.SHOW_SLOT_LOCKS.getBooleanValue()) {
                ctx.outline(x, y, 16, 16, 0xFFFF3030);
            }
        }
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void fsa$exitLockMode(CallbackInfo ci) {
        LockMode.setActive(false);
    }
}
