package com.fdevo.aux.config;

import com.fdevo.aux.FdevoAux;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigHandler;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.config.options.ConfigOptionList;
import fi.dy.masa.malilib.config.options.ConfigInteger;
import fi.dy.masa.malilib.config.options.ConfigString;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.hotkeys.IHotkey;
import fi.dy.masa.malilib.hotkeys.KeybindMulti;
import fi.dy.masa.malilib.util.data.json.JsonUtils;
import net.fabricmc.loader.api.FabricLoader;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 配置层建在 MaLiLib 上：所有开关/快捷键都是 malilib 的配置对象，
 * 由 malilib 的 GuiConfigsBase 自动生成界面控件，并交给 ConfigManager 统一读写。
 *
 * 数据仍然落在我们自己的 config/fdevo_aux.json（FdevoConfig）：
 * - 服务端逻辑（自动补种）只认 FdevoConfig，不依赖 malilib；
 * - malilib 的配置对象是这份数据的“客户端镜像”，任何改动都会同步回去。
 *
 * 目前只保留「自动补种」一个功能（其余优化/功能已按要求移除）。
 */
public final class MaLiConfigs implements IConfigHandler {

    public static final String MOD_ID = "fdevo_aux";
    private static final String CFG = "fdevo_aux.config.";
    private static final String HK = "fdevo_aux.hotkey.";

    // ---------------- 通用快捷键 ----------------
    /** 打开配置界面：默认 F + C（两个键同时按住）。 */
    public static final ConfigHotkey HOTKEY_OPEN_CONFIG =
            new ConfigHotkey(HK + "open_config", combo("key.keyboard.c", "key.keyboard.v"), HK + "open_config.comment");

    /**
     * 打开投影容器：准星对着投影里的容器按一下（默认鼠标中键），弹出按容器类型排好的格子，
     * 左键点一格把它记成 {@code /fsa replace} 的「被替换物」。
     * 实现在 {@link HotkeyOpenProjectedContainer}（反射调用 FCA 的客户端 API）。
     */
    public static final ConfigHotkey HOTKEY_OPEN_PROJECTED_CONTAINER =
            new ConfigHotkey(HK + "open_projected_container",
                    HotkeyOpenProjectedContainer.DEFAULT_KEY,
                    HK + "open_projected_container.comment");

    // ---------------- 优化：关闭云层 ----------------
    public static final ConfigBoolean CLOUD_OFF =
            new ConfigBoolean(CFG + "cloud_off", false, CFG + "cloud_off.comment");

    // ---------------- 优化：快速退出 ----------------
    /** 快速退出：退出单人存档时不等保存，直接回标题界面，世界在后台保存完再弹提示。 */
    public static final ConfigBoolean FAST_QUIT =
            new ConfigBoolean(CFG + "fast_quit", false, CFG + "fast_quit.comment");

    // ---------------- 优化：忽略资源包兼容性 ----------------
    /** 忽略资源包兼容性：把为旧版本做的资源包当成兼容，不再弹红色警告。 */
    public static final ConfigBoolean IGNORE_PACK_COMPAT =
            new ConfigBoolean(CFG + "ignore_pack_compatibility", false,
                    CFG + "ignore_pack_compatibility.comment");

    // ---------------- 功能：自动补种（开关 + 快捷键同一行） ----------------
    /**
     * 自动补种：破坏成熟作物后立刻用背包里的种子种回去。
     *
     * <p>用 {@link ConfigBooleanHotkeyed} 而不是「一个开关 + 一个热键」：界面里就只占一行
     * ——左边名字、中间开关、右边按键框、最右重置。</p>
     */
    public static final ConfigBooleanHotkeyed AUTO_REPLANT =
            new ConfigBooleanHotkeyed(CFG + "auto_replant", false, "", CFG + "auto_replant.comment");

