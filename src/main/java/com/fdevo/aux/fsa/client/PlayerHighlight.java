package com.fdevo.aux.fsa.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * 玩家彩色高亮：不画 HUD 框，而是让玩家实体本身走原版发光轮廓渲染，
 * 再用每个玩家的 UUID 生成固定颜色（通过两个 Mixin 注入）。
 * 开启“彩色流动高亮”后，颜色会沿色环随时间平滑流动。
 */
public final class PlayerHighlight {
    private static final int[] COLORS = {
            0xFFFF5555, 0xFF55FF55, 0xFF55FFFF, 0xFFFFFF55, 0xFFFF55FF, 0xFF55AAFF,
            0xFFFFAA00, 0xFFAA55FF, 0xFF00FFAA, 0xFFFF8800, 0xFF88FF88, 0xFFFF88CC
    };
    private static final long RAINBOW_CYCLE_MS = 5000L;

    private static boolean enabled = true;

    private PlayerHighlight() {
    }

    public static void init() {
        // 实际渲染由 MinecraftGlowMixin / EntityColorMixin 接管
    }

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /** 是否让这个实体走发光轮廓。 */
    public static boolean shouldGlow(Entity entity) {
        if (!enabled || !(entity instanceof Player)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && entity.level() == mc.level;
    }

    /** 发光轮廓颜色，0 表示不覆盖。 */
    public static int colorFor(Player player) {
        if (!enabled) {
            return 0;
        }
        if (FsaConfigs.RAINBOW_HIGHLIGHT.getBooleanValue()) {
            float time = (System.currentTimeMillis() % RAINBOW_CYCLE_MS) / (float) RAINBOW_CYCLE_MS;
            // 每个玩家错开一点相位，多人时轮廓颜色不会完全一样
            int phase = Math.floorMod(player.getUUID().hashCode(), 360);
            float hue = (time + phase / 360.0F) % 1.0F;
            return hsvToRgb(hue, 0.85F, 1.0F);
        }
        return FsaConfigs.HIGHLIGHT_COLOR.getIntegerValue() & 0x00FFFFFF;
    }

    private static int hsvToRgb(float hue, float saturation, float value) {
        float h = (hue - (float) Math.floor(hue)) * 6.0F;
        int section = (int) h;
        float fraction = h - section;
        int p = (int) (value * (1.0F - saturation) * 255.0F);
        int q = (int) (value * (1.0F - fraction * saturation) * 255.0F);
        int t = (int) (value * (1.0F - (1.0F - fraction) * saturation) * 255.0F);
        int v = (int) (value * 255.0F);
        int r;
        int g;
        int b;
        switch (section) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (r << 16) | (g << 8) | b;
    }
}
