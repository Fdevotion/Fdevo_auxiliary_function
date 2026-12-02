package com.fdevo.aux.fsa.client;

import fi.dy.masa.malilib.gui.Message;
import fi.dy.masa.malilib.util.InfoUtils;

/**
 * 只在安装了 MaLiLib 时加载，避免无 MaLiLib 环境下的类加载错误。
 */
final class MalilibMessages {
    private MalilibMessages() {
    }

    static void show(String message, Object... args) {
        InfoUtils.showGuiOrInGameMessage(Message.MessageType.INFO, message, args);
    }

    static void showToggle(String name, boolean on) {
        InfoUtils.printBooleanConfigToggleMessage("§a" + name + "§r", on);
    }
}
