package com.fdevo.aux.client;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.config.FdevoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 快速退出：退出单人存档时不阻塞等待服务器保存，直接回到标题界面，
 * 世界在后台线程里继续保存；保存完成时弹一个 toast。
 *
 * <p>做法照 FastQuit：原版 {@code Minecraft.disconnect} 里那段
 * {@code while (!server.isShutdown()) { pumpEvents(); renderFrame(false); }}
 * 会一直卡在「正在保存世界」上，把这个判空点改成直接返回 true，循环立刻退出。</p>
 *
 * <p>安全兜底：真正退出游戏（{@code exitWorldAndClose} / 崩溃）之前、以及再次打开
 * 同一个存档之前，都会等后台保存线程结束，避免出现「世界被占用」或存档写坏。</p>
 */
public final class FastQuitManager {

    /** 正在后台保存的集成服务器。 */
    private static final Set<IntegratedServer> SAVING = Collections.synchronizedSet(new LinkedHashSet<>());
    /** 累计被移交到后台保存的次数（验收脚本用来确认 mixin 真的接上了）。 */
    private static int detachedCount;

    private FastQuitManager() {
    }

    public static boolean isEnabled() {
        return FdevoConfig.get().fastQuit;
    }

    /** 由 disconnect 的 mixin 调用：登记这个正在后台保存的世界。 */
    public static void onServerDetached(IntegratedServer server) {
        if (server == null) {
            return;
        }
        SAVING.add(server);
        detachedCount++;
        FdevoAux.LOGGER.info("[fdevo_aux] 快速退出：\"{}\" 转到后台保存", server.getWorldData().getLevelName());
    }

    /** 由 MinecraftServer.onServerExit 的 mixin 调用。 */
    public static void onServerExit(MinecraftServer server) {
        if (!(server instanceof IntegratedServer integrated)) {
            return;
        }
        if (!SAVING.remove(integrated)) {
            return;
        }
        String name = integrated.getWorldData().getLevelName();
        FdevoAux.LOGGER.info("[fdevo_aux] 快速退出：\"{}\" 已保存完成", name);
        Minecraft mc = Minecraft.getInstance();
        mc.submit(() -> mc.gui.toastManager().addToast(new SystemToast(
                SystemToast.SystemToastId.WORLD_BACKUP,
                Component.translatable("fdevo_aux.fast_quit.toast.title"),
                Component.translatable("fdevo_aux.fast_quit.toast.description", name))));
    }

    public static int detachedCount() {
        return detachedCount;
    }

    public static boolean isSavingAny() {
        return !SAVING.isEmpty();
    }

    public static int savingCount() {
        return SAVING.size();
    }

    /** 等所有后台保存结束。只在退出游戏/崩溃/重新打开存档时调用。 */
    public static void waitAll() {
        List<IntegratedServer> servers;
        synchronized (SAVING) {
            servers = new ArrayList<>(SAVING);
        }
        for (IntegratedServer server : servers) {
            waitFor(server);
        }
    }

    /**
     * 再次打开存档（含打开存档列表、进入某个世界）前，等后台保存结束。
     *
     * <p>这里不按 levelId 精确配对：{@code LevelStorageAccess.getLevelId()} 是存档目录名，
     * 而服务器的世界名是显示名，两者不一定相同；后台保存本来也只会同时存在一两个，
     * 统一等完最安全（否则会撞上「世界已被占用」）。</p>
     */
    public static void waitForLevel(String levelId) {
        if (SAVING.isEmpty()) {
            return;
        }
        waitAll();
    }

    private static void waitFor(IntegratedServer server) {
        Thread thread = server.getRunningThread();
        if (thread == Thread.currentThread()) {
            return; // 不能在服务器线程上等自己
        }
        FdevoAux.LOGGER.info("[fdevo_aux] 快速退出：等待 \"{}\" 保存完成…", server.getWorldData().getLevelName());
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            FdevoAux.LOGGER.warn("[fdevo_aux] 等待存档保存时被中断", e);
        }
    }
}
