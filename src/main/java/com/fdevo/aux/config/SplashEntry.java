package com.fdevo.aux.config;

import fi.dy.masa.malilib.config.IConfigOptionListEntry;
import fi.dy.masa.malilib.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 「启动画面」下拉框里的一个选项：{@code config/fdevo_aux/splash} 下的一个图片文件，
 * 或者一个装着编号图片的目录（当成帧序列播放）。
 *
 * <p>界面上的名字直接带上尺寸和帧数，这就是「选图时能预览」的落地方式：
 * 不用打开图片就知道它多大、是不是动图。选项对象由 {@link SplashCatalog} 每次扫描时重建，
 * 同一份扫描结果里是稳定实例（malilib 的下拉框靠 {@code cycle()} 逐个遍历）。</p>
 */
public final class SplashEntry implements IConfigOptionListEntry {

    /** 「不使用文件」：配合「自定义启动画面」总开关，关掉总开关时保持这个值。 */
    public static final SplashEntry NONE = new SplashEntry("", 0, 0, 0, false);

    private final String path;
    private final int width;
    private final int height;
    private final int frames;
    private final boolean usable;

    SplashEntry(String path, int width, int height, int frames, boolean usable) {
        this.path = path == null ? "" : path;
        this.width = width;
        this.height = height;
        this.frames = frames;
        this.usable = usable;
    }

    public String path() {
        return this.path;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    public int frames() {
        return this.frames;
    }

    public boolean usable() {
        return this.usable;
    }

    @Override
    public String getStringValue() {
        return this.path;
    }

    @Override
    public String getDisplayName() {
        if (this.path.isEmpty()) {
            return StringUtils.translate("fdevo_aux.splash.none");
        }
        if (SplashCatalog.isPanorama(this.path)) {
            return StringUtils.translate("fdevo_aux.splash.cozy");
        }
        if (SplashCatalog.isVideo(this.path)) {
            return StringUtils.translate("fdevo_aux.splash.video");
        }
        StringBuilder out = new StringBuilder(this.path);
        if (this.usable) {
            out.append(" · ").append(this.width).append('x').append(this.height);
            if (this.frames > 1) {
                out.append(" · ").append(this.frames).append(StringUtils.translate("fdevo_aux.splash.unit.frames"));
            }
        } else {
            out.append(" · ").append(StringUtils.translate("fdevo_aux.splash.broken"));
        }
        return out.toString();
    }

    @Override
    public List<String> getHoverText() {
        List<String> lines = new ArrayList<>();
        if (this.path.isEmpty()) {
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.none"));
            return lines;
        }
        if (SplashCatalog.isPanorama(this.path)) {
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.cozy"));
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.hint"));
            return lines;
        }
        if (SplashCatalog.isVideo(this.path)) {
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.video"));
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.hint"));
            return lines;
        }
        lines.add(StringUtils.translate("fdevo_aux.splash.hover.source"));
        lines.add("  " + this.path);
        if (this.usable) {
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.size") + " " + this.width + "x" + this.height);
            lines.add(StringUtils.translate("fdevo_aux.splash.hover.frames") + " " + this.frames);
        } else {
            lines.add(StringUtils.translate("fdevo_aux.splash.broken"));
        }
        lines.add(StringUtils.translate("fdevo_aux.splash.hover.hint"));
        return lines;
    }

    @Override
    public IConfigOptionListEntry cycle(boolean forward) {
        return SplashCatalog.cycle(this, forward);
    }

    @Override
    public IConfigOptionListEntry fromString(String value) {
        return SplashCatalog.byPath(value);
    }

    @Override
    public String toString() {
        return this.path;
    }
}
