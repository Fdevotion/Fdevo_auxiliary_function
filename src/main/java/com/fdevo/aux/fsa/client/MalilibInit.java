package com.fdevo.aux.fsa.client;

import com.fdevo.aux.fsa.Fsa;

import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.event.InitializationHandler;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.hotkeys.IKeybindManager;
import fi.dy.masa.malilib.hotkeys.IKeybindProvider;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import fi.dy.masa.malilib.interfaces.IInitializationHandler;
import fi.dy.masa.malilib.util.InfoUtils;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * MaLiLib 相关初始化（只在客户端且安装了 malilib 时加载）。
 *
 * <p>带开关的功能都是 {@link ConfigBooleanHotkeyed}：开关和按键在同一行，
 * 按键回调在这里统一挂上。</p>
 */
public final class MalilibInit implements IInitializationHandler {
    private static final MalilibInit INSTANCE = new MalilibInit();

    /** 界面按键兜底路径的防抖时间戳，避免与 malilib 的派发重复执行。 */
    private static long lastScreenKeyNanos;

    private MalilibInit() {
    }

    /** 只允许在玩家背包或箱子类容器界面里整理/锁定。 */
    private static boolean isInventoryOrChest(Minecraft mc) {
        if (mc.gui == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return false;
        }
        return screen.getMenu() instanceof InventoryMenu || screen.getMenu() instanceof ChestMenu
                || screen instanceof CreativeModeInventoryScreen;
    }

    /** 所有「开关 + 快捷键」的配置，回调统一在这里挂。 */
    private static List<ConfigBooleanHotkeyed> toggles() {
        List<ConfigBooleanHotkeyed> list = new ArrayList<>();
        list.add(FsaConfigs.PLAYER_HIGHLIGHT);
        list.add(FsaConfigs.AUTO_TOOL_SWITCH);
        list.add(FsaConfigs.RAINBOW_HIGHLIGHT);
        list.add(FsaConfigs.SHOW_SLOT_LOCKS);
        list.add(FsaConfigs.COMMAND_HINTS);
        list.add(FsaConfigs.ENABLE_LOCKING);
        list.add(FsaConfigs.NBT_AUTOCOMPLETE);
        list.add(FsaConfigs.HIGHLIGHT_FLUID_SOURCES);
        list.add(FsaConfigs.AUTO_LANDING_WATER);
        list.add(FsaConfigs.CUSTOM_CHAT_MESSAGES);
        list.add(FsaConfigs.OBSERVER_ZONE_BOX);
        list.add(FsaConfigs.CHUNK_VIEW);
        return list;
    }

