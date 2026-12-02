package com.fdevo.aux.config;

import com.fdevo.aux.gui.FdevoConfigScreen;
import fi.dy.masa.malilib.hotkeys.IHotkeyCallback;
import fi.dy.masa.malilib.hotkeys.IKeybind;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * 「打开配置界面」的组合键回调：默认 F + C。
 * 已经在配置界面里就关掉它，否则从不带界面的状态打开。
 */
public class HotkeyOpenConfig implements IHotkeyCallback {

    @Override
    public boolean onKeyAction(KeyAction action, IKeybind key) {
        if (action != KeyAction.PRESS) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return false;
        }

        Screen current = mc.gui.screen();

        if (current instanceof FdevoConfigScreen) {
            mc.setScreenAndShow(null);
            return true;
        }
        if (current == null) {
            mc.setScreenAndShow(new FdevoConfigScreen(null));
            return true;
        }
        return false;
    }
}
