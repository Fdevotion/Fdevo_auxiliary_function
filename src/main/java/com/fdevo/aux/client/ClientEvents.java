package com.fdevo.aux.client;

import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.MaLiConfigs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

public final class ClientEvents {

    private ClientEvents() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ClientEvents::onEndTick);
    }

    private static void onEndTick(Minecraft mc) {
        // 优化：关闭云层（记住原值，关掉时还原）
        CloudController.onEndTick(mc);
        // 界面里改过的值 → 同步进 FdevoConfig，并按 400ms 节流落盘
        MaLiConfigs.pollAndSync();
        FdevoConfig.flushPendingSave();
        // 全景：趁加载界面还没开始画，先把立方体贴图传上去、把管线编译掉，
        // 否则第一次画那一帧要卡 100ms 以上（玩家会觉得「开头卡一下」）
        SplashPanorama.warmUpIfNeeded(mc);
    }
}
