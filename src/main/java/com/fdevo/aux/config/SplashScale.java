package com.fdevo.aux.config;

import fi.dy.masa.malilib.config.IConfigOptionListEntry;
import fi.dy.masa.malilib.util.StringUtils;

/**
 * 自定义启动画面的缩放方式。
 *
 * <ul>
 *     <li>{@code cover}：等比放大到盖住整屏，多出来的部分裁掉（默认，最像视频全屏）。</li>
 *     <li>{@code contain}：等比缩到整张图都看得见，四周留黑边（竖图/宽图不被裁）。</li>
 *     <li>{@code stretch}：不保持比例，直接拉满整屏（会变形，但一定铺满）。</li>
 * </ul>
 */
public enum SplashScale implements IConfigOptionListEntry {
    COVER("cover"),
    CONTAIN("contain"),
    STRETCH("stretch");

    private final String id;

    SplashScale(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    public static SplashScale fromId(String id) {
        if (id != null) {
            for (SplashScale value : values()) {
                if (value.id.equalsIgnoreCase(id.trim())) {
                    return value;
                }
            }
        }
        return COVER;
    }

    @Override
    public String getStringValue() {
        return this.id;
    }

    @Override
    public String getDisplayName() {
        return StringUtils.translate("fdevo_aux.splash_scale." + this.id);
    }

    @Override
    public IConfigOptionListEntry cycle(boolean forward) {
        SplashScale[] values = values();
        return values[Math.floorMod(this.ordinal() + (forward ? 1 : -1), values.length)];
    }

    @Override
    public IConfigOptionListEntry fromString(String value) {
        return fromId(value);
    }
}