    // ---------------- 优化：禁用加载图标 ----------------
    /**
     * 禁用存档加载图标：进存档的加载画面上不画中央那块图标（区块状态图），
     * 下方的进度条与「加载地形中…」文字照常显示。属于优化项，没有快捷键。
     */
    public static final ConfigBoolean DISABLE_LOADING_LOGO =
            new ConfigBoolean(CFG + "disable_loading_logo", false,
                    CFG + "disable_loading_logo.comment");
    public static final ConfigBoolean CUSTOM_SPLASH =
            new ConfigBoolean(CFG + "custom_splash", false, CFG + "custom_splash.comment");
    public static final ConfigString SPLASH_PATH =
            new ConfigString(CFG + "splash_path", "", CFG + "splash_path.comment");
    public static final ConfigInteger SPLASH_FPS =
            new ConfigInteger(CFG + "splash_fps", 20, 1, 60, CFG + "splash_fps.comment");

    /**
     * 启动画面文件：下拉选 {@code config/fdevo_aux/splash} 里的图片 / gif / 帧序列目录。
     *
     * <p>玩家不用手打路径；选中之后会写回 {@link #SPLASH_PATH}，所以老配置（手写的路径）依然有效。</p>
     */
    public static final ConfigOptionList SPLASH_FILE =
            new ConfigOptionList(CFG + "splash_file", SplashEntry.NONE, CFG + "splash_file.comment");

    /** 启动画面缩放方式：铺满裁切 / 整张可见 / 拉伸。 */
    public static final ConfigOptionList SPLASH_SCALE =
            new ConfigOptionList(CFG + "splash_scale", SplashScale.COVER, CFG + "splash_scale.comment");

    /**
     * 启动画面上是否显示官方的 Mojang Studios 图标。
     *
     * <p>原版那两个 blit 在 {@code LoadingOverlay.extractRenderState} 里（第 116、117 行），
     * 混入按这个开关把它们拦掉：开着＝原版那样盖一层文字图标，关掉＝整屏只有自定义图/全景 + 进度条。</p>
     */
    public static final ConfigBoolean SPLASH_LOGO =
            new ConfigBoolean(CFG + "splash_logo", true, CFG + "splash_logo.comment");

    // ---------------- FCA：扫地机黑白名单 ----------------
    /**
     * 扫地机白名单：非空时只清理名单里的物品。
     *
     * <p>扫地机本身在地毯附加包（规则 {@code fdevoSweeper}）里跑，这里只负责编辑名单；
     * 两边的中转站是 {@code config/fdevo_aux/sweeper_filter.json}，附加包每秒检查一次文件时间戳，
     * 所以改完立刻生效。</p>
     */
    public static final ConfigString SWEEPER_WHITELIST =
            new ConfigString(CFG + "sweeper_whitelist", "", CFG + "sweeper_whitelist.comment");

    /** 扫地机黑名单：白名单为空时，清掉黑名单以外的所有掉落物。 */
    public static final ConfigString SWEEPER_BLACKLIST =
            new ConfigString(CFG + "sweeper_blacklist", "", CFG + "sweeper_blacklist.comment");

    /** 强加载区块的颜色（默认品红，和弱加载的橙色区分开）。 */
    public static final ConfigColor CHUNK_VIEW_STRONG_COLOR =
            new ConfigColor(CFG + "chunk_view_strong_color", "#FF4FD8", CFG + "chunk_view_strong_color.comment");

    /** 区块加载范围显示哪种：both / strong_only / weak_only。 */
    public static final ConfigOptionList CHUNK_VIEW_MODE =
            new ConfigOptionList(CFG + "chunk_view_mode", ChunkViewMode.BOTH, CFG + "chunk_view_mode.comment");

    /** 音符盒/AMS 这类加载器用的不是常驻票，默认不会被判成强加载；打开这个开关就把所有非玩家票都当强加载。 */
    public static final ConfigBoolean CHUNK_VIEW_STRONG_ANY =
            new ConfigBoolean(CFG + "chunk_view_strong_any", false, CFG + "chunk_view_strong_any.comment");

