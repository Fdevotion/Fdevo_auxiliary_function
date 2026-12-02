package com.fdevo.aux.client;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.config.SplashCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.texture.CubeMapTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * 启动画面「全景」模式：用一整套立方体贴图渲染天空盒，镜头缓慢环视，而不是一张一张翻图。
 *
 * <p>贴图基准名是 {@link #BASE}，实际读的是 {@code panorama_0.png … panorama_5.png}。
 * 注意文件名和六个面是**错开**的：原版 {@code CubeMapTexture} 用
 * {@code _1, _3, _5, _4, _0, _2} 的顺序对应 +X, -X, +Y, -Y, +Z, -Z 六个面，
 * 所以不能按编号顺序自己拼——直接交给原版的立方体贴图实现最稳。</p>
 *
 * <p>渲染时机和原版标题界面一样：在 {@code GuiRenderer.render()} 的最开头把自己的立方体画进主渲染目标，
 * 之后 GUI（进度条）再画在它上面。加载界面自己的 mixin 只负责「请求渲染 + 画进度条」。
 * 请求带 100ms 有效期：加载界面一消失（不再每帧请求），全景立刻停，不会漏到标题界面上。</p>
 */
public final class SplashPanorama {

    /** 内置全景的贴图基准名：{@code assets/fdevo_aux/textures/gui/splash/cozy/panorama_0..5.png}。 */
    public static final Identifier BASE =
            Identifier.fromNamespaceAndPath("fdevo_aux", "textures/gui/splash/cozy/panorama");

    /** 多久没有新的请求就认为加载界面已经没了（正常情况下每帧都会请求）。 */
    private static final long STALE_NANOS = 100_000_000L;

    /** 和原版标题界面一样的俯仰角：稍微往下看一点，地平线不会卡在正中间。 */
    private static final float TILT_X = 10.0f;

    private static CubeMap cubeMap;
    private static boolean requested;
    private static boolean failed;
    private static long lastRequestNanos;
    private static float spin;
    /** 连续失败次数：前几帧贴图可能还没传上去，多给几次机会再判定「用不了」。 */
    private static int failures;

    private SplashPanorama() {
    }

    /** 加载界面每帧调用：登记「这一帧要全景」，并给出旋转角度（度）。 */
    public static void request(float spinDegrees) {
        spin = spinDegrees;
        requested = true;
        lastRequestNanos = System.nanoTime();
    }

    /** 不再需要全景（关掉开关、换成图片素材）。 */
    public static void clear() {
        requested = false;
    }

    public static boolean active() {
        return requested;
    }

    public static boolean failed() {
        return failed;
    }

    /** 立方体贴图有没有建起来（贴图缺失时会一直建不起来）。 */
    public static boolean created() {
        return cubeMap != null;
    }

    public static float spin() {
        return spin;
    }

    /** 由 {@code GuiRendererMixin} 每帧在 GUI 绘制最开始调用。 */
    public static void render() {
        if (!requested) {
            return;
        }
        if (System.nanoTime() - lastRequestNanos > STALE_NANOS) {
            requested = false;
            return;
        }
        try {
            if (cubeMap == null) {
                createCubeMap();
            }
            cubeMap.render(TILT_X, spin);
            failures = 0;
        } catch (Throwable t) {
            if (failures++ < 3) {
                // 头几帧贴图/渲染状态还没就绪，下一帧再试，别急着交回原版
                FdevoAux.LOGGER.debug("[fdevo_aux] 启动画面全景这一帧没画成，稍后重试（{}）", failures, t);
                return;
            }
            // 渲染管线不吃就直接停手：交回原版加载界面，总比黑屏好
            requested = false;
            failed = true;
            FdevoAux.LOGGER.error("[fdevo_aux] 启动画面全景渲染失败，已退回原版加载界面", t);
        }
    }

    /** 预热做过了就不再做（每次启动只做一次）。 */
    private static boolean warmedUp;

    /**
     * 预热：把立方体贴图传到显存、并触发一次真正渲染把渲染管线编译掉。
     *
     * <p>为什么不在用到的那一帧再建：实测第一次 {@code cubeMap.render} 要 100ms 以上
     * （6 张立方体贴图上传 + PANORAMA 管线编译），正好落在加载界面刚开始动的那一帧，
     * 表现就是「开头卡一下」。这里在客户端 tick 里提前做掉，卡顿留在「窗口还没画东西」的时候。</p>
     *
     * <p>失败无所谓：GL 上下文没好、目标缓冲没绑好都可能抛异常，这一帧就当没预热成功，
     * 后面照旧走懒加载那条路（{@link #render()} 里还会再试）。</p>
     */
    public static void warmUpIfNeeded(Minecraft mc) {
        if (warmedUp || failed) {
            return;
        }
        FdevoConfig cfg = FdevoConfig.get();
        if (!cfg.customSplash || !SplashCatalog.isPanorama(cfg.splashPath)) {
            return;
        }
        warmedUp = true;
        try {
            long t0 = System.nanoTime();
            if (cubeMap == null) {
                createCubeMap();
            }
            cubeMap.render(TILT_X, 0.0f);
            FdevoAux.LOGGER.info("[fdevo_aux] 启动画面全景预热完成（{}ms）",
                    (System.nanoTime() - t0) / 1_000_000L);
        } catch (Throwable t) {
            FdevoAux.LOGGER.debug("[fdevo_aux] 全景预热这一 tick 没成功，稍后照常懒加载", t);
        }
    }

    /**
     * 建立方体并登记贴图。
     *
     * <p>这里**不能**用 {@code CubeMap.registerTextures()}：它只把贴图放进表里、不加载，
     * 而原版是靠构造时机赶在资源重载之前才让贴图被重载流程上传的。我们是懒加载，
     * 早就错过重载了，于是 {@code getTextureView()} 会抛
     * {@code IllegalStateException: Texture view does not exist}。
     * 改用 {@code registerAndLoad()}：登记后立刻同步上传，这一帧就能画；
     * 之后每次资源重载它会作为 ReloadableTexture 自动重新加载。</p>
     */
    private static void createCubeMap() {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        textures.registerAndLoad(BASE, new CubeMapTexture(BASE));
        cubeMap = new CubeMap(BASE);
        FdevoAux.LOGGER.info("[fdevo_aux] 启动画面全景贴图已登记并上传：{}", BASE);
    }
}
