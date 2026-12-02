package com.fdevo.aux.config;

import fi.dy.masa.malilib.config.IConfigOptionListEntry;
import fi.dy.masa.malilib.util.StringUtils;

/** 区块加载范围：显示强加载、弱加载，还是两个都显示。 */
public enum ChunkViewMode implements IConfigOptionListEntry {

    BOTH("both"),
    STRONG_ONLY("strong_only"),
    WEAK_ONLY("weak_only");

    private final String id;

    ChunkViewMode(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    public boolean showsStrong() {
        return this != WEAK_ONLY;
    }

    public boolean showsWeak() {
        return this != STRONG_ONLY;
    }

    public static ChunkViewMode fromId(String id) {
        for (ChunkViewMode mode : values()) {
            if (mode.id.equalsIgnoreCase(id)) {
                return mode;
            }
        }
        return BOTH;
    }

    @Override
    public String getStringValue() {
        return this.id;
    }

    @Override
    public String getDisplayName() {
        return StringUtils.translate("fdevo_aux.chunk_view_mode." + this.id);
    }

    @Override
    public IConfigOptionListEntry cycle(boolean forward) {
        int index = this.ordinal() + (forward ? 1 : -1);
        ChunkViewMode[] all = values();
        return all[(index % all.length + all.length) % all.length];
    }

    @Override
    public IConfigOptionListEntry fromString(String value) {
        return fromId(value);
    }
}