    /** FCA 标签里属于我们自己的项（其余 FCA 项来自移植过来的 {@code FsaConfigs}）。 */
    public static final List<IConfigBase> FCA_FILTERS =
            List.of(CHUNK_VIEW_MODE, CHUNK_VIEW_STRONG_ANY, CHUNK_VIEW_STRONG_COLOR,
                    SWEEPER_WHITELIST, SWEEPER_BLACKLIST);

    // ---------------- 分组（界面按标签取用） ----------------
    /** 优化标签：只有开/关，没有可改的配置项。 */
    public static final List<IConfigBase> OPTIMIZATION_SWITCHES =
            List.of(CLOUD_OFF, FAST_QUIT, IGNORE_PACK_COMPAT, DISABLE_LOADING_LOGO);

    /** 功能标签：功能开关 + 该功能的绑定键（同一个对象，所以只占一行）。 */
    public static final List<IConfigBase> FEATURE_SWITCHES = List.of(AUTO_REPLANT);

    /** 配置标签：所有可改的选项（不含开关本身、不含快捷键）。自动补种没有可调项，所以是空的。 */
    public static final List<IConfigBase> FEATURE_OPTIONS = List.of();

    /** 通用快捷键标签：所有支持改键的项（带开关的功能就是开关对象本身）。 */
    public static final List<IConfigBase> HOTKEYS = List.of(HOTKEY_OPEN_CONFIG, AUTO_REPLANT);

    /** 与具体功能无关的快捷键（只有「打开配置界面」）。 */
    public static final List<IConfigBase> GENERAL_HOTKEYS = List.of(HOTKEY_OPEN_CONFIG);

    /** 「全部」标签用：优化区 + 功能区的完整清单。 */
    public static final List<IConfigBase> ALL_FEATURES = List.of(AUTO_REPLANT);

    /** 「全部」标签的优化区。 */
    public static final List<IConfigBase> ALL_OPTIMIZATION =
            List.of(CLOUD_OFF, FAST_QUIT, IGNORE_PACK_COMPAT, DISABLE_LOADING_LOGO);

    /** 防止 load()/push 时把数据写回磁盘 */
    private static boolean syncing;
    /** 上一次写进文件的名单文本，用来判断界面上是不是真的改了 */
    private static String lastWhitelist = "";
    private static String lastBlacklist = "";
    private static MaLiConfigs instance;

    public static void register() {
        if (instance == null) {
            instance = new MaLiConfigs();
            ConfigManager.getInstance().registerConfigHandler(MOD_ID, instance);
        }

        // 功能热键：按下即翻转对应开关，并在动作栏提示开/关（提示文案走我们自己的语言键）
        HOTKEY_OPEN_CONFIG.getKeybind().setCallback(new HotkeyOpenConfig());
        HOTKEY_OPEN_PROJECTED_CONTAINER.getKeybind().setCallback(new HotkeyOpenProjectedContainer());
        AUTO_REPLANT.getKeybind().setCallback(
                new HotkeyToggleFeature(AUTO_REPLANT, CFG + "auto_replant"));

        // 注册到 malilib 的快捷键系统（这样它会出现在 malilib 的快捷键总览里）
        java.util.List<fi.dy.masa.malilib.hotkeys.IHotkey> hotkeys = new java.util.ArrayList<>();
        hotkeys.add(HOTKEY_OPEN_CONFIG);
        hotkeys.add(HOTKEY_OPEN_PROJECTED_CONTAINER);
        hotkeys.add(AUTO_REPLANT);
        InputEventHandler.getKeybindManager().addHotkeysForCategory(MOD_ID, HK + "category", hotkeys);

        // 关键一步：addHotkeysForCategory 只把条目塞进「快捷键总览」列表，
        // 真正让按键生效要靠 keybind provider 把这些 keybind 注册进按键映射表。
        // 少了这一步，游戏里按 F+C 什么都不会发生（配置界面里的按键框能改，但按了没反应）。
        InputEventHandler.getKeybindManager().registerKeybindProvider(new KeybindProvider());

        // 配置可能已经加载过，重建一次按键映射表，让绑定立刻可用。
        InputEventHandler.getKeybindManager().updateUsedKeys();

        // 启动时打一行，方便确认投影容器快捷键确实注册上了（默认键是否解析成鼠标中键）
        FdevoAux.LOGGER.info("[faf] hotkeys: open_config='{}', open_projected_container='{}' (probe '{}')",
                HOTKEY_OPEN_CONFIG.getKeybind().getStringValue(),
                HOTKEY_OPEN_PROJECTED_CONTAINER.getKeybind().getStringValue(),
                HotkeyOpenProjectedContainer.DEFAULT_KEY);
        try {
            Class.forName("com.fdevo.carpetaddition.client.FcaProjectionApi")
                    .getMethod("openTargetedContainer");
            FdevoAux.LOGGER.info("[faf] projection container bridge: FCA API found");
        } catch (Throwable t) {
            FdevoAux.LOGGER.info("[faf] projection container bridge: FCA API missing ({})",
                    t.getClass().getSimpleName());
        }
    }

