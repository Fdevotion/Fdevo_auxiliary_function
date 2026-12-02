package com.fdevo.aux.config;

/** 调试计数：给自动验收用来确认 mixin 真的被调用到了（Mixin 类里不能放非 private 成员，所以挪到这里）。 */
public final class FdevoDebug {

    /** 加载界面（LevelLoadingScreen）被我们接管绘制的次数。 */
    public static volatile int loadingScreenCancels;

    /** 自定义启动画面被画出来的次数。 */
    public static volatile int splashDraws;

    /** 加载遮罩（LoadingOverlay）被我们接管绘制的次数。 */
    public static volatile int loadingOverlayCancels;

    /** 官方 Mojang 图标被放行绘制的次数（关掉「显示官方图标」后应当不再增长）。 */
    public static volatile int logoDraws;

    private FdevoDebug() {
    }

    public static void reset() {
        loadingScreenCancels = 0;
        loadingOverlayCancels = 0;
        splashDraws = 0;
        logoDraws = 0;
    }
}
