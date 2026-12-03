package com.fdevo.aux.fsa.client;

import com.fdevo.aux.fsa.Fsa;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.IConfigHandler;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigString;
import fi.dy.masa.malilib.hotkeys.IHotkey;
import fi.dy.masa.malilib.util.data.json.JsonUtils;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 模组配置，沿用 ASA 的 Configs + ConfigUtils 持久化方式。
 *
 * <p>所有「开关 + 快捷键」都用一个 {@link ConfigBooleanHotkeyed} 表示：界面里就是一行
 * ——左边名字、中间开关、右边按键框、最右重置，和 ASA 的排布一致，不再一个功能占两行。</p>
 */
public final class FsaConfigs implements IConfigHandler {
    public static final FsaConfigs INSTANCE = new FsaConfigs();
    public static final String FILE_NAME = "fdevo_aux_fsa.json";

    public static final ConfigBooleanHotkeyed PLAYER_HIGHLIGHT =
            new ConfigBooleanHotkeyed("playerHighlight", false, "",
                    "给其他玩家画彩色框和名字（可隔墙看到）");
    public static final ConfigColor HIGHLIGHT_COLOR =
            new ConfigColor("highlightColor", "#FF5555", "玩家高亮轮廓的颜色");
    public static final ConfigBooleanHotkeyed AUTO_TOOL_SWITCH =
            new ConfigBooleanHotkeyed("autoToolSwitch", false, "",
                    "替换工具增强：挖深板岩时把精准采集镐换成非精准采集镐；其他方块交给 Tweakeroo");
    public static final ConfigBooleanHotkeyed RAINBOW_HIGHLIGHT =
            new ConfigBooleanHotkeyed("rainbowHighlight", false, "",
                    "玩家高亮颜色随时间彩色流动（忽略固定高亮颜色）");
    public static final ConfigBooleanHotkeyed SHOW_SLOT_LOCKS =
            new ConfigBooleanHotkeyed("showSlotLocks", false, "",
                    "在容器界面里显示被锁定的物品栏槽位");
    public static final ConfigBooleanHotkeyed COMMAND_HINTS =
            new ConfigBooleanHotkeyed("commandHints", false, "",
                    "在指令补全列表里显示中文含义提示");
    public static final ConfigBooleanHotkeyed ENABLE_LOCKING =
            new ConfigBooleanHotkeyed("enableLocking", false, "",
                    "槽位锁定：是/否 控制开关；后面的按键在背包/箱子界面里按下，所有可锁槽位显示红框，"
                            + "鼠标左键点击即可锁定/解锁，再按一次按键退出");
    public static final ConfigBooleanHotkeyed NBT_AUTOCOMPLETE =
            new ConfigBooleanHotkeyed("nbtAutocomplete", false, "",
                    "NBT 自动补全：在指令的 NBT/物品组件输入中显示标签建议");
    public static final ConfigBooleanHotkeyed HIGHLIGHT_FLUID_SOURCES =
            new ConfigBooleanHotkeyed("highlightFluidSources", false, "",
                    "高亮附近的水/岩浆源方块");
    public static final ConfigBooleanHotkeyed OBSERVER_ZONE_BOX =
            new ConfigBooleanHotkeyed("observerZoneBox", false, "",
                    "显示 Fdevo 侦测器选区的立方体框");
    public static final ConfigColor OBSERVER_ZONE_COLOR =
            new ConfigColor("observerZoneColor", "#FF3333", "侦测器选区框的颜色，默认红色；点色块打开取色器可换成任意颜色");
    public static final ConfigString OBSERVER_ZONE_WAND =
            new ConfigString("observerZoneWand", "minecraft:wooden_pickaxe",
                    "侦测器选区的工具物品 id，默认木镐；改完会自动替你发一条 /fca observerZoneWand 同步到服务端");
    public static final ConfigBooleanHotkeyed CHUNK_VIEW =
            new ConfigBooleanHotkeyed("chunkView", false, "",
                    "显示区块加载范围：把被加载票覆盖的区块（力场加载、传送门、AMS 那类音符盒/钟/活塞方块加载器）画成方块格；需要服务端 fca 的 chunkTicketView 规则同时打开");
    public static final ConfigColor CHUNK_VIEW_COLOR =
            new ConfigColor("chunkViewColor", "#FF8800", "区块加载范围的颜色，默认橙色；点色块打开取色器可换成任意颜色");
    public static final ConfigBooleanHotkeyed AUTO_LANDING_WATER =
            new ConfigBooleanHotkeyed("autoLandingWater", false, "",
                    "落地保护：主世界/末地高处摔落时用水桶放水，落地后收回；地狱用末影珍珠传送到地面");
    public static final ConfigBoolean SEAMLESS_GLASS =
            new ConfigBoolean("seamlessGlass", false,
                    "无缝彩色玻璃：去掉相邻玻璃之间的边框接缝，不同颜色的玻璃彼此过渡成渐变；切换后会自动重载资源包");
    public static final ConfigBooleanHotkeyed CUSTOM_CHAT_MESSAGES =
            new ConfigBooleanHotkeyed("customChatMessages", false, "",
                    "启用自定义加入/退出/死亡聊天提示");
    public static final ConfigColor JOIN_COLOR =
            new ConfigColor("joinColor", "#FF55FF55", "玩家加入提示的文字颜色（点右边的色块直接选颜色）");
    public static final ConfigColor QUIT_COLOR =
            new ConfigColor("quitColor", "#FFFFAA00", "玩家退出提示的文字颜色（点右边的色块直接选颜色）");
    public static final ConfigColor DEATH_COLOR =
            new ConfigColor("deathColor", "#FFFF5555", "玩家死亡提示的文字颜色（点右边的色块直接选颜色）");
    public static final ConfigColor KILL_COLOR =
            new ConfigColor("killColor", "#FFFF8844", "击杀提示（被玩家/生物打死）的文字颜色（点右边的色块直接选颜色）");
    public static final ConfigString JOIN_MESSAGE =
            new ConfigString("joinMessage", "", "玩家加入提示。只写玩家名后面的内容（玩家名会自动加在最前面），例如： 加入了服务器喵");
    public static final ConfigString QUIT_MESSAGE =
            new ConfigString("quitMessage", "", "玩家退出提示。只写玩家名后面的内容（玩家名会自动加在最前面），例如： 退出了服务器");
    public static final ConfigString DEATH_MESSAGE =
            new ConfigString("deathMessage", "", "死亡/击杀提示。只写玩家名后面的内容（玩家名会自动加在最前面）；写 {message} 可以插入原版那句完整消息");

