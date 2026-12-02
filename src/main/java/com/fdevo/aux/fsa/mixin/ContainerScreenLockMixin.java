package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.Fsa;

import com.fdevo.aux.fsa.client.ContainerScreenAccess;
import com.fdevo.aux.fsa.client.FsaConfigs;
import com.fdevo.aux.fsa.client.LockMode;
import com.fdevo.aux.fsa.client.LockedSlotsClient;
import com.fdevo.aux.fsa.client.FsaClientNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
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
 * 容器界面里给锁定的玩家物品栏槽位画标记，并暴露 hoveredSlot 给锁定热键使用。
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

    private int fsa$sortX() {
        int x = this.leftPos + this.imageWidth + 4;
        int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        if (x + 24 > screenWidth - 2) {
            x = this.leftPos + this.imageWidth - 26;
        }
        return Math.max(2, x);
    }

    private int fsa$sortY() {
        return Math.max(2, this.topPos + 4);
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

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void fsa$clickSort(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!this.fsa$isSupportedScreen()) {
            return;
        }
        if (event.button() != 0 && event.button() != 1) {
            return;
        }
        int x = this.fsa$sortX();
        int y = this.fsa$sortY();
        if (FsaConfigs.ENABLE_SORTING.getBooleanValue()
                && event.x() >= x && event.x() < x + 24 && event.y() >= y && event.y() < y + 18) {
            com.fdevo.aux.fsa.Fsa.LOGGER.info(
                    "FSA container sort button clicked b={} at ({}, {})", event.button(), event.x(), event.y());
            FsaClientNet.sendSortInventory();
            cir.setReturnValue(true);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (FsaConfigs.ENABLE_LOCKING.getBooleanValue() && LockMode.isActive()) {
            Slot target = this.fsa$slotAt(event.x(), event.y());
            if (target != null && mc.player != null && target.container == mc.player.getInventory()) {
                int index = target.getContainerSlot();
                if (index >= 0 && index < 36) {
                    boolean locked = !LockedSlotsClient.isLocked(index);
                    LockedSlotsClient.setLocked(index, locked);
                    FsaClientNet.sendLockSlot(index, locked);
                }
            }
            // 锁定选择模式下不再触发普通槽位点击
            cir.setReturnValue(true);
            return;
        }

        // 客户端也拦截锁定槽位的点击，避免服务端拒绝后客户端短暂显示物品被拿走
        if (FsaConfigs.ENABLE_LOCKING.getBooleanValue() && mc.player != null && this.hoveredSlot != null
                && this.hoveredSlot.container == mc.player.getInventory()
                && LockedSlotsClient.isLocked(this.hoveredSlot.getContainerSlot())) {
            com.fdevo.aux.fsa.Fsa.LOGGER.info(
                    "FSA client blocked locked slot click index={}", this.hoveredSlot.getContainerSlot());
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void fsa$drawSlotLock(GuiGraphicsExtractor ctx, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!this.fsa$isSupportedScreen() || mc.player == null
                || !FsaConfigs.ENABLE_LOCKING.getBooleanValue()
                || !FsaConfigs.SHOW_SLOT_LOCKS.getBooleanValue()
                || slot.container != mc.player.getInventory()) {
            return;
        }
        int index = slot.getContainerSlot();
        // extractSlot 在 extractContents 已经平移到 GUI 左上角后的坐标系中调用，
        // 因此这里只需要槽位局部坐标，不能再加 leftPos/topPos。
        int x = slot.x;
        int y = slot.y;
        if (LockMode.isActive()) {
            // 选择模式：给所有可锁槽位画红色框
            ctx.outline(x, y, 16, 16, 0xFFFF5555);
        }
        if (LockedSlotsClient.isLocked(index)) {
            // 已锁定槽位覆盖半透明红色；物品会在该方法后续绘制到红色之上
            ctx.fill(x, y, x + 16, y + 16, 0x88FF5555);
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void fsa$drawLockedSlots(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float partialTick,
                                     CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!this.fsa$isSupportedScreen() || mc.player == null
                || !FsaConfigs.ENABLE_SORTING.getBooleanValue()) {
            return;
        }

        int bx = this.fsa$sortX();
        int by = this.fsa$sortY();
        boolean hovered = mouseX >= bx && mouseX < bx + 24 && mouseY >= by && mouseY < by + 18;
        ctx.fill(bx, by, bx + 24, by + 18, hovered ? 0xFF6A6A6A : 0xFF4A4A4A);
        ctx.fill(bx, by, bx + 24, by + 1, 0xFFAAAAAA);
        ctx.fill(bx, by + 17, bx + 24, by + 18, 0xFF2A2A2A);
        ctx.fill(bx + 5, by + 4, bx + 19, by + 6, 0xFFE0E0E0);
        ctx.fill(bx + 5, by + 9, bx + 16, by + 11, 0xFFE0E0E0);
        ctx.fill(bx + 5, by + 14, bx + 13, by + 16, 0xFFE0E0E0);
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void fsa$exitLockMode(CallbackInfo ci) {
        LockMode.setActive(false);
    }
}