    /**
     * 把本模组的 keybind 注册进 malilib 的按键映射表（按键真正生效靠这个）。
     */
    private static final class KeybindProvider implements fi.dy.masa.malilib.hotkeys.IKeybindProvider {
        @Override
        public void addKeysToMap(fi.dy.masa.malilib.hotkeys.IKeybindManager manager) {
            manager.addKeybindToMap(HOTKEY_OPEN_CONFIG.getKeybind());
            manager.addKeybindToMap(HOTKEY_OPEN_PROJECTED_CONTAINER.getKeybind());
            manager.addKeybindToMap(AUTO_REPLANT.getKeybind());
        }

        @Override
        public void addHotkeys(fi.dy.masa.malilib.hotkeys.IKeybindManager manager) {
            java.util.List<fi.dy.masa.malilib.hotkeys.IHotkey> list = new java.util.ArrayList<>();
            list.add(HOTKEY_OPEN_CONFIG);
            list.add(HOTKEY_OPEN_PROJECTED_CONTAINER);
            list.add(AUTO_REPLANT);
            manager.addHotkeysForCategory(MOD_ID, HK + "category", list);
        }
    }

    /**
     * 每 tick 比对 malilib 的配置对象与 FdevoConfig，谁变了就以 malilib 为准同步回去并落盘。
     * 这里刻意**不挂** setValueChangeCallback：malilib 的界面控件自己也用那个回调刷新显示，
     * 我们抢过来会让界面上的开关一直显示旧值（踩过这个坑）。
     */
    public static void pollAndSync() {
        FdevoConfig cfg = FdevoConfig.get();
        // 启动画面：下拉框（新的选图方式）优先，空着就退回 SPLASH_PATH（老配置里手写的路径）
        String pickedPath = selectedSplashPath();
        String effectivePath = pickedPath.isEmpty()
                ? (SPLASH_PATH.getStringValue() == null ? "" : SPLASH_PATH.getStringValue())
                : pickedPath;
        boolean splashChanged = cfg.customSplash != CUSTOM_SPLASH.getBooleanValue()
                || !java.util.Objects.equals(cfg.splashPath, effectivePath)
                || cfg.splashFps != SPLASH_FPS.getIntegerValue()
                || !java.util.Objects.equals(cfg.splashScale, SPLASH_SCALE.getStringValue())
                || cfg.splashLogo != SPLASH_LOGO.getBooleanValue();
        if (splashChanged && !syncing) {
            FdevoAux.LOGGER.debug("[fdevo_aux] 启动画面配置变化：模型({},{},{},{} ,{}) 选项({},{},{},{} ,{})",
                    cfg.customSplash, cfg.splashPath, cfg.splashFps, cfg.splashScale, cfg.splashLogo,
                    CUSTOM_SPLASH.getBooleanValue(), effectivePath, SPLASH_FPS.getIntegerValue(),
                    SPLASH_SCALE.getStringValue(), SPLASH_LOGO.getBooleanValue());
            cfg.customSplash = CUSTOM_SPLASH.getBooleanValue();
            cfg.splashPath = effectivePath;
            cfg.splashFps = SPLASH_FPS.getIntegerValue();
            cfg.splashScale = SPLASH_SCALE.getStringValue();
            cfg.splashLogo = SPLASH_LOGO.getBooleanValue();
            if (!pickedPath.isEmpty() && !pickedPath.equals(SPLASH_PATH.getStringValue())) {
                SPLASH_PATH.setStringValue(pickedPath);
            }
            com.fdevo.aux.client.SplashArt.clear();
            com.fdevo.aux.config.FdevoConfig.saveDebounced();
        }

        boolean changed = cfg.cloudOff != CLOUD_OFF.getBooleanValue()
                || cfg.fastQuit != FAST_QUIT.getBooleanValue()
                || cfg.disableLoadingLogo != DISABLE_LOADING_LOGO.getBooleanValue()
                || cfg.ignorePackCompatibility != IGNORE_PACK_COMPAT.getBooleanValue()
                || cfg.autoReplant != AUTO_REPLANT.getBooleanValue();
        if (changed && !syncing) {
            syncToModel();
            FdevoConfig.saveDebounced();
        }
        if (!syncing) {
            syncSweeperFilter();
        }
    }

