package com.fdevo.aux.gui;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.config.MaLiConfigs;
import com.fdevo.aux.fsa.client.FsaConfigs;
import com.fdevo.aux.fsa.client.MalilibInit;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.MaLiLibConfigs;
import fi.dy.masa.malilib.gui.GuiConfigsBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetListConfigOptions;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ModInfo;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 配置界面：骨架用 malilib 的 GuiConfigsBase（自带搜索框、悬停说明、按键绑定、滑条、恢复默认），
 * 顶部加 ASA 风格的 6 个标签：全部 / 优化 / 功能 / 配置 / FCA / 通用快捷键。
 *
 * <p>FCA 标签只放与 Fdevo 地毯附加包（fdevo-carpet-addition）联动的那些配置。
 */
public class FdevoConfigScreen extends GuiConfigsBase {

    /** 右上角切换器里本模组那一行的短名（表头是全名，见 ModSwitcherDropdown）。 */
    public static final String SWITCHER_NAME = "FAF";

    /** 右上角切换器的尺寸与位置（malilib 默认 130 宽会把 "Fdevo auxiliary function" 截断，这里放宽）。 */
    public static final int SWITCHER_WIDTH = 170;
    public static final int SWITCHER_HEIGHT = 18;
    public static final int SWITCHER_RIGHT_MARGIN = 15;
    public static final int SWITCHER_Y = 6;

    public static int switcherX(int guiWidth) {
        return guiWidth - SWITCHER_RIGHT_MARGIN - SWITCHER_WIDTH;
    }

    public static int switcherCenterX(int guiWidth) {
        return switcherX(guiWidth) + SWITCHER_WIDTH / 2;
    }

    public static int switcherCenterY() {
        return SWITCHER_Y + SWITCHER_HEIGHT / 2;
    }

    public enum Tab {
        ALL("fdevo_aux.tab.all"),
        OPTIMIZATION("fdevo_aux.tab.optimization"),
        FEATURES("fdevo_aux.tab.features"),
        CONFIG("fdevo_aux.tab.config"),
        FCA("fdevo_aux.tab.fca"),
        KEYBINDS("fdevo_aux.tab.keybinds");

        private final String translationKey;

        Tab(String translationKey) {
            this.translationKey = translationKey;
        }

        public String displayName() {
            return StringUtils.translate(this.translationKey);
        }
    }

    // ---------------- 各标签的内容（唯一的定义处，界面和自动验收都读这里） ----------------

    /** 优化：只放开关（关闭云层、NBT 自动补全、无缝彩色玻璃）。 */
    public static final List<IConfigBase> OPTIMIZATION_TAB = List.of(
            MaLiConfigs.CLOUD_OFF,
            MaLiConfigs.FAST_QUIT,
            MaLiConfigs.IGNORE_PACK_COMPAT,
            MaLiConfigs.DISABLE_LOADING_LOGO,
            MaLiConfigs.CUSTOM_SPLASH,
            MaLiConfigs.SPLASH_FILE,
            MaLiConfigs.SPLASH_SCALE,
            MaLiConfigs.SPLASH_FPS,
            FsaConfigs.NBT_AUTOCOMPLETE,
            FsaConfigs.SEAMLESS_GLASS);

    /** 配置：颜色、文案、启动画面的路径 / 官方图标开关等「值」类选项。 */
    public static final List<IConfigBase> CONFIG_TAB = List.of(
            // 手写路径（绝对路径 / 别的目录 / 网络盘）——下拉框扫不到的东西只能靠它
            MaLiConfigs.SPLASH_PATH,
            // 启动画面上要不要盖官方那块 Mojang Studios 图标
            MaLiConfigs.SPLASH_LOGO,
            FsaConfigs.HIGHLIGHT_COLOR,
            FsaConfigs.JOIN_COLOR,
            FsaConfigs.JOIN_MESSAGE,
            FsaConfigs.QUIT_COLOR,
            FsaConfigs.QUIT_MESSAGE,
            FsaConfigs.DEATH_COLOR,
            FsaConfigs.KILL_COLOR,
            FsaConfigs.DEATH_MESSAGE);

    /** 功能：每个功能一行——开关和它的绑定键在同一个 ConfigBooleanHotkeyed 里，不再拆两行。 */
    public static final List<IConfigBase> FEATURE_TAB = List.of(
            MaLiConfigs.AUTO_REPLANT,
            FsaConfigs.PLAYER_HIGHLIGHT,
            FsaConfigs.AUTO_TOOL_SWITCH,
            FsaConfigs.RAINBOW_HIGHLIGHT,
            FsaConfigs.SHOW_SLOT_LOCKS,
            FsaConfigs.COMMAND_HINTS,
            FsaConfigs.ENABLE_SORTING,
            FsaConfigs.ENABLE_LOCKING,
            FsaConfigs.HIGHLIGHT_FLUID_SOURCES,
            FsaConfigs.AUTO_LANDING_WATER,
            FsaConfigs.CUSTOM_CHAT_MESSAGES);
            // 侦测器选区 / 区块加载范围属于 FCA 联动项，只出现在 FCA 标签里，避免「全部」里重复一行。