    /** 有开关的功能（每个元素都是一整行：开关 + 快捷键）。 */
    public static final List<IConfigBase> FUNCTIONS =
            List.of(PLAYER_HIGHLIGHT, AUTO_TOOL_SWITCH, SHOW_SLOT_LOCKS,
                    COMMAND_HINTS, ENABLE_LOCKING,
                    HIGHLIGHT_FLUID_SOURCES, AUTO_LANDING_WATER, CUSTOM_CHAT_MESSAGES,
                    OBSERVER_ZONE_BOX, CHUNK_VIEW);
    /** 纯动作类热键（没有开关，只有按键）。 */
    /** 数值/颜色等具体配置项。 */
    public static final List<IConfigBase> CONFIGS =
            List.of(HIGHLIGHT_COLOR, RAINBOW_HIGHLIGHT, JOIN_COLOR, JOIN_MESSAGE, QUIT_COLOR, QUIT_MESSAGE,
                    DEATH_COLOR, KILL_COLOR, DEATH_MESSAGE);
    /** 渲染页。 */
    public static final List<IConfigBase> RENDERS =
            List.of(PLAYER_HIGHLIGHT, HIGHLIGHT_COLOR, RAINBOW_HIGHLIGHT, HIGHLIGHT_FLUID_SOURCES,
                    OBSERVER_ZONE_BOX, OBSERVER_ZONE_COLOR, CHUNK_VIEW, CHUNK_VIEW_COLOR);
    /** 优化页。 */
    public static final List<IConfigBase> OPTIMIZATIONS =
            List.of(NBT_AUTOCOMPLETE, SEAMLESS_GLASS);
    /** 通用快捷键页：带开关的按键。 */
    public static final List<IConfigBase> HOTKEYS =
            List.of(PLAYER_HIGHLIGHT, AUTO_TOOL_SWITCH, RAINBOW_HIGHLIGHT, SHOW_SLOT_LOCKS,
                    COMMAND_HINTS, ENABLE_LOCKING, NBT_AUTOCOMPLETE,
                    HIGHLIGHT_FLUID_SOURCES, AUTO_LANDING_WATER, CUSTOM_CHAT_MESSAGES,
                    OBSERVER_ZONE_BOX, CHUNK_VIEW);

