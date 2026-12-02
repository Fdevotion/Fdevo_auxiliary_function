package com.fdevo.aux.compat;

import com.fdevo.aux.gui.FdevoConfigScreen;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu 是可选的（fabric.mod.json 里只写 suggests）：
 * 装了就能在模组菜单里点开配置，没装也不影响模组本身。
 */
public class ModMenuIntegration implements ModMenuApi {

    @Override
    public com.terraformersmc.modmenu.api.ConfigScreenFactory<?> getModConfigScreenFactory() {
        return FdevoConfigScreen::new;
    }
}