    /** FCA：与 Fdevo 地毯附加包联动的配置（侦测器选区、区块加载范围）。 */
    public static final List<IConfigBase> FCA_TAB = List.of(
            FsaConfigs.OBSERVER_ZONE_BOX,
            FsaConfigs.OBSERVER_ZONE_COLOR,
            FsaConfigs.OBSERVER_ZONE_WAND,
            FsaConfigs.CHUNK_VIEW,
            FsaConfigs.CHUNK_VIEW_COLOR,
            MaLiConfigs.CHUNK_VIEW_STRONG_COLOR,
            MaLiConfigs.CHUNK_VIEW_MODE,
            MaLiConfigs.CHUNK_VIEW_STRONG_ANY,
            // 扫地机名单：扫地机本身是附加包的规则 fdevoSweeper，这里只编辑名单。
            MaLiConfigs.SWEEPER_WHITELIST,
            MaLiConfigs.SWEEPER_BLACKLIST,
            // 投影容器：准星对着投影里的容器按这个键，直接打开它的界面挑「被替换物」（联动 FCA）。
            MaLiConfigs.HOTKEY_OPEN_PROJECTED_CONTAINER);

    /** 通用快捷键：本模组所有能改键的项（打开界面 + 自动补种 + 移植过来的全部热键）。 */
    public static final List<IConfigBase> KEYBIND_TAB = List.copyOf(collectHotkeys());

    /** 全部：把上面几个标签的内容按分区拼起来，等于「所有内容」。 */
    public static final List<IConfigBase> ALL_TAB = List.copyOf(collectAll());

    private static Set<IConfigBase> collectHotkeys() {
        Set<IConfigBase> set = new LinkedHashSet<>();
        // 打开界面 + 自动补种（带开关，按键在同一条配置对象里）
        set.addAll(MaLiConfigs.HOTKEYS);
        // 移植过来的：13 个「开关+键」+ 3 个纯动作热键（整理 / 锁定槽位 / 一键切换）
        set.addAll(FsaConfigs.HOTKEYS);
        return set;
    }

    private static Set<IConfigBase> collectAll() {
        Set<IConfigBase> set = new LinkedHashSet<>();
        set.addAll(OPTIMIZATION_TAB);
        set.addAll(FEATURE_TAB);
        set.addAll(CONFIG_TAB);
        set.addAll(FCA_TAB);
        set.addAll(KEYBIND_TAB);
        return set;
    }

    private static Tab tab = Tab.ALL;

    /** 标签按钮的 GUI 坐标（供自动验收点击用；窗口坐标 = GUI 坐标 × guiScale）。 */
    public record Rect(int x, int y, int width, int height) {
        public double centerX() {
            return this.x + this.width / 2.0D;
        }

        public double centerY() {
            return this.y + this.height / 2.0D;
        }
    }

    /** 标签按钮本身（宽度要等 malilib 按当前语言算完才准，所以坐标从控件实时读）。 */
    private static final Map<Tab, ButtonGeneric> TAB_BUTTONS = new EnumMap<>(Tab.class);

    private static ModInfo modInfo;