    public static final List<IConfigBase> ALL =
            List.of(PLAYER_HIGHLIGHT, HIGHLIGHT_COLOR, AUTO_TOOL_SWITCH, RAINBOW_HIGHLIGHT,
                    SHOW_SLOT_LOCKS, COMMAND_HINTS, ENABLE_LOCKING,
                    HIGHLIGHT_FLUID_SOURCES, OBSERVER_ZONE_BOX, OBSERVER_ZONE_COLOR, OBSERVER_ZONE_WAND,
                    CHUNK_VIEW, CHUNK_VIEW_COLOR,
                    CUSTOM_CHAT_MESSAGES, JOIN_COLOR, JOIN_MESSAGE, QUIT_COLOR, QUIT_MESSAGE,
                    DEATH_COLOR, KILL_COLOR, DEATH_MESSAGE, AUTO_LANDING_WATER, NBT_AUTOCOMPLETE, SEAMLESS_GLASS);

    /** “全部”页显示的行（每个开关只出现一次，热键跟在开关同一行）。 */
    public static final List<IConfigBase> VISIBLE_ALL = ALL;

    static {
        PLAYER_HIGHLIGHT.setTranslatedName("玩家彩色高亮");
        HIGHLIGHT_COLOR.setTranslatedName("高亮颜色");
        AUTO_TOOL_SWITCH.setTranslatedName("替换工具增强");
        RAINBOW_HIGHLIGHT.setTranslatedName("彩色流动高亮");
        SHOW_SLOT_LOCKS.setTranslatedName("显示槽位锁");
        COMMAND_HINTS.setTranslatedName("指令中文提示");
        ENABLE_LOCKING.setTranslatedName("槽位锁定");
        NBT_AUTOCOMPLETE.setTranslatedName("NBT 自动补全");
        HIGHLIGHT_FLUID_SOURCES.setTranslatedName("高亮流体源");
        OBSERVER_ZONE_BOX.setTranslatedName("显示侦测器选区");
        OBSERVER_ZONE_COLOR.setTranslatedName("侦测器选区颜色");
        OBSERVER_ZONE_WAND.setTranslatedName("侦测器选区工具");
        CHUNK_VIEW.setTranslatedName("显示区块加载范围");
        CHUNK_VIEW_COLOR.setTranslatedName("区块加载范围颜色");
        AUTO_LANDING_WATER.setTranslatedName("落地保护");
        SEAMLESS_GLASS.setTranslatedName("无缝彩色玻璃");
        CUSTOM_CHAT_MESSAGES.setTranslatedName("自定义聊天提示");
        JOIN_COLOR.setTranslatedName("加入提示颜色");
        JOIN_MESSAGE.setTranslatedName("玩家加入提示");
        QUIT_COLOR.setTranslatedName("退出提示颜色");
        DEATH_COLOR.setTranslatedName("死亡提示颜色");
        KILL_COLOR.setTranslatedName("击杀提示颜色");
        QUIT_MESSAGE.setTranslatedName("玩家退出提示");
        DEATH_MESSAGE.setTranslatedName("玩家死亡提示");

        PLAYER_HIGHLIGHT.setValueChangeCallback(config ->
                PlayerHighlight.setEnabled(config.getBooleanValue()));
        AUTO_TOOL_SWITCH.setValueChangeCallback(config ->
                AutoToolSwitch.setEnabled(config.getBooleanValue()));
        ENABLE_LOCKING.setValueChangeCallback(config -> {
            if (!config.getBooleanValue()) {
                LockMode.setActive(false);
            }
        });
        OBSERVER_ZONE_WAND.setValueChangeCallback(config ->
                ObserverZoneClient.pushWand(config.getStringValue()));
        SEAMLESS_GLASS.setValueChangeCallback(config -> SeamlessGlassFx.refresh());
    }