    public static void init() {
        FsaConfigs.PLAYER_HIGHLIGHT.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a玩家彩色高亮§r", FsaConfigs.PLAYER_HIGHLIGHT, null));
        FsaConfigs.AUTO_TOOL_SWITCH.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a替换工具增强§r", FsaConfigs.AUTO_TOOL_SWITCH, null));
        FsaConfigs.RAINBOW_HIGHLIGHT.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a彩色流动高亮§r", FsaConfigs.RAINBOW_HIGHLIGHT, null));
        FsaConfigs.SHOW_SLOT_LOCKS.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a显示槽位锁§r", FsaConfigs.SHOW_SLOT_LOCKS, null));
        FsaConfigs.COMMAND_HINTS.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a指令中文提示§r", FsaConfigs.COMMAND_HINTS, null));
        // 「槽位锁定」这一行：是/否 管开关，后面的按键在背包/箱子界面里按下就切到「点选模式」
        FsaConfigs.ENABLE_LOCKING.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && performLockToggle());
        FsaConfigs.NBT_AUTOCOMPLETE.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§aNBT 自动补全§r", FsaConfigs.NBT_AUTOCOMPLETE, null));
        FsaConfigs.HIGHLIGHT_FLUID_SOURCES.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a高亮流体源§r", FsaConfigs.HIGHLIGHT_FLUID_SOURCES, on -> {
                    if (on) {
                        FluidHighlight.refreshNow();
                    }
                }));
        FsaConfigs.AUTO_LANDING_WATER.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a落地保护§r", FsaConfigs.AUTO_LANDING_WATER, null));
        FsaConfigs.CUSTOM_CHAT_MESSAGES.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a自定义聊天提示§r", FsaConfigs.CUSTOM_CHAT_MESSAGES,
                        on -> FsaClientNet.sendChatConfig()));
        FsaConfigs.OBSERVER_ZONE_BOX.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a显示侦测器选区§r", FsaConfigs.OBSERVER_ZONE_BOX, null));
        FsaConfigs.CHUNK_VIEW.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a区块加载范围§r", FsaConfigs.CHUNK_VIEW, null));

        InputEventHandler.getKeybindManager().registerKeybindProvider(new IKeybindProvider() {
            @Override
            public void addKeysToMap(IKeybindManager manager) {
                for (ConfigBooleanHotkeyed config : toggles()) {
                    manager.addKeybindToMap(config.getKeybind());
                }
            }

            @Override
            public void addHotkeys(IKeybindManager manager) {
                manager.addHotkeysForCategory("FSA", "fdevo_aux", new ArrayList<>(toggles()));
            }
        });

        // 等 MaLiLib 初始化完成后再注册配置界面，保证它会出现在配置界面下拉列表里
        InitializationHandler.getInstance().registerInitializationHandler(INSTANCE);
    }

    @Override
    public void registerModHandlers() {
        ConfigManager.getInstance().registerConfigHandler(Fsa.MOD_ID, FsaConfigs.INSTANCE);
        FsaConfigs.INSTANCE.load();
        // 配置里的自定义按键要在加载后重建映射，否则启动后仍是默认键
        InputEventHandler.getKeybindManager().updateUsedKeys();
    }

    /** 热键按下时翻转开关：写值（会触发已挂的值变更回调）+ 存盘 + 动作栏提示。 */
    private static boolean toggle(String label, ConfigBoolean config, Consumer<Boolean> extra) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        boolean on = !config.getBooleanValue();
        config.setBooleanValue(on);
        if (extra != null) {
            extra.accept(on);
        }
        FsaConfigs.INSTANCE.save();
        InfoUtils.printBooleanConfigToggleMessage(label, on);
        return true;
    }

    // ------------------------------------------------------------------
    // 「槽位锁定」的动作入口
    // 配置页那一行：是/否 = 开关，后面的按键 = 在背包/箱子界面里按下就切到「点选模式」
    // ------------------------------------------------------------------

    /**
     * 切换「点选模式」：按一次，界面里所有可锁定的槽位描红框，左键点哪格锁哪格；
     * 再按一次退出。
     *
     * <p>只在玩家背包 / 箱子 / 创造背包界面里生效，并且要求「槽位锁定」开关是开的，
     * 不满足就用动作栏说清楚原因，避免按了没反应。</p>
     */
    public static boolean performLockToggle() {
        Minecraft mc = Minecraft.getInstance();
        Fsa.LOGGER.info("FSA lock toggle probe: player={} enabled={} screen={} menu={}",
                mc.player != null, FsaConfigs.ENABLE_LOCKING.getBooleanValue(),
                mc.gui == null || mc.gui.screen() == null ? "null" : mc.gui.screen().getClass().getSimpleName(),
                mc.gui == null || mc.gui.screen() == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> s)
                        ? "null" : s.getMenu().getClass().getSimpleName());
        if (mc.player == null) {
            return false;
        }
        if (!FsaConfigs.ENABLE_LOCKING.getBooleanValue()) {
            if (Fsa.LOGGER.isDebugEnabled()) {
                Fsa.LOGGER.debug("FSA lock press ignored: feature disabled");
            }
            return false;
        }
        if (!isInventoryOrChest(mc)) {
            // 这里刻意不弹动作栏提示：在野外/合成台按到绑定键是很常见的手滑，
            // 每次都糊一句「请先打开背包或箱子」会显得很吵。真要排查就看 debug 日志。
            if (Fsa.LOGGER.isDebugEnabled()) {
                Fsa.LOGGER.debug("FSA lock press ignored: not in inventory/chest screen");
            }
            return false;
        }
        LockMode.toggle();
        hint(LockMode.isActive() ? "fdevo_aux.hint.lock_mode_on" : "fdevo_aux.hint.lock_mode_off");
        Fsa.LOGGER.info("FSA action lock mode active={}", LockMode.isActive());
        return true;
    }

    /** 切换某个物品栏槽位的锁定状态：先改客户端，再通知服务端。 */
    public static boolean toggleLockAt(int index) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        boolean locked = !LockedSlotsClient.isLocked(index);
        LockedSlotsClient.setLocked(index, locked);
        FsaClientNet.sendLockSlot(index, locked);
        InfoUtils.printActionbarMessage(StringUtils.translate(
                locked ? "fdevo_aux.message.slot_locked" : "fdevo_aux.message.slot_unlocked", index));
        Fsa.LOGGER.info("FSA action lock slot={} locked={}", index, locked);
        return locked;
    }

    /**
     * 容器界面里按下某个键时由 mixin 转过来：如果这个键正是「槽位锁定」绑的键，
     * 就直接切换点选模式。
     *
     * <p>为什么还要这一层：malilib 的热键是在原始键盘事件里派发的，个别界面下会被提前吞掉，
     * 表现为「绑了键却没反应」。这里按界面自己的按键事件再兜一次；malilib 已经处理过时
     * 这里收不到这个键，所以不会重复执行（另外还有 150ms 的防抖）。</p>
     */
    public static boolean handleScreenKey(KeyEvent event) {
        int key = event.key();
        if (key <= 0) {
            return false;
        }
        long now = System.nanoTime();
        if (now - lastScreenKeyNanos < 150_000_000L) {
            return false;
        }
        if (isBoundTo(FsaConfigs.ENABLE_LOCKING, key)) {
            lastScreenKeyNanos = now;
            Fsa.LOGGER.info("FSA screen key matched lock (key={}, screen={})", key,
                    Minecraft.getInstance().gui.screen() == null
                            ? "null" : Minecraft.getInstance().gui.screen().getClass().getSimpleName());
            return performLockToggle();
        }
        return false;
    }

    private static boolean isBoundTo(ConfigBooleanHotkeyed config, int key) {
        return config.getKeybind().getKeys().contains(key);
    }

    private static void hint(String key) {
        InfoUtils.printActionbarMessage(StringUtils.translate(key));
    }
}