    public static Rect tabRect(Tab which) {
        ButtonGeneric button = TAB_BUTTONS.get(which);
        if (button == null) {
            return null;
        }
        return new Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight());
    }

    /**
     * 把本模组登记进 malilib 的配置界面注册表。
     * 必须在客户端启动时调用：这样**别的**模组（例如 Tweakeroo / Litematica）的配置界面右上角
     * 切换器里也能直接看到并切换到我们这一页，而不是等进过一次我们的界面才出现。
     */
    public static ModInfo registerModInfo() {
        if (modInfo != null) {
            return modInfo;
        }
        try {
            ModInfo found = Registry.CONFIG_SCREEN.getModInfoFromConfigScreen(FdevoConfigScreen.class);
            if (found != null) {
                modInfo = found;
                return found;
            }
        } catch (Exception e) {
            FdevoAux.LOGGER.debug("[fdevo_aux] 尚未登记到 malilib 配置切换器: {}", e.getMessage());
        }

        ModInfo info = new ModInfo(MaLiConfigs.MOD_ID, SWITCHER_NAME, () -> new FdevoConfigScreen(null));
        Registry.CONFIG_SCREEN.registerConfigScreenFactory(info);
        modInfo = info;
        FdevoAux.LOGGER.info("[fdevo_aux] 已登记到 malilib 配置切换器（名称 {}）", SWITCHER_NAME);
        return info;
    }

    public FdevoConfigScreen(Screen parent) {
        // 列表位置 (10, 50) 与 malilib 自己的配置界面一致，标签按钮放在它上面一行
        super(10, 50, MaLiConfigs.MOD_ID, parent, "fdevo_aux.gui.title");
    }

    public static Tab currentTab() {
        return tab;
    }

    public static void setTab(Tab newTab) {
        tab = newTab;
    }

    @Override
    public void initGui() {
        super.initGui();
        // 每次打开界面/切标签都重扫一遍 config/fdevo_aux/splash：刚拷进去的素材不用重启游戏
        MaLiConfigs.refreshSplashSelection();
        this.clearOptions();
        TAB_BUTTONS.clear();

        int x = 10;
        int y = 26;

        for (Tab current : Tab.values()) {
            x += this.createTabButton(x, y, current) + 2;
        }

        FdevoAux.LOGGER.info("[fdevo_aux] gui {}x{} listX={} listY={} browser={}x{} configWidth={}",
                this.width, this.height, this.getListX(), this.getListY(),
                this.getBrowserWidth(), this.getBrowserHeight(), this.configWidth);
    }

    /**
     * 替换 malilib 默认的模组切换器：表头（收起时）显示全名，展开后的列表里本模组显示 FAF。
     */
    @Override
    protected void buildConfigSwitcher() {
        if (!MaLiLibConfigs.Generic.ENABLE_CONFIG_SWITCHER.getBooleanValue()) {
            return;
        }

        ModInfo self = registerModInfo();
        List<ModInfo> all = Registry.CONFIG_SCREEN.getAllModsWithConfigScreens();

        this.modSwitchWidget = new ModSwitcherDropdown(
                switcherX(GuiUtils.getScaledWindowWidth()), SWITCHER_Y,
                SWITCHER_WIDTH, SWITCHER_HEIGHT, 200, 10,
                all, self, StringUtils.translate("fdevo_aux.gui.name"), MaLiConfigs.MOD_ID);
        this.addWidget(this.modSwitchWidget);
    }

    private int createTabButton(int x, int y, Tab current) {
        ButtonGeneric button = new ButtonGeneric(x, y, -1, 20, current.displayName());
        button.setEnabled(tab != current);
        // malilib 的宽度是按当前语言的文字算完的，先算一次再做布局
        button.updateDisplayString();

        this.addButton(button, (btn, mouseButton) -> {
            tab = current;
            this.clearOptions();
            if (this.getListWidget() instanceof WidgetListConfigOptions list) {
                list.resetScrollbarPosition();
            }
            this.initGui();
        });

        TAB_BUTTONS.put(current, button);
        return button.getWidth();
    }

    @Override
    protected void onSettingsChanged() {
        super.onSettingsChanged();
        // 界面上任何改动 → 立刻同步进 FdevoConfig（界面关闭时 malilib 还会调 save()）
        MaLiConfigs.syncToModel();
    }

    @Override
    public List<ConfigOptionWrapper> getConfigs() {
        List<ConfigOptionWrapper> list = new ArrayList<>();

        switch (tab) {
            case ALL -> {
                list.add(new ConfigOptionWrapper("fdevo_aux.gui.section.optimization"));
                list.addAll(ConfigOptionWrapper.createFor(OPTIMIZATION_TAB));
                list.add(new ConfigOptionWrapper("fdevo_aux.gui.section.features"));
                list.addAll(ConfigOptionWrapper.createFor(FEATURE_TAB));
                if (!CONFIG_TAB.isEmpty()) {
                    list.add(new ConfigOptionWrapper("fdevo_aux.gui.section.config"));
                    list.addAll(ConfigOptionWrapper.createFor(CONFIG_TAB));
                }
                list.add(new ConfigOptionWrapper("fdevo_aux.gui.section.fca"));
                list.addAll(ConfigOptionWrapper.createFor(FCA_TAB));
                list.add(new ConfigOptionWrapper("fdevo_aux.gui.section.keybinds"));
                list.addAll(ConfigOptionWrapper.createFor(KEYBIND_TAB));
            }
            case OPTIMIZATION -> list.addAll(ConfigOptionWrapper.createFor(OPTIMIZATION_TAB));
            case FEATURES -> list.addAll(ConfigOptionWrapper.createFor(FEATURE_TAB));
            case CONFIG -> {
                if (CONFIG_TAB.isEmpty()) {
                    list.add(new ConfigOptionWrapper("fdevo_aux.gui.empty.config"));
                } else {
                    list.addAll(ConfigOptionWrapper.createFor(CONFIG_TAB));
                }
            }
            case FCA -> list.addAll(ConfigOptionWrapper.createFor(FCA_TAB));
            case KEYBINDS -> list.addAll(ConfigOptionWrapper.createFor(KEYBIND_TAB));
        }

        return list;
    }

    /** 给测试/调试用：把某一组配置原样列出，验证分组没漏项。 */
    public static List<IConfigBase> configsFor(Tab which) {
        return switch (which) {
            case OPTIMIZATION -> OPTIMIZATION_TAB;
            case FEATURES -> FEATURE_TAB;
            case CONFIG -> CONFIG_TAB;
            case FCA -> FCA_TAB;
            case KEYBINDS -> KEYBIND_TAB;
            case ALL -> ALL_TAB;
        };
    }
}