    private FsaConfigs() {
    }

    /**
     * 所有带按键的配置，用于 {@code ConfigUtils.readHotkeys/writeHotkeys}。
     *
     * <p>ConfigBooleanHotkeyed 的字符串形式只包含开关值，按键是单独存在 hotkeys 段里的，
     * 所以保存/读取必须再走一遍这两个方法，否则重开游戏按键会丢。</p>
     */
    public static List<IHotkey> hotkeyEntries() {
        List<IHotkey> list = new java.util.ArrayList<>();
        list.add(PLAYER_HIGHLIGHT);
        list.add(AUTO_TOOL_SWITCH);
        list.add(RAINBOW_HIGHLIGHT);
        list.add(SHOW_SLOT_LOCKS);
        list.add(COMMAND_HINTS);
        list.add(ENABLE_LOCKING);
        list.add(NBT_AUTOCOMPLETE);
        list.add(HIGHLIGHT_FLUID_SOURCES);
        list.add(AUTO_LANDING_WATER);
        list.add(CUSTOM_CHAT_MESSAGES);
        list.add(OBSERVER_ZONE_BOX);
        list.add(CHUNK_VIEW);
        return list;
    }

    public static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    /** 接收服务端聊天配置，不触发本地回调/保存循环。 */
    public static void setChatFromServer(boolean enabled, String join, String quit, String death) {
        CUSTOM_CHAT_MESSAGES.setBooleanValue(enabled);
        JOIN_MESSAGE.setValueFromString(join == null ? "" : join);
        QUIT_MESSAGE.setValueFromString(quit == null ? "" : quit);
        DEATH_MESSAGE.setValueFromString(death == null ? "" : death);
    }

    /** 迁移标记：第一次运行「默认关闭」版本时，把老配置里开着的功能统统关掉。 */
    private static final String OFF_MIGRATION_KEY = "fdevoDefaultsOffMigrated";
    private static boolean migrationChecked;

    /** 上一次写盘时的配置快照（用来判断「值有没有真的变」，见 saveIfChanged） */
    private static String lastSaved;

    private static void forcedOffOnce() {
        if (migrationChecked) {
            return;
        }
        migrationChecked = true;
        Path file = configFile();
        try {
            JsonElement element = JsonUtils.parseJsonFile(file);
            if (element == null || !element.isJsonObject()) {
                return;
            }
            JsonObject root = element.getAsJsonObject();
            if (root.has(OFF_MIGRATION_KEY)) {
                return;
            }
            for (IConfigBase base : ALL) {
                if (base instanceof fi.dy.masa.malilib.config.IConfigBoolean bool) {
                    bool.setBooleanValue(false);
                }
            }
            root.addProperty(OFF_MIGRATION_KEY, true);
            ConfigUtils.writeConfigBase(root, Fsa.MOD_ID, ALL);
            JsonUtils.writeJsonToFile(root, file);
            Fsa.LOGGER.info("[fdevo_aux] 已按“功能默认关闭”迁移旧配置：{} 项开关全部关掉", ALL.size());
        } catch (Exception ex) {
            Fsa.LOGGER.warn("[fdevo_aux] 迁移旧配置失败：{}", ex.toString());
        }
    }