    /**
     * 扫地机名单落盘：界面里改完 → 写共享文件 {@code config/fdevo_aux/sweeper_filter.json}
     * → 地毯附加包里的扫地机一秒内热加载。
     */
    private static void syncSweeperFilter() {
        String whitelist = SWEEPER_WHITELIST.getStringValue();
        String blacklist = SWEEPER_BLACKLIST.getStringValue();
        if (whitelist.equals(lastWhitelist) && blacklist.equals(lastBlacklist)) {
            return;
        }
        lastWhitelist = whitelist;
        lastBlacklist = blacklist;
        int count = SweeperFilterFile.write(whitelist, blacklist);
        FdevoAux.LOGGER.info("[fdevo_aux] 扫地机名单已写入 {}（{} 项）", SweeperFilterFile.file(), count);
        // 联机时顺手带到服务器（专用服务器上那份 json 就不用手动拷了）
        com.fdevo.aux.fsa.client.FsaClientNet.sendSweeperFilter(whitelist, blacklist);
    }

    /**
     * 把 malilib 的配置对象写回 FdevoConfig（服务端逻辑读的就是它）。
     *
     * @return 是否真的改了东西（界面里翻开关时这里会变 true，调用方据此落盘）
     */
    public static boolean syncToModel() {
        FdevoConfig cfg = FdevoConfig.get();
        boolean changed = false;

        boolean cloudOff = CLOUD_OFF.getBooleanValue();
        if (cfg.cloudOff != cloudOff) {
            cfg.cloudOff = cloudOff;
            changed = true;
        }
        boolean fastQuit = FAST_QUIT.getBooleanValue();
        if (cfg.fastQuit != fastQuit) {
            cfg.fastQuit = fastQuit;
            changed = true;
        }
        boolean disableLogo = DISABLE_LOADING_LOGO.getBooleanValue();
        if (cfg.disableLoadingLogo != disableLogo) {
            cfg.disableLoadingLogo = disableLogo;
            changed = true;
        }
        boolean ignorePack = IGNORE_PACK_COMPAT.getBooleanValue();
        if (cfg.ignorePackCompatibility != ignorePack) {
            cfg.ignorePackCompatibility = ignorePack;
            changed = true;
        }
        boolean replant = AUTO_REPLANT.getBooleanValue();
        if (cfg.autoReplant != replant) {
            cfg.autoReplant = replant;
            changed = true;
        }

        // 启动画面：下拉框选中了就以它为准，并写回 SPLASH_PATH（老字段，保持 json 可读）
        boolean customSplash = CUSTOM_SPLASH.getBooleanValue();
        if (cfg.customSplash != customSplash) {
            cfg.customSplash = customSplash;
            changed = true;
        }
        String picked = selectedSplashPath();
        String target;
        if (!picked.isEmpty()) {
            target = picked;
            SPLASH_PATH.setStringValue(picked);
        } else {
            target = SPLASH_PATH.getStringValue() == null ? "" : SPLASH_PATH.getStringValue();
        }
        if (!target.equals(cfg.splashPath)) {
            cfg.splashPath = target;
            changed = true;
        }
        int fps = SPLASH_FPS.getIntegerValue();
        if (cfg.splashFps != fps) {
            cfg.splashFps = fps;
            changed = true;
        }
        String scale = SPLASH_SCALE.getStringValue();
        if (!scale.equals(cfg.splashScale)) {
            cfg.splashScale = scale;
            changed = true;
        }
        boolean logo = SPLASH_LOGO.getBooleanValue();
        if (cfg.splashLogo != logo) {
            cfg.splashLogo = logo;
            changed = true;
        }
        return changed;
    }

