package com.fdevo.aux.config;

import com.mojang.blaze3d.platform.InputConstants; // noqa: 保留给未来键名扩展
import fi.dy.masa.malilib.hotkeys.IHotkeyCallback;
import fi.dy.masa.malilib.hotkeys.IKeybind;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 「打开投影容器」的快捷键回调（默认鼠标中键）。
 *
 * <p>准星对着投影里的容器时，把 FCA（Fdevo Carpet Addition）的投影容器界面打开：
 * ——界面按容器类型画出格子，左键点一格就把它记成 {@code /fsa replace} 的「被替换物」。</p>
 *
 * <p>FCA 不是本模组的编译期依赖（FAF 只是 suggests FCA），所以这里用反射调用
 * {@code com.fdevo.carpetaddition.client.FcaProjectionApi#openTargetedContainer()}。</p>
 */
public class HotkeyOpenProjectedContainer implements IHotkeyCallback {

    private static final String API_CLASS = "com.fdevo.carpetaddition.client.FcaProjectionApi";

    @Override
    public boolean onKeyAction(KeyAction action, IKeybind key) {
        if (action != KeyAction.PRESS) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null) {
            return false;
        }
        // 已经有界面开着时（背包、聊天、我们的配置界面）不抢键
        if (minecraft.gui.screen() != null) {
            return false;
        }
        try {
            Class<?> api = Class.forName(API_CLASS);
            Object opened = api.getMethod("openTargetedContainer").invoke(null);
            return Boolean.TRUE.equals(opened);
        } catch (ClassNotFoundException e) {
            minecraft.player.sendSystemMessage(Component.literal(
                    "[faf] 没找到 FCA（fdevo-carpet-addition），装好才能打开投影容器"));
            return false;
        } catch (Throwable t) {
            minecraft.player.sendSystemMessage(Component.literal(
                    "[faf] 打开投影容器失败：" + t.getClass().getSimpleName() + " " + t.getMessage()));
            return false;
        }
    }

    /**
     * 默认键：鼠标中键。
     *
     * <p>malilib 的键名不是原版那套 {@code key.mouse.middle}，而是它自己的扫描码名
     * （见 {@code fi.dy.masa.malilib.util.input.ScanCodes}：{@code MOUSE_LEFT} /
     * {@code MOUSE_MIDDLE} / {@code MOUSE_RIGHT} / ...）。用原版名字会被解析成空绑定。</p>
     */
    public static final String DEFAULT_KEY = "MOUSE_MIDDLE";
}