    @Override
    public void load() {
        Path file = configFile();
        if (!Files.isRegularFile(file)) {
            applyToggles();
            PlayerHighlight.setEnabled(PLAYER_HIGHLIGHT.getBooleanValue());
            AutoToolSwitch.setEnabled(AUTO_TOOL_SWITCH.getBooleanValue());
            return;
        }
        try {
            JsonElement element = JsonUtils.parseJsonFile(file);
            if (element != null && element.isJsonObject()) {
                JsonObject root = element.getAsJsonObject();
                ConfigUtils.readConfigBase(root, Fsa.MOD_ID, ALL);
                ConfigUtils.readHotkeys(root, Fsa.MOD_ID, hotkeyEntries());
            }
            applyToggles();
            forcedOffOnce();
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to load config {}", file, ex);
        }
        PlayerHighlight.setEnabled(PLAYER_HIGHLIGHT.getBooleanValue());
        AutoToolSwitch.setEnabled(AUTO_TOOL_SWITCH.getBooleanValue());
    }

    @Override
    public void save() {
        try {
            JsonObject root = new JsonObject();
            ConfigUtils.writeConfigBase(root, Fsa.MOD_ID, ALL);
            ConfigUtils.writeHotkeys(root, Fsa.MOD_ID, hotkeyEntries());
            JsonUtils.writeJsonToFile(root, configFile());
            lastSaved = root + collectToggles().toString();
            writeToggles();
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to save config {}", configFile(), ex);
        }
    }

    /**
     * 值变了才写盘。
     *
     * <p>为什么需要它：malilib 只记得住「同一个 modId 最后注册的那个 IConfigHandler」，
     * 而 FAF 和 FSA 都叫 fdevo_aux，界面里翻开关时不会走到我们的 save()，
     * 玩家就会遇到「开了一堆功能，重进游戏又全变回关」。这里由客户端 tick 定期比对一次。</p>
     */
    public void saveIfChanged() {
        try {
            JsonObject root = new JsonObject();
            ConfigUtils.writeConfigBase(root, Fsa.MOD_ID, ALL);
            ConfigUtils.writeHotkeys(root, Fsa.MOD_ID, hotkeyEntries());
            String text = root + collectToggles().toString();
            if (text.equals(lastSaved)) {
                return;
            }
            JsonUtils.writeJsonToFile(root, configFile());
            lastSaved = text;
            writeToggles();
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to save config {}", configFile(), ex);
        }
    }

    // ---------------- 开关状态的单独存档 ----------------
    /*
     * malilib 0.30 的 ConfigUtils.writeConfigBase 对 ConfigBooleanHotkeyed 只写 {"keys": ""}，
     * 开关的 true/false 根本不落盘，所以「开了功能、重进游戏又变回关」。这里自己存一份。
     */
    private static final String TOGGLES_FILE = "fdevo_aux_toggles.json";

    private static Path togglesFile() {
        return FabricLoader.getInstance().getConfigDir().resolve(TOGGLES_FILE);
    }

    private static JsonObject collectToggles() {
        JsonObject json = new JsonObject();
        for (IConfigBase base : ALL) {
            if (base instanceof fi.dy.masa.malilib.config.IConfigBoolean bool) {
                json.addProperty(base.getName(), bool.getBooleanValue());
            }
        }
        return json;
    }

    private static void writeToggles() {
        try {
            JsonUtils.writeJsonToFile(collectToggles(), togglesFile());
        } catch (Exception ex) {
            Fsa.LOGGER.warn("[fdevo_aux] 写开关状态失败 {}", togglesFile(), ex);
        }
    }

    private static void applyToggles() {
        Path file = togglesFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement element = JsonUtils.parseJsonFile(file);
            if (element == null || !element.isJsonObject()) {
                return;
            }
            JsonObject json = element.getAsJsonObject();
            for (IConfigBase base : ALL) {
                if (base instanceof fi.dy.masa.malilib.config.IConfigBoolean bool && json.has(base.getName())) {
                    bool.setBooleanValue(json.get(base.getName()).getAsBoolean());
                }
            }
        } catch (Exception ex) {
            Fsa.LOGGER.warn("[fdevo_aux] 读开关状态失败 {}", file, ex);
        }
    }
}
