package com.fdevo.aux.fsa.client;

/**
 * 锁定选择模式：按 L 进入，槽位显示红色框；点击某个玩家物品栏槽位即可锁定/解锁。
 */
public final class LockMode {
    private static boolean active;

    private LockMode() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean value) {
        active = value;
    }

    public static void toggle() {
        active = !active;
    }
}
