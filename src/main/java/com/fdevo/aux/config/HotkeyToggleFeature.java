package com.fdevo.aux.config;

import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.hotkeys.IHotkeyCallback;
import fi.dy.masa.malilib.hotkeys.IKeybind;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 功能热键：按下翻转对应的开关，并在动作栏提示「功能名：开启 / 关闭」。
 *
 * 没有直接用 malilib 的 KeyCallbackToggleBooleanConfigWithMessage：它拼提示时用的是
 * 配置的 prettyName（未翻译，界面上会看到 "Fdevo_aux.config.coord_hud" 这种原始键），
 * 这里改成我们自己带语言键的提示。
 */
public final class HotkeyToggleFeature implements IHotkeyCallback {

    private final ConfigBoolean config;
    private final String messageKey;

    public HotkeyToggleFeature(ConfigBoolean config, String messageKey) {
        this.config = config;
        this.messageKey = messageKey;
    }

    @Override
    public boolean onKeyAction(KeyAction action, IKeybind keybind) {
        if (action != KeyAction.PRESS) {
            return false;
        }
        boolean value = !this.config.getBooleanValue();
        this.config.setBooleanValue(value);

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendOverlayMessage(Component.translatable("fdevo_aux.message.toggled",
                    Component.translatable(this.messageKey),
                    Component.translatable(value ? "fdevo_aux.state.on" : "fdevo_aux.state.off")));
        }
        return true;
    }
}