    /** 下拉框里当前选中的启动画面路径（没选就是空串）。 */
    public static String selectedSplashPath() {
        fi.dy.masa.malilib.config.IConfigOptionListEntry value = SPLASH_FILE.getOptionListValue();
        if (value == null || value.getStringValue() == null) {
            return "";
        }
        return value.getStringValue();
    }

    /** 重新扫描素材目录，并把下拉框对齐到当前路径（配置界面打开时调用）。 */
    public static void refreshSplashSelection() {
        SplashCatalog.rescan();
        SPLASH_FILE.setOptionListValue(SplashCatalog.byPath(SPLASH_PATH.getStringValue()));
    }

    /**
     * 把若干原版按键名（例如 key.keyboard.f）拼成 malilib 的组合键存储串（"F,C"）。
     * 26.3 的输入编号是 SDL 扫描码，所以这里不能写死数字。
     */
    private static String combo(String... keyNames) {
        StringBuilder out = new StringBuilder();
        for (String name : keyNames) {
            try {
                InputConstants.Key key = InputConstants.getKey(name);
                if (key == null || key.getValue() == InputConstants.UNKNOWN.getValue()) {
                    continue;
                }
                if (!out.isEmpty()) {
                    out.append(',');
                }
                // 26.3 的 InputConstants 给的是 SDL 扫描码，存储串也要按扫描码取名（F=9、C=6），
                // 用 getStorageStringForKeyCode 会按旧 GLFW 键码解释，得到 TAB 这种错值。
                out.append(KeybindMulti.getStorageStringForScanCode(key.getValue()));
            } catch (RuntimeException e) {
                FdevoAux.LOGGER.warn("[fdevo_aux] 无法解析默认组合键 {}", name, e);
            }
        }
        return out.toString();
    }

    /** 把 FdevoConfig 的当前值灌进 malilib 的配置对象（不触发回调、不写盘）。 */
    public static void pushFromModel() {
        syncing = true;
        try {
            FdevoConfig cfg = FdevoConfig.get();
            CLOUD_OFF.setBooleanValue(cfg.cloudOff);
            FAST_QUIT.setBooleanValue(cfg.fastQuit);
            DISABLE_LOADING_LOGO.setBooleanValue(cfg.disableLoadingLogo);
            IGNORE_PACK_COMPAT.setBooleanValue(cfg.ignorePackCompatibility);
            AUTO_REPLANT.setBooleanValue(cfg.autoReplant);
            // 启动画面的开关和帧率也必须一起灌：少了这两行，选项会停在默认值（关 / 20），
            // 下一个 tick 的 pollAndSync 发现「模型 true、选项 false」，会按选项把真值覆盖成关，
            // 表现为「开着自定义启动画面，重启后只对几秒就回原版，开关自己变回关」。
            CUSTOM_SPLASH.setBooleanValue(cfg.customSplash);
            SPLASH_FPS.setIntegerValue(cfg.splashFps);
            SPLASH_LOGO.setBooleanValue(cfg.splashLogo);
            // 再扫一遍素材目录，把下拉框与缩放方式对齐到 json 里的值
            SplashCatalog.rescan();
            SPLASH_FILE.setOptionListValue(SplashCatalog.byPath(cfg.splashPath));
            SPLASH_SCALE.setOptionListValue(SplashScale.fromId(cfg.splashScale));
            // 名单以共享文件为准：附加包的扫地机读的也是这个文件。
            String whitelist = SweeperFilterFile.readWhitelist();
            String blacklist = SweeperFilterFile.readBlacklist();
            SWEEPER_WHITELIST.setStringValue(whitelist);
            SWEEPER_BLACKLIST.setStringValue(blacklist);
            lastWhitelist = whitelist;
            lastBlacklist = blacklist;
        } finally {
            syncing = false;
        }
    }

