package com.fdevo.aux;

import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.feature.AutoReplant;
import com.fdevo.aux.fsa.FsaEntry;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FdevoAux implements ModInitializer {

    public static final String MOD_ID = "fdevo_aux";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        FdevoConfig.get();
        AutoReplant.register();

        // 从「生存助手」移植进来的部分（物品整理 / 槽位锁 / 落地保护 / 聊天提示 / 扫地机）
        FsaEntry.init();

        LOGGER.info("[fdevo_aux] common initialized, config = {}", FdevoConfig.file());
    }
}
