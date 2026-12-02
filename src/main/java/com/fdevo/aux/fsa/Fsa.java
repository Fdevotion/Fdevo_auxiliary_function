package com.fdevo.aux.fsa;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * 从「生存助手」（FSA）移植进来的这一部分的公共常量。
 *
 * <p>原模组是独立的 fdevo-survival-assistant；移植后统一用本模组的 mod id，
 * 数据目录也收到 <code>config/fdevo_aux/</code> 下面（配置界面见 {@code FdevoConfigScreen}）。
 */
public final class Fsa {

    /** 本模组的 id（移植后统一用它，networking / 配置 key 都靠它）。 */
    public static final String MOD_ID = "fdevo_aux";

    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private Fsa() {
    }

    /** 移植部分自己用的数据目录（扫地机名单 / 槽位锁 / 聊天配置）。 */
    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
    }

    /** 物品 id 是否真实存在（用于过滤用户手填的名单）。 */
    public static boolean itemExists(String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        try {
            Identifier identifier = Identifier.tryParse(id);
            return identifier != null && BuiltInRegistries.ITEM.getOptional(identifier).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
