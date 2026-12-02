package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.FdevoDebug;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 禁用存档加载图标（进存档的那一屏）：原版在屏幕中部画「加载地形中…」文字 + 进度条，
 * 上面还有一块区块状态图（中间那个图标）。
 *
 * <p>开关打开后：区块图和文字都不画，只留**屏幕最下方**一根白色细进度条
 * （左右各留约 1/10 屏宽，样式贴近玩家给的示意框）。</p>
 */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin {

    @Shadow
    private LevelLoadTracker loadTracker;

    @Shadow
    private float smoothedProgress;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void fdevo_aux$bottomBarOnly(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                         float partialTick, CallbackInfo ci) {
        if (!FdevoConfig.get().disableLoadingLogo) {
            return;
        }
        FdevoDebug.loadingScreenCancels++;
        ci.cancel();

        int width = graphics.guiWidth();
        int height = graphics.guiHeight();

        // 靠近屏幕底部的一根白色细进度条：左右各留约 1/10 屏宽
        int margin = Math.max(16, width / 10);
        int x0 = margin;
        int x1 = width - margin;
        int barHeight = 4;
        int y0 = height - 26;

        float progress = this.smoothedProgress;
        if (this.loadTracker != null && this.loadTracker.hasProgress()) {
            progress = Math.max(progress, this.loadTracker.serverProgress());
        }
        progress = Math.max(0.0f, Math.min(1.0f, progress));

        // 外框（白色细边）+ 半透明轨道 + 白色进度
        graphics.fill(x0 - 1, y0 - 1, x1 + 1, y0 + barHeight + 1, 0xFFFFFFFF);
        graphics.fill(x0, y0, x1, y0 + barHeight, 0x66000000);
        int filled = x0 + Math.round((x1 - x0) * progress);
        if (filled > x0) {
            graphics.fill(x0, y0, filled, y0 + barHeight, 0xFFFFFFFF);
        }
    }
}
