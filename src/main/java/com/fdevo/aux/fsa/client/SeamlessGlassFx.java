package com.fdevo.aux.fsa.client;

import com.example.seamlessglass.GlassLook;
import com.example.seamlessglass.SeamlessGlassModel;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;

/**
 * 无缝彩色玻璃：把玻璃 / 染色玻璃 / 玻璃板的烘焙模型包一层「无边框 + 邻色渐变」的模型。
 *
 * <p>只在资源包重载（模型烘焙）时生效，所以切换开关会主动触发一次 {@link Minecraft#reloadResourcePacks()}。
 * 模型生成逻辑沿用 seamlessglass 的实现（包内 libs/seamlessglass-core-1.0.0.jar）。
 */
public final class SeamlessGlassFx {
    private static final Identifier SPRITE = Identifier.fromNamespaceAndPath("seamlessglass", "block/seamless_glass");

    private SeamlessGlassFx() {
    }

    public static void init() {
        ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake()
                .register(ModelModifier.WRAP_LAST_PHASE, SeamlessGlassFx::wrap));
    }

    private static BlockStateModel wrap(BlockStateModel model, ModelModifier.AfterBakeBlock.Context context) {
        if (!FsaConfigs.SEAMLESS_GLASS.getBooleanValue()) {
            return model;
        }
        GlassLook look = GlassLook.of(context.state());
        if (look == null) {
            return model;
        }
        Material.Baked baked = context.baker().materials()
                .get(new Material(SPRITE), () -> "seamless_glass");
        return new SeamlessGlassModel(model, look, baked);
    }

    /** 切换配置后重载一次资源包，让模型重新烘焙。 */
    public static void refresh() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) {
            return; // 还没进世界，下次进世界自然会用新值烘焙
        }
        minecraft.reloadResourcePacks();
    }
}
