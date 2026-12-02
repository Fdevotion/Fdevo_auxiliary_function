package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.SplashPanorama;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 启动画面全景的渲染挂点：原版 {@code GuiRenderer.render()} 一开始就在这个位置画标题界面的立方体贴图，
 * 我们借用同一个位置画自己的全景——这样它天然在 GUI 层级的最底层，进度条和文字都画在它上面。
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void fdevo_aux$splashPanorama(CallbackInfo ci) {
        SplashPanorama.render();
    }
}
