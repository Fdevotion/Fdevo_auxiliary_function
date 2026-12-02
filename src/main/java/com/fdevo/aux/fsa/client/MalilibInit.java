package com.fdevo.aux.fsa.client;

import com.fdevo.aux.fsa.Fsa;

import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.event.InitializationHandler;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.hotkeys.IHotkey;
import fi.dy.masa.malilib.hotkeys.IKeybindManager;
import fi.dy.masa.malilib.hotkeys.IKeybindProvider;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import fi.dy.masa.malilib.hotkeys.KeybindSettings;
import fi.dy.masa.malilib.interfaces.IInitializationHandler;
import fi.dy.masa.malilib.util.InfoUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;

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

    /** 整理和锁定只在界面里触发。 */
    private static final KeybindSettings SCREEN_PRESS = KeybindSettings.create(
            KeybindSettings.Context.GUI, KeyAction.PRESS, false, true, false, false);
    private static final KeybindSettings ANY_PRESS = KeybindSettings.create(
            KeybindSettings.Context.ANY, KeyAction.PRESS, false, true, false, false);

    /** 纯动作类热键（没有开关）。 */
    public static final ConfigHotkey SORT_INVENTORY =
            new ConfigHotkey("sortInventory", "", SCREEN_PRESS, "Sort the player's inventory");
    public static final ConfigHotkey TOGGLE_LOCKED_SLOT =
            new ConfigHotkey("toggleLockedSlot", "", SCREEN_PRESS,
                    "Lock/unlock the hovered player inventory slot");
    public static final ConfigHotkey TOGGLE_SORT_LOCK =
            new ConfigHotkey("toggleSortLock", "", ANY_PRESS,
                    "Toggle both inventory sorting and slot locking");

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
        list.add(FsaConfigs.ENABLE_SORTING);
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
        FsaConfigs.ENABLE_SORTING.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a启用物品整理§r", FsaConfigs.ENABLE_SORTING, null));
        FsaConfigs.ENABLE_LOCKING.getKeybind().setCallback((action, keybind) ->
                action == KeyAction.PRESS && toggle("§a启用槽位锁定§r", FsaConfigs.ENABLE_LOCKING, on -> {
                    if (!on) {
                        LockMode.setActive(false);
                    }
                }));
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

        SORT_INVENTORY.getKeybind().setCallback((action, keybind) -> {
            Minecraft mc = Minecraft.getInstance();
            if (action == KeyAction.PRESS && FsaConfigs.ENABLE_SORTING.getBooleanValue()
                    && mc.getConnection() != null && isInventoryOrChest(mc)) {
                Fsa.LOGGER.info("FSA hotkey sort_inventory pressed");
                FsaClientNet.sendSortInventory();
                return true;
            }
            return false;
        });

        TOGGLE_LOCKED_SLOT.getKeybind().setCallback((action, keybind) -> {
            if (action != KeyAction.PRESS) {
                return false;
            }
            Minecraft mc = Minecraft.getInstance();
            Fsa.LOGGER.info("FSA hotkey toggleLockedSlot pressed, screen={}",
                    mc.gui == null || mc.gui.screen() == null ? "null" : mc.gui.screen().getClass().getName());
            if (mc.player == null || mc.gui == null || !FsaConfigs.ENABLE_LOCKING.getBooleanValue()
                    || !isInventoryOrChest(mc)) {
                return false;
            }
            // 进入/退出锁定选择模式；点击槽位时才真正锁定
            LockMode.toggle();
            Fsa.LOGGER.info("FSA lock mode active={}", LockMode.isActive());
            return true;
        });

        TOGGLE_SORT_LOCK.getKeybind().setCallback((action, keybind) -> {
            if (action == KeyAction.PRESS) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    boolean on = !(FsaConfigs.ENABLE_SORTING.getBooleanValue()
                            && FsaConfigs.ENABLE_LOCKING.getBooleanValue());
                    FsaConfigs.ENABLE_SORTING.setBooleanValue(on);
                    FsaConfigs.ENABLE_LOCKING.setBooleanValue(on);
                    if (!on) {
                        LockMode.setActive(false);
                    }
                    FsaConfigs.INSTANCE.save();
                    InfoUtils.printBooleanConfigToggleMessage("§a物品整理与槽位锁定§r", on);
                    return true;
                }
            }
            return false;
        });

        InputEventHandler.getKeybindManager().registerKeybindProvider(new IKeybindProvider() {
            @Override
            public void addKeysToMap(IKeybindManager manager) {
                for (ConfigBooleanHotkeyed config : toggles()) {
                    manager.addKeybindToMap(config.getKeybind());
                }
                manager.addKeybindToMap(SORT_INVENTORY.getKeybind());
                manager.addKeybindToMap(TOGGLE_LOCKED_SLOT.getKeybind());
                manager.addKeybindToMap(TOGGLE_SORT_LOCK.getKeybind());
            }

            @Override
            public void addHotkeys(IKeybindManager manager) {
                List<IHotkey> hotkeys = new ArrayList<>(toggles());
                hotkeys.add(SORT_INVENTORY);
                hotkeys.add(TOGGLE_LOCKED_SLOT);
                hotkeys.add(TOGGLE_SORT_LOCK);
                manager.addHotkeysForCategory("FSA", "fdevo_aux", hotkeys);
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
}
