package com.fdevo.aux.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 模组配置：一个 JSON 文件，客户端与（整合）服务端共享同一个实例。
 * 界面上的每一次修改都会落到这里，并写回 config/fdevo_aux.json。
 *
 * 本模组目前只有「自动补种」一个功能，所以这里只留它和它的选项。
 */
public final class FdevoConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger("fdevo-aux/config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static FdevoConfig instance;
    private static Path file;
    private static long lastSaveAt;
    private static boolean pendingSave;

    // ---- 优化（默认关闭）----
    /** 关闭云层：把原版云层设置临时改成「关闭」，关掉这个开关时还原成原来的值。 */
    public boolean cloudOff = false;
    /** 快速退出：退出单人存档时不等保存，直接回标题界面，世界在后台继续保存。 */
    public boolean fastQuit = false;
    /** 忽略资源包版本兼容性：把「为旧版本做的资源包」当成兼容，去掉红色警告。 */
    public boolean ignorePackCompatibility = false;

    // ---- 功能（默认关闭）----
    /** 自动补种：破坏成熟作物后立刻种回去（未成熟的作物不补）。 */
    public boolean autoReplant = false;
    /** 禁用加载图标：进存档时的加载画面上不画 logo/图标，只在底部留一条进度条。 */
    public boolean disableLoadingLogo = false;

    /** 自定义启动画面：替换原版启动加载界面。 */
    public boolean customSplash = false;

    /** 图片文件路径，或者装着编号图片的目录（当作逐帧视频播放）；相对路径按 config/fdevo_aux 解析。 */
    public String splashPath = "";

    /** 帧序列播放帧率。 */
    public int splashFps = 20;

    /** 缩放方式：cover（铺满裁切）/ contain（整张可见留黑边）/ stretch（拉伸铺满）。 */
    public String splashScale = "cover";

    /** 启动画面上是否显示官方的 Mojang Studios 图标（默认开，等于原版观感）。 */
    public boolean splashLogo = true;

    private FdevoConfig() {
    }

    public static FdevoConfig get() {
        if (instance == null) {
            load();
        }
        return instance;
    }

    public static Path file() {
        if (file == null) {
            file = FabricLoader.getInstance().getConfigDir().resolve("fdevo_aux.json");
        }
        return file;
    }

    public static synchronized void load() {
        Path path = file();
        FdevoConfig loaded = new FdevoConfig();
        boolean existed = Files.isRegularFile(path);
        if (existed) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                FdevoConfig parsed = GSON.fromJson(reader, FdevoConfig.class);
                if (parsed != null) {
                    loaded = parsed;
                }
            } catch (Exception e) {
                LOGGER.warn("读取配置 {} 失败，改用默认值：{}", path, e.toString());
            }
        }
        instance = loaded;
        if (!existed) {
            saveNow();
        }
    }

    public static synchronized void save() {
        pendingSave = false;
        lastSaveAt = System.currentTimeMillis();
        saveNow();
    }

    /**
     * 拖动滑条/连续改值时会反复触发，这里做 400ms 节流：
     * 超过节流窗立刻写盘，否则标记为“待写”，由客户端 tick 里的 {@link #flushPendingSave()} 补写。
     * （只标记不补写的话，最后一次修改会永远留在内存里 —— 这是之前配置没落盘的原因。）
     */
    public static void saveDebounced() {
        if (System.currentTimeMillis() - lastSaveAt > 400L) {
            save();
        } else {
            pendingSave = true;
        }
    }

    /** 每 tick 调一次：节流窗过去后把待写的改动补上。 */
    public static void flushPendingSave() {
        if (pendingSave && System.currentTimeMillis() - lastSaveAt > 400L) {
            save();
        }
    }

    private static void saveNow() {
        if (instance == null) {
            return;
        }
        Path path = file();
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            LOGGER.warn("保存配置 {} 失败：{}", path, e.toString());
        }
    }

    public static void reset() {
        instance = new FdevoConfig();
        save();
    }
}
