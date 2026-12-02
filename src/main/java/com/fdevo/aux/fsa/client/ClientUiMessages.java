package com.fdevo.aux.fsa.client;

import net.fabricmc.loader.api.FabricLoader;

/**
 * 统一的提示出口：优先显示在快捷栏上方（MaLiLib 的 in-game message），不刷聊天栏。
 */
public final class ClientUiMessages {
    private ClientUiMessages() {
    }

    public static void show(String message, Object... args) {
        if (FabricLoader.getInstance().isModLoaded("malilib")) {
            MalilibMessages.show(message, args);
        }
    }

    public static void showToggle(String name, boolean on) {
        if (FabricLoader.getInstance().isModLoaded("malilib")) {
            MalilibMessages.showToggle(name, on);
        }
    }
}
