package com.fdevo.aux.fsa.client;

import net.minecraft.world.inventory.Slot;

/**
 * 由 ContainerScreenLockMixin 实现，用于读取当前悬停的槽位。
 * 放在 client 包而不是 mixin 包，避免被 Mixin 当作 mixin 类直接引用而报错。
 */
public interface ContainerScreenAccess {
    Slot fsa$hoveredSlot();
}
