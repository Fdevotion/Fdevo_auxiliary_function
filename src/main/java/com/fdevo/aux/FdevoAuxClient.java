package com.fdevo.aux;

import com.fdevo.aux.client.ClientEvents;
import com.fdevo.aux.client.CloudController;
import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.MaLiConfigs;
import com.fdevo.aux.fsa.client.AutoLandingWater;
import com.fdevo.aux.fsa.client.AutoToolSwitch;
import com.fdevo.aux.fsa.client.ChunkViewClient;
import com.fdevo.aux.fsa.client.CustomChatMessages;
import com.fdevo.aux.fsa.client.FluidHighlight;
import com.fdevo.aux.fsa.client.FsaClientNet;
import com.fdevo.aux.fsa.client.MalilibInit;
import com.fdevo.aux.fsa.client.ObserverZoneClient;
import com.fdevo.aux.fsa.client.PlayerHighlight;
import com.fdevo.aux.fsa.client.SeamlessGlassFx;
import com.fdevo.aux.gui.FdevoConfigScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;

public class FdevoAuxClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // MaLiLib 是客户端库（mod 元数据里只写 suggests）：
        // 专用服务器上它不该出现，客户端缺它时也不能崩，所以先判再加载后面的类。
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("malilib")) {
            FdevoAux.LOGGER.error("[fdevo_aux] 没装 MaLiLib（modid: malilib），配置界面和全部客户端功能都不会启用。"
                    + "把 MaLiLib 放进 mods 文件夹即可。");
            return;
        }
        // 先读我们自己的 json（服务端逻辑只认这份数据），再灌进 malilib 的配置对象
        FdevoConfig.load();
        MaLiConfigs.pushFromModel();
        MaLiConfigs.register();

        // 启动时就登记进 malilib 的配置切换器：别的模组的配置界面里也能直接切到我们这一页
        FdevoConfigScreen.registerModInfo();

        ClientEvents.register();

        // ---- 从「生存助手」移植进来的客户端功能 ----
        FsaClientNet.init();
        AutoToolSwitch.init();
        PlayerHighlight.init();
        FluidHighlight.init();
        ObserverZoneClient.init();
        ChunkViewClient.init();
        SeamlessGlassFx.init();
        AutoLandingWater.init();
        CustomChatMessages.init();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
                FsaClientNet.requestSync();
                // 进服务器时把本地名单自动带过去（本地是空的就不覆盖服务器已有的名单）
                String whitelist = MaLiConfigs.SWEEPER_WHITELIST.getStringValue();
                String blacklist = MaLiConfigs.SWEEPER_BLACKLIST.getStringValue();
                if (!whitelist.isBlank() || !blacklist.isBlank()) {
                    FsaClientNet.sendSweeperFilter(whitelist, blacklist);
                }
            });
        MalilibInit.init();

        // 「关闭云层」如果上次是开着的，进游戏就立刻生效
        CloudController.apply(Minecraft.getInstance());

        // 退出游戏时补写一次配置：开关是 tick 里节流落盘的，
        // 快速退出（FastQuit）会跳过这段时间，不补写就会丢掉最后一刻改的值。
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING
                .register(client -> {
                    try {
                        MaLiConfigs.syncToModel();
                        FdevoConfig.save();
                    } catch (RuntimeException e) {
                        FdevoAux.LOGGER.warn("[fdevo_aux] 退出时保存配置失败：{}", e.toString());
                    }
                });

        FdevoAux.LOGGER.info("[fdevo_aux] client initialized (malilib {})", MaLiConfigs.MOD_ID);
    }
}
