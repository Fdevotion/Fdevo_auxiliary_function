package com.fdevo.aux.client;

import com.fdevo.aux.config.FdevoConfig;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;

/**
 * 关闭云层：直接改原版的 CloudStatus 选项，关闭前记住原值，关掉优化时恢复。
 * 这样不会和原版视频设置里的云设置互相打架。
 */
public final class CloudController {

    private static boolean captured;
    private static CloudStatus saved = CloudStatus.FANCY;

    private CloudController() {
    }

    public static void onEndTick(Minecraft mc) {
        apply(mc);
    }

    public static void apply(Minecraft mc) {
        if (mc == null || mc.options == null) {
            return;
        }
        if (FdevoConfig.get().cloudOff) {
            if (!captured) {
                saved = mc.options.getCloudStatus();
                captured = true;
            }
            if (mc.options.getCloudStatus() != CloudStatus.OFF) {
                mc.options.cloudStatus().set(CloudStatus.OFF);
            }
        } else if (captured) {
            mc.options.cloudStatus().set(saved);
            captured = false;
        }
    }
}