    // ---------------- IConfigHandler ----------------

    @Override
    public void load() {
        FdevoConfig.load();
        pushFromModel();
        loadHotkeys();
        FdevoAux.LOGGER.info("[fdevo_aux] 载入配置 {}", FdevoConfig.file());
    }

    @Override
    public void save() {
        syncToModel();
        FdevoConfig.save();
        saveHotkeys();
    }

    @Override
    public void onConfigsChanged() {
        save();
    }

    // ---------------- 快捷键单独存一份 ----------------
    /*
     * ConfigBooleanHotkeyed / ConfigHotkey 的「值」里不含按键，按键要单独读写
     * （malilib 的 ConfigUtils.readHotkeys/writeHotkeys 格式：{"fdevo_aux":[{"name":"open_config","keys":["F","C"]}]}）。
     * 不存的话重开游戏绑过的键会丢。
     */

    private static Path hotkeyFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("fdevo_aux").resolve("hotkeys.json");
    }

    private static List<IHotkey> hotkeyEntries() {
        List<IHotkey> entries = new java.util.ArrayList<>();
        entries.add(HOTKEY_OPEN_CONFIG);
        entries.add(AUTO_REPLANT);
        entries.add(HOTKEY_OPEN_PROJECTED_CONTAINER);
        return entries;
    }

    private static void loadHotkeys() {
        Path file = hotkeyFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement element = JsonUtils.parseJsonFile(file);
            if (element != null && element.isJsonObject()) {
                ConfigUtils.readHotkeys(element.getAsJsonObject(), MOD_ID, hotkeyEntries());
                migrateOldOpenCombo();
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取快捷键失败 {}", file, e);
        }
    }

    /**
     * 一次性迁移：老版本「打开配置界面」的默认键是 F + C，现在默认改成 C + V。
     * 只迁移“还是旧默认值”的情况（用户自己改过的键不动），迁移完写标记文件避免反复覆盖。
     */
    private static void migrateOldOpenCombo() {
        Path marker = FabricLoader.getInstance().getConfigDir().resolve("fdevo_aux").resolve("open_key_cv.migrated");
        if (Files.isRegularFile(marker)) {
            return;
        }
        try {
            List<Integer> keys = HOTKEY_OPEN_CONFIG.getKeybind().getKeys();
            int f = InputConstants.getKey("key.keyboard.f").getValue();
            int c = InputConstants.getKey("key.keyboard.c").getValue();
            if (keys.size() == 2 && keys.contains(f) && keys.contains(c)) {
                HOTKEY_OPEN_CONFIG.getKeybind().setValueFromString(combo("key.keyboard.c", "key.keyboard.v"));
                saveHotkeys();
                FdevoAux.LOGGER.info("[fdevo_aux] 打开配置界面快捷键已从 F+C 迁移为 C+V");
            }
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "migrated", java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 迁移打开界面快捷键失败", e);
        }
    }

    private static void saveHotkeys() {
        try {
            Path file = hotkeyFile();
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            ConfigUtils.writeHotkeys(root, MOD_ID, hotkeyEntries());
            JsonUtils.writeJsonToFile(root, file);
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 保存快捷键失败 {}", hotkeyFile(), e);
        }
    }
}
