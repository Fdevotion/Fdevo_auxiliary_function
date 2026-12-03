package com.fdevo.aux.fsa.client;

import net.minecraft.world.inventory.Slot;

/**
 * 由 ContainerScreenLockMixin 实现：给热键/测试读当前鼠标悬停的槽位，以及界面左上角坐标。
 *
 * <p>放在 client 包里而不是 mixin 包，避免被 Mixin 当作 mixin 类直接引用而报错。</p>
 */
public interface ContainerScreenAccess {
    /** 当前鼠标指着的槽位，没指着就是 null。 */
    Slot fsa$hoveredSlot();

    /** 界面左上角（GUI 缩放后的坐标），用来把槽位坐标换算成点击坐标。 */
    int fsa$guiLeft();

    int fsa$guiTop();
}
