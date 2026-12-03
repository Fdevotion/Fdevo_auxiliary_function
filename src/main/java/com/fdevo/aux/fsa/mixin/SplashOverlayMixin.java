package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.client.SplashArt;
import com.fdevo.aux.client.SplashPanorama;
import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.FdevoDebug;
import com.fdevo.aux.config.SplashCatalog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.resources.Identifier;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自定义启动画面：在原生加载界面「下面」垫一层自己的图/全景。
 *
 * <p>三条硬规矩（踩过坑，别改）：</p>
 * <ol>
 *   <li><b>不能 cancel</b>。原版 {@code extractRenderState} 除了画东西，还负责
 *       更新平滑进度 {@code currentProgress}（第 120 行）和淡出结束时
 *       {@code gui.setOverlay(null)}（第 125 行）。早先版本在 HEAD 直接 cancel，
 *       结果进度条永远不动、加载界面永远不撤 —— 玩家的原话是「一直卡在雪景，进不去游戏」。</li>
 *   <li><b>不能只劫持铺底色那次 fill</b>。那两次 fill（第 93、103 行）只在淡入/淡出阶段调用；
 *       稳定加载阶段走的是第 106 行「只改 clearColorOverride」的分支，根本没有 fill 可劫。
 *       所以必须在本方法 HEAD 自己垫一层。</li>
 *   <li>这层只管画，剩下的原版元素（进度条、Mojang 图标、淡入淡出的半透明遮罩）都还画在它上面。</li>
 * </ol>
 */
@Mixin(LoadingOverlay.class)
public abstract class SplashOverlayMixin {

    /** 本帧我们自己把整屏铺满了（全景或图片都算）。原版接着画底色会糊上一层红/白，所以要把它挡掉。 */
    private static boolean fdevo_aux$drewSplash;

    /**
     * 原版在淡入/淡出阶段会 fill 一层整屏底色（0xEF323D 等），画在我们这层之上 → 玩家看到「视频被红布盖住」。
     * 我们铺满时直接跳过这次 fill，只保留它自己的 Mojang 图标与进度条。
     */
    @Redirect(method = "extractRenderState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private void fdevo_aux$skipVanillaBackdrop(GuiGraphicsExtractor graphics,
                                               int x0, int y0, int x1, int y1, int color) {
        if (fdevo_aux$drewSplash && x1 >= graphics.guiWidth() && y1 >= graphics.guiHeight()) {
            return;
        }
        graphics.fill(x0, y0, x1, y1, color);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void fdevo_aux$splash(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                  float partialTick, CallbackInfo ci) {
        fdevo_aux$drewSplash = false;
        FdevoConfig cfg = FdevoConfig.get();
        if (!cfg.customSplash) {
            SplashPanorama.clear();
            return;
        }

        // ---- 内置全景：立方体贴图由 GuiRendererMixin 画在最底层，这里只维持「还在画」的信号 ----
        if (SplashCatalog.isPanorama(cfg.splashPath) && !SplashPanorama.failed()) {
            SplashArt.tickPanorama();
            SplashPanorama.request(SplashArt.panoramaSpin());
            FdevoDebug.splashDraws++;
            fdevo_aux$drewSplash = true;
            return;
        }
        SplashPanorama.clear();

        // ---- 图片 / gif / 帧序列：读不到就什么都不画，交给原版 ----
        SplashArt.reloadIfNeeded();
        if (!SplashArt.ready()) {
            // 还没解好（或文件读失败）：先铺一层深蓝底。
            // 直接 return 的话这一帧是纯黑/纯红的清屏色 —— 玩家看到的就是「启动先黑一下」。
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFF0B1B2B);
            fdevo_aux$drewSplash = true;
            return;
        }
        Identifier texture = SplashArt.currentTexture();
        if (texture == null) {
            return;
        }
        SplashArt.tick(cfg.splashFps);
        FdevoDebug.splashDraws++;

        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        int artW = Math.max(1, SplashArt.artWidth());
        int artH = Math.max(1, SplashArt.artHeight());
        String mode = cfg.splashScale;
        boolean contain = "contain".equals(mode);
        boolean stretch = "stretch".equals(mode);

        int drawW;
        int drawH;
        if (stretch) {
            drawW = screenW;
            drawH = screenH;
        } else {
            double fit = contain
                    ? Math.min((double) screenW / artW, (double) screenH / artH)
                    : Math.max((double) screenW / artW, (double) screenH / artH);
            drawW = Math.max(1, (int) Math.round(artW * fit));
            drawH = Math.max(1, (int) Math.round(artH * fit));
        }
        int drawX = (screenW - drawW) / 2;
        int drawY = (screenH - drawH) / 2;

        if (contain) {
            graphics.fill(0, 0, screenW, screenH, 0xFF000000);
        }
        // 参数顺序 (texture, x0, y0, x1, y1, u0, u1, v0, v1)：最后两个是终点坐标，不是宽高
        graphics.blit(texture, drawX, drawY, drawX + drawW, drawY + drawH, 0.0f, 1.0f, 0.0f, 1.0f);
        fdevo_aux$drewSplash = true;
    }

    /**
     * 官方图标（Mojang Studios 那两半 blit）的开关。
     *
     * <p>原版第 116、117 行各画一半 logo，这里按 {@code splashLogo} 决定放不放行：
     * 关掉之后启动画面就是干净的整屏图/全景，只剩底部的进度条。</p>
     */
    @Redirect(method = "extractRenderState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
    private void fdevo_aux$logo(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture,
                                int x, int y, float u, float v, int width, int height,
                                int srcWidth, int srcHeight, int textureWidth, int textureHeight, int color) {
        if (!FdevoConfig.get().splashLogo) {
            return;
        }
        FdevoDebug.logoDraws++;
        graphics.blit(pipeline, texture, x, y, u, v, width, height,
                srcWidth, srcHeight, textureWidth, textureHeight, color);
    }
}
