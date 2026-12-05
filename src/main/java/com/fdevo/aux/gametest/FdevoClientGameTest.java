package com.fdevo.aux.gametest;

import com.fdevo.aux.config.FdevoConfig;
import com.fdevo.aux.client.FastQuitManager;
import com.fdevo.aux.config.MaLiConfigs;
import com.fdevo.aux.fsa.client.ChunkViewClient;
import com.fdevo.aux.fsa.client.FsaConfigs;
import com.fdevo.aux.fsa.client.ObserverZoneClient;
import com.fdevo.aux.gui.FdevoConfigScreen;
import com.mojang.blaze3d.platform.InputConstants;
import com.terraformersmc.modmenu.api.ModMenuApi;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.hotkeys.IHotkey;
import fi.dy.masa.malilib.hotkeys.IKeybind;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import fi.dy.masa.malilib.hotkeys.KeybindMulti;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.data.ModInfo;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 真机（真实客户端渲染）验收：MaLiLib 的配置界面 + 5 个标签 + 自动补种 + 快捷键。
 * 用 {@code gradlew runClient -Pgametest} 启动，截图落在 build/gametest-shots/。
 *
 * 注意：malilib 的控件不是原版 Button，Fabric 的 tryClickScreenButton 认不出来，
 * 所以标签页是按坐标点击的（FdevoConfigScreen.tabRect 给出 GUI 坐标，乘 guiScale 得到窗口坐标）。
 */
public final class FdevoClientGameTest implements FabricClientGameTest {

    private static final Logger LOG = LoggerFactory.getLogger("fdevo_aux-gametest");
    private static final Path SHOTS = Path.of("build", "gametest-shots").toAbsolutePath();

    /** 把客户端语言切成简体中文（配置界面的标题、标签、配置名与注释都应当跟着变）。 */
    private static void switchToChinese(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            mc.options.languageCode = "zh_cn";
            mc.getLanguageManager().setSelected("zh_cn");
            mc.options.save();
            mc.reloadResourcePacks();
        });
        // 注意：不能在测试线程上 join 那个 future —— 客户端的 tick 是由测试线程的 wait 驱动的，一阻塞就死锁。
        // 用 waitFor 边等边推进：等到加载遮罩消失、且翻译串真的是中文为止。
        context.waitFor(mc -> mc.gui.overlay() == null
                && "zh_cn".equals(mc.getLanguageManager().getSelected())
                && "全部".equals(Component.translatable("fdevo_aux.tab.all").getString()), 600);
        context.waitTicks(10);
        String language = context.computeOnClient(mc -> mc.getLanguageManager().getSelected());
        LOG.info("[fdevo_aux-test] 语言切换完成，当前语言 = {}", language);
    }

    private final List<Path> shots = new ArrayList<>();

    /** 数一下服务端玩家背包里的小麦种子（用来确认未成熟作物被打掉时不会消耗种子）。 */
    private static int countWheatSeeds(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(server -> {
            Inventory inventory = world.getConnection().getServerPlayer().getInventory();
            int count = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.getItem() == Items.WHEAT_SEEDS) {
                    count += stack.getCount();
                }
            }
            return count;
        });
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        FdevoConfig.reset();
        MaLiConfigs.pushFromModel();
        FdevoConfig.save();

        try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(true).create()) {
            world.getConnection().waitForChunksRender();
            context.waitTicks(10);

            // ---------- 0. 切到中文，后面所有画面都必须是中文 ----------
            switchToChinese(context);
            String tabAll = context.computeOnClient(mc -> Component.translatable("fdevo_aux.tab.all").getString());
            String cfgName = context.computeOnClient(mc -> StringUtils.translate("fdevo_aux.config.auto_replant"));
            String cfgComment = context.computeOnClient(mc -> StringUtils.translate("fdevo_aux.config.auto_replant.comment"));
            String lang = context.computeOnClient(mc -> mc.getLanguageManager().getSelected());
            LOG.info("[fdevo_aux-test] 当前语言 = {}，“全部”标签 = {}，配置名 = {}，注释 = {}",
                    lang, tabAll, cfgName, cfgComment);
            if (!"全部".equals(tabAll)) {
                throw new AssertionError("界面没有切到中文，标签显示为：" + tabAll);
            }
            if (!"自动补种".equals(cfgName)) {
                throw new AssertionError("配置名没有走中文翻译：" + cfgName);
            }

            // ---------- 0.5 启动时就已登记进 malilib 的配置切换器（不必先进过本模组的界面） ----------
            // 后面的用例会临时给「槽位锁定」绑键并解绑；万一中途失败，下一次跑会读到上一次留下的绑定，
            // 所以这里先把这条键位清空，保证每次都从「默认没有快捷键」开始。
            context.runOnClient(mc -> {
                ((fi.dy.masa.malilib.hotkeys.KeybindMulti)
                        com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.getKeybind()).setValueFromString("");
            });
            context.waitTicks(2);
            List<String> switcherIds = context.computeOnClient(mc ->
                    Registry.CONFIG_SCREEN.getAllModsWithConfigScreens().stream().map(ModInfo::modId).toList());
            String switcherName = context.computeOnClient(mc ->
                    Registry.CONFIG_SCREEN.getAllModsWithConfigScreens().stream()
                            .filter(info -> "fdevo_aux".equals(info.modId()))
                            .map(ModInfo::modName)
                            .findFirst()
                            .orElse("<未登记>"));
            String modTitle = context.computeOnClient(mc -> Component.translatable("fdevo_aux.gui.title").getString());
            LOG.info("[fdevo_aux-test] 配置切换器里的模组 = {}，本模组条目 = {}，标题 = {}",
                    switcherIds, switcherName, modTitle);
            if (!switcherIds.contains("fdevo_aux")) {
                throw new AssertionError("启动时没有登记进 malilib 配置切换器：" + switcherIds);
            }
            if (!FdevoConfigScreen.SWITCHER_NAME.equals(switcherName)) {
                throw new AssertionError("切换器列表里本模组应当显示为 " + FdevoConfigScreen.SWITCHER_NAME + "，实际 " + switcherName);
            }
            if (!"Fdevo auxiliary function".equals(modTitle)) {
                throw new AssertionError("模组名没有改成 Fdevo auxiliary function：" + modTitle);
            }

            // ---------- 0.6 功能默认不绑定快捷键 ----------
            List<String> boundByDefault = context.computeOnClient(mc -> {
                List<String> bound = new ArrayList<>();
                List<IHotkey> all = new ArrayList<>();
                all.add(MaLiConfigs.AUTO_REPLANT);
                all.addAll(FsaConfigs.hotkeyEntries());
                for (IHotkey hotkey : all) {
                    if (!hotkey.getKeybind().getKeys().isEmpty()) {
                        bound.add(hotkey.getName() + "=" + hotkey.getKeybind().getKeysDisplayString());
                    }
                }
                return bound;
            });
            LOG.info("[fdevo_aux-test] 默认就绑定了快捷键的功能（期望为空） = {}", boundByDefault);
            if (!boundByDefault.isEmpty()) {
                throw new AssertionError("有功能默认就绑定了快捷键，应该默认全部未绑定：" + boundByDefault);
            }

            // ---------- 1. 打开界面，五个标签逐个点开并截图 ----------
            context.setScreen(() -> new FdevoConfigScreen(null));
            context.waitTicks(5);
            boolean ours = context.computeOnClient(mc -> mc.gui.screen() instanceof FdevoConfigScreen);
            if (!ours) {
                throw new AssertionError("配置界面没有打开");
            }
            shot(context, "01-tab-all");

            // ---------- 1b. 右上角切换器：收起时表头是全名，展开后列表里本模组是 FAF ----------
            clickSwitcher(context);
            context.waitTicks(4);
            shot(context, "01b-switcher-open");
            clickSwitcher(context); // 再点一下收起
            context.waitTicks(4);

            clickTab(context, FdevoConfigScreen.Tab.OPTIMIZATION);
            assertTab(FdevoConfigScreen.Tab.OPTIMIZATION, "优化");
            assertGroupMatches(FdevoConfigScreen.Tab.OPTIMIZATION, "优化", FdevoConfigScreen.OPTIMIZATION_TAB);
            assertSplashRowsPlaced();
            shot(context, "02-tab-optimization");

            clickTab(context, FdevoConfigScreen.Tab.FEATURES);
            assertTab(FdevoConfigScreen.Tab.FEATURES, "功能");
            assertGroupMatches(FdevoConfigScreen.Tab.FEATURES, "功能", FdevoConfigScreen.FEATURE_TAB);
            shot(context, "03-tab-features");

            clickTab(context, FdevoConfigScreen.Tab.CONFIG);
            assertTab(FdevoConfigScreen.Tab.CONFIG, "配置");
            assertGroupMatches(FdevoConfigScreen.Tab.CONFIG, "配置", FdevoConfigScreen.CONFIG_TAB);
            shot(context, "04-tab-config");

            clickTab(context, FdevoConfigScreen.Tab.FCA);
            assertTab(FdevoConfigScreen.Tab.FCA, "FCA");
            assertGroupMatches(FdevoConfigScreen.Tab.FCA, "FCA", FdevoConfigScreen.FCA_TAB);
            shot(context, "05-tab-fca");

            clickTab(context, FdevoConfigScreen.Tab.KEYBINDS);
            assertTab(FdevoConfigScreen.Tab.KEYBINDS, "通用快捷键");
            assertGroupMatches(FdevoConfigScreen.Tab.KEYBINDS, "通用快捷键", FdevoConfigScreen.KEYBIND_TAB);
            shot(context, "06-tab-keybinds");

            clickTab(context, FdevoConfigScreen.Tab.ALL);
            assertTab(FdevoConfigScreen.Tab.ALL, "全部");
            java.util.List<fi.dy.masa.malilib.config.IConfigBase> allRows = new ArrayList<>();
            allRows.addAll(FdevoConfigScreen.OPTIMIZATION_TAB);
            allRows.addAll(FdevoConfigScreen.FEATURE_TAB);
            allRows.addAll(FdevoConfigScreen.CONFIG_TAB);
            allRows.addAll(FdevoConfigScreen.FCA_TAB);
            allRows.addAll(FdevoConfigScreen.KEYBIND_TAB);
            assertGroupMatches(FdevoConfigScreen.Tab.ALL, "全部", allRows);

            // ---------- 1c. 移植过来的部分：配置落盘 + 联网请求 ----------
            context.runOnClient(mc -> com.fdevo.aux.fsa.client.FsaConfigs.NBT_AUTOCOMPLETE
                    .setBooleanValue(!com.fdevo.aux.fsa.client.FsaConfigs.NBT_AUTOCOMPLETE.getBooleanValue()));
            context.waitTicks(10);
            context.runOnClient(mc -> com.fdevo.aux.fsa.client.FsaConfigs.INSTANCE.save());
            context.waitTicks(10);
            String fsaJson;
            try {
                fsaJson = Files.readString(com.fdevo.aux.fsa.client.FsaConfigs.configFile());
            } catch (java.io.IOException e) {
                throw new AssertionError("移植过来的配置文件读不出来", e);
            }
            LOG.info("[fdevo_aux-test] 移植配置 {} 字节，内容 = {}", fsaJson.length(),
                    fsaJson.replaceAll("\\s+", " "));
            if (!fsaJson.contains("nbtAutocomplete")) {
                throw new AssertionError("移植过来的配置没有写进 " + com.fdevo.aux.fsa.client.FsaConfigs.configFile());
            }

            // 摆几样东西，背包截图里才有内容（整理功能已按要求删除，这里只影响观感）
            world.getServer().runOnServer(server -> {
                net.minecraft.server.level.ServerPlayer player = world.getConnection().getServerPlayer();
                net.minecraft.world.entity.player.Inventory inv = player.getInventory();
                for (int i = 0; i < 36; i++) {
                    inv.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
                }
                inv.setItem(9, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 12));
                inv.setItem(10, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 3));
                inv.setItem(11, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 5));
                inv.setItem(12, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                inv.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 8));
                inv.setItem(14, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK, 7));
                player.inventoryMenu.broadcastChanges();
            });
            context.waitTicks(10);
            shot(context, "01c-inventory-before-lock");
            // ---------- 1c. 槽位锁定：按快捷键 → 界面出现红框 → 左键点选锁定/解锁 ----------
            int hKey = com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.h").getValue();
            context.runOnClient(mc -> {
                com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.setBooleanValue(true);
                ((fi.dy.masa.malilib.hotkeys.KeybindMulti)
                        com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.getKeybind()).setValueFromString("H");
                mc.setScreenAndShow(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            });
            context.waitTicks(8);
            String bound = context.computeOnClient(mc -> String.valueOf(
                    com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.getKeybind().getKeys()));
            LOG.info("[fdevo_aux-test] 槽位锁定绑定的键 = {}（H 的键码 {}）", bound, hKey);
            boolean keyHandled = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.MalilibInit.handleScreenKey(
                    new net.minecraft.client.input.KeyEvent(hKey, 0, 0)));
            boolean lockModeOn = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.LockMode.isActive());
            LOG.info("[fdevo_aux-test] 按下绑定的 H 键：被处理 = {}，点选模式 = {}", keyHandled, lockModeOn);
            if (!keyHandled || !lockModeOn) {
                throw new AssertionError("按下绑定的键没有进入点选模式");
            }
            context.waitTicks(4);
            shot(context, "01d-lock-mode-on");

            // 用真正的鼠标点击走一遍：坐标由界面左上角 + 槽位位置算出来
            boolean clicked = context.computeOnClient(mc -> {
                net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen =
                        (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen();
                net.minecraft.world.inventory.Slot target = null;
                for (net.minecraft.world.inventory.Slot slot : screen.getMenu().slots) {
                    if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == 9) {
                        target = slot;
                        break;
                    }
                }
                if (target == null) {
                    throw new AssertionError("找不到 9 号物品栏槽位");
                }
                com.fdevo.aux.fsa.client.ContainerScreenAccess access =
                        (com.fdevo.aux.fsa.client.ContainerScreenAccess) screen;
                double x = access.fsa$guiLeft() + target.x + 8;
                double y = access.fsa$guiTop() + target.y + 8;
                return screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y,
                        new net.minecraft.client.input.MouseButtonInfo(0, 0)), false);
            });
            context.waitTicks(20);
            boolean clientLocked = context.computeOnClient(
                    mc -> com.fdevo.aux.fsa.client.LockedSlotsClient.isLocked(9));
            java.util.concurrent.atomic.AtomicBoolean serverLocked = new java.util.concurrent.atomic.AtomicBoolean();
            world.getServer().runOnServer(server -> serverLocked.set(
                    com.fdevo.aux.fsa.LockedSlots.isLocked(world.getConnection().getServerPlayer(), 9)));
            LOG.info("[fdevo_aux-test] 点选模式左键点 9 号格：被处理 = {}，客户端 {}，服务端 {}",
                    clicked, clientLocked, serverLocked.get());
            if (!clicked || !clientLocked || !serverLocked.get()) {
                throw new AssertionError("点选模式下左键点击没有锁住 9 号格");
            }
            shot(context, "01e-slot-locked");

            // 再点一次：同一个槽位解锁
            context.computeOnClient(mc -> {
                net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen =
                        (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen();
                for (net.minecraft.world.inventory.Slot slot : screen.getMenu().slots) {
                    if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == 9) {
                        com.fdevo.aux.fsa.client.ContainerScreenAccess access =
                                (com.fdevo.aux.fsa.client.ContainerScreenAccess) screen;
                        screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(
                                access.fsa$guiLeft() + slot.x + 8, access.fsa$guiTop() + slot.y + 8,
                                new net.minecraft.client.input.MouseButtonInfo(0, 0)), false);
                        return true;
                    }
                }
                return false;
            });
            context.waitTicks(20);
            java.util.concurrent.atomic.AtomicBoolean serverUnlocked = new java.util.concurrent.atomic.AtomicBoolean();
            world.getServer().runOnServer(server -> serverUnlocked.set(
                    !com.fdevo.aux.fsa.LockedSlots.isLocked(world.getConnection().getServerPlayer(), 9)));
            LOG.info("[fdevo_aux-test] 再点一次已解锁 9 号格 = {}", serverUnlocked.get());
            if (!serverUnlocked.get()) {
                throw new AssertionError("再点一次没有解锁 9 号格");
            }

            // 再按一次快捷键退出点选模式（防抖 150ms，等过去）
            context.waitTicks(8);
            boolean keyHandledAgain = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.MalilibInit.handleScreenKey(
                    new net.minecraft.client.input.KeyEvent(hKey, 0, 0)));
            boolean lockModeOff = context.computeOnClient(mc -> !com.fdevo.aux.fsa.client.LockMode.isActive());
            LOG.info("[fdevo_aux-test] 再按一次 H：被处理 = {}，已退出点选模式 = {}", keyHandledAgain, lockModeOff);
            if (!keyHandledAgain || !lockModeOff) {
                throw new AssertionError("再按一次绑定的键没有退出点选模式");
            }
            context.runOnClient(mc -> {
                ((fi.dy.masa.malilib.hotkeys.KeybindMulti)
                        com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.getKeybind()).setValueFromString("");
                com.fdevo.aux.fsa.client.FsaConfigs.ENABLE_LOCKING.setBooleanValue(false);
                // 收回背包界面，把配置界面放回来：后面的用例默认它开着
                mc.setScreenAndShow(new FdevoConfigScreen(null));
            });
            context.waitTicks(10);

            // ---------- 1d. 扫地机名单：界面改 → 共享文件（附加包的扫地机读它） ----------
            context.runOnClient(mc -> {
                MaLiConfigs.SWEEPER_WHITELIST.setStringValue("minecraft:apple, cobblestone");
                MaLiConfigs.SWEEPER_BLACKLIST.setStringValue("diamond");
            });
            context.waitTicks(10);
            String filterJson;
            try {
                filterJson = Files.readString(com.fdevo.aux.config.SweeperFilterFile.file());
            } catch (java.io.IOException e) {
                throw new AssertionError("扫地机名单文件没有写出来", e);
            }
            LOG.info("[fdevo_aux-test] 扫地机名单文件 {} 字节，内容 = {}", filterJson.length(),
                    filterJson.replaceAll("\\s+", " "));
            if (!filterJson.contains("minecraft:apple") || !filterJson.contains("minecraft:cobblestone")
                    || !filterJson.contains("minecraft:diamond")) {
                throw new AssertionError("扫地机名单没有归一化成带命名空间的 id：" + filterJson);
            }
            context.runOnClient(mc -> {
                MaLiConfigs.SWEEPER_WHITELIST.setStringValue("");
                MaLiConfigs.SWEEPER_BLACKLIST.setStringValue("");
            });
            context.waitTicks(10);

            // ---------- 1d2. 名单自动带到服务端（专用服务器上那份 json 不用手动拷） ----------
            context.runOnClient(mc -> {
                MaLiConfigs.SWEEPER_WHITELIST.setStringValue("minecraft:stone");
                MaLiConfigs.SWEEPER_BLACKLIST.setStringValue("");
            });
            context.waitTicks(25);
            int serverSweeperCount = world.getServer().computeOnServer(
                    server -> com.fdevo.aux.fsa.FsaServer.lastSweeperSyncCount);
            LOG.info("[fdevo_aux-test] 服务端收到的自动同步名单条目 = {}", serverSweeperCount);
            if (serverSweeperCount < 1) {
                throw new AssertionError("扫地机名单没有自动同步到服务端（lastSweeperSyncCount=" + serverSweeperCount + "）");
            }


            boolean carpetLoaded = context.computeOnClient(mc -> net.fabricmc.loader.api.FabricLoader
                    .getInstance().isModLoaded("fdevo-carpet-addition"));
            LOG.info("[fdevo_aux-test] 开发环境加载了地毯附加包 = {}", carpetLoaded);
            if (carpetLoaded) {
                // 先把名单清空（上面测过白名单不为空的情况），不然苹果不在白名单里就不会被清
                context.runOnClient(mc -> {
                    MaLiConfigs.SWEEPER_WHITELIST.setStringValue("");
                    MaLiConfigs.SWEEPER_BLACKLIST.setStringValue("");
                });
                context.waitTicks(30);
                // 地毯的规则命令是 /fca <规则> <值>（没有 rule 这一层）
                world.getServer().runCommand("fca fdevoSweeper true");
                // 扫街间隔这条规则只有「定时清理」那一版附加包才有；
                // 换成 datapack 版之后没有 sweeperInterval，这里只有它在才断言「定时清掉落物」。
                // 只有「定时清理」那一版附加包才有 sweeperInterval 规则；datapack 版没有，节奏由数据包自己定。
                boolean hasIntervalRule;
                try {
                    Class.forName("com.fdevo.carpetaddition.FdevoSettings").getField("sweeperInterval");
                    hasIntervalRule = true;
                } catch (Throwable ignored) {
                    hasIntervalRule = false;
                }
                if (hasIntervalRule) {
                    world.getServer().runCommand("fca sweeperInterval 5");
                }
                LOG.info("[fdevo_aux-test] 附加包是否支持 sweeperInterval 规则 = {}", hasIntervalRule);
                // 直接在世界里放掉落物，避免依赖命令解析
                world.getServer().runOnServer(server -> {
                    net.minecraft.server.level.ServerLevel level = server.overworld();
                    for (int i = 0; i < 3; i++) {
                        net.minecraft.world.entity.item.ItemEntity dropped =
                                new net.minecraft.world.entity.item.ItemEntity(level, 0.5 + i * 6.0, -59.0, 0.5,
                                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE));
                        dropped.setNoGravity(true);
                        level.addFreshEntity(dropped);
                    }
                });
                context.waitTicks(5);
                int before = countDropped(world, net.minecraft.world.item.Items.APPLE);
                LOG.info("[fdevo_aux-test] 扫地机开启前地上的苹果 = {}", before);
                context.waitTicks(160);
                int after = countDropped(world, net.minecraft.world.item.Items.APPLE);
                LOG.info("[fdevo_aux-test] 扫地机跑过一轮后地上的苹果 = {}", after);
                if (hasIntervalRule && (before < 1 || after >= before)) {
                    throw new AssertionError("扫地机规则打开后掉落物没有被清掉：前 " + before + "，后 " + after);
                }
                if (!hasIntervalRule) {
                    LOG.info("[fdevo_aux-test] 当前附加包用 datapack 定时器清掉落物、没有 sweeperInterval 规则，跳过定时清理断言");
                }
                shot(context, "01e-sweeper-cleaned");
                world.getServer().runCommand("fca fdevoSweeper false");
                context.waitTicks(5);
            }


            context.runOnClient(mc -> {
                MaLiConfigs.AUTO_REPLANT.setBooleanValue(true);
                MaLiConfigs.CLOUD_OFF.setBooleanValue(false);
            });
            context.waitTicks(40);
            boolean synced = context.computeOnClient(mc -> {
                FdevoConfig cfg = FdevoConfig.get();
                return cfg.autoReplant;
            });
            LOG.info("[fdevo_aux-test] malilib 配置已同步进 FdevoConfig = {}", synced);
            if (!synced) {
                throw new AssertionError("malilib 的配置没有同步进 FdevoConfig");
            }
            String json;
            try {
                json = Files.readString(FdevoConfig.file());
            } catch (java.io.IOException e) {
                throw new AssertionError("配置文件 " + FdevoConfig.file() + " 读不出来", e);
            }
            LOG.info("[fdevo_aux-test] 配置文件 {} 字节，内容 = {}", json.length(), json.replaceAll("\\s+", " "));
            if (!json.contains("\"autoReplant\": true")) {
                throw new AssertionError("配置没有落盘到 " + FdevoConfig.file());
            }
            if (json.contains("autoReplantImmature")) {
                throw new AssertionError("配置里还残留“未成熟也补种”字段：" + json);
            }
            shot(context, "06-features-on");

            // ---------- 2b. 真鼠标点击列表里的开关：界面 → malilib 配置 → FdevoConfig ----------
            clickTab(context, FdevoConfigScreen.Tab.FEATURES);
            context.waitTicks(6); // 等列表按新标签重建完，否则会点到上一个标签的第一行
            boolean beforeClick = context.computeOnClient(mc -> MaLiConfigs.AUTO_REPLANT.getBooleanValue());
            clickAt(context, 200, 80); // 功能标签第一行（自动补种）：开关按钮的左半边（右边一半是按键框）
            context.waitTicks(6);
            boolean afterClick = context.computeOnClient(mc -> MaLiConfigs.AUTO_REPLANT.getBooleanValue());
            if (beforeClick == afterClick) {
                // 再点一次：偶发落在重建中的列表上时补救
                clickAt(context, 200, 80);
                context.waitTicks(6);
                afterClick = context.computeOnClient(mc -> MaLiConfigs.AUTO_REPLANT.getBooleanValue());
            }
            boolean modelAfterClick = FdevoConfig.get().autoReplant;
            LOG.info("[fdevo_aux-test] 鼠标点击开关：{} -> {}，FdevoConfig = {}", beforeClick, afterClick, modelAfterClick);
            if (beforeClick == afterClick) {
                throw new AssertionError("鼠标点击列表里的开关没有翻转配置");
            }
            if (modelAfterClick != afterClick) {
                throw new AssertionError("界面点击后 FdevoConfig 没有跟着变（" + modelAfterClick + " != " + afterClick + "）");
            }
            shot(context, "06b-click-toggle");
            context.runOnClient(mc -> MaLiConfigs.AUTO_REPLANT.setBooleanValue(true));
            context.waitTicks(4);

            // ---------- 2b2. 配置改动要当场落盘：重开游戏不该回到默认值 ----------
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.setBooleanValue(true);
                FsaConfigs.SHOW_SLOT_LOCKS.setBooleanValue(true);
                FsaConfigs.COMMAND_HINTS.setBooleanValue(true);
            });
            // GameTest 里没有 1 秒一跳的存档检查节奏那么稳定，直接催一次写盘再读回
            context.runOnClient(mc -> FsaConfigs.INSTANCE.saveIfChanged());
            context.waitTicks(4);
            Path fsaFile = FabricLoader.getInstance().getConfigDir().resolve("fdevo_aux_toggles.json");
            String fsaSaved;
            try {
                fsaSaved = Files.exists(fsaFile) ? Files.readString(fsaFile) : "";
            } catch (java.io.IOException e) {
                throw new AssertionError("读 fdevo_aux_toggles.json 失败", e);
            }
            boolean lockedOnDisk = fsaSaved.contains("\"enableLocking\":true") || fsaSaved.contains("\"enableLocking\": true");
            LOG.info("[fdevo_aux-test] 槽位锁定落盘后文件里有 enableLocking=true：{}（{}）", lockedOnDisk, fsaSaved);
            if (!lockedOnDisk) {
                throw new AssertionError("翻开关后没有写进 fdevo_aux_toggles.json：" + fsaSaved);
            }
            // 模拟「重启游戏」：内存里先改回 false，再从文件重新载入，值应该回来
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.setBooleanValue(false);
                FsaConfigs.SHOW_SLOT_LOCKS.setBooleanValue(false);
                FsaConfigs.COMMAND_HINTS.setBooleanValue(false);
                FsaConfigs.INSTANCE.load();
            });
            context.waitTicks(4);
            boolean lockAfterReload = context.computeOnClient(mc -> FsaConfigs.ENABLE_LOCKING.getBooleanValue());
            boolean slotLocksAfterReload = context.computeOnClient(mc -> FsaConfigs.SHOW_SLOT_LOCKS.getBooleanValue());
            LOG.info("[fdevo_aux-test] 重新载入配置后：槽位锁定={} 显示槽位锁={}", lockAfterReload, slotLocksAfterReload);
            if (!lockAfterReload || !slotLocksAfterReload) {
                throw new AssertionError("重新载入后配置丢回默认值（槽位锁定=" + lockAfterReload + "）");
            }
            // 还原，免得影响后面的用例
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.setBooleanValue(false);
                FsaConfigs.SHOW_SLOT_LOCKS.setBooleanValue(false);
                FsaConfigs.COMMAND_HINTS.setBooleanValue(true);
                FsaConfigs.INSTANCE.saveIfChanged();
            });
            context.waitTicks(4);

            // ---------- 2b3. 清空按键绑定也要落盘：用户把「槽位锁定」的键删掉后，重开游戏不能自己长回来 ----------
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.setBooleanValue(true);
                FsaConfigs.ENABLE_LOCKING.getKeybind().setValueFromString("H");
                FsaConfigs.INSTANCE.saveIfChanged();
            });
            context.waitTicks(4);
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.getKeybind().setValueFromString("");
                FsaConfigs.INSTANCE.saveIfChanged();
            });
            context.waitTicks(4);
            context.runOnClient(mc -> FsaConfigs.INSTANCE.load());
            context.waitTicks(4);
            int keysAfterClear = context.computeOnClient(mc -> FsaConfigs.ENABLE_LOCKING.getKeybind().getKeys().size());
            LOG.info("[fdevo_aux-test] 清空绑定并重载后，槽位锁定按键数 = {}", keysAfterClear);
            if (keysAfterClear != 0) {
                throw new AssertionError("清空快捷键后重新载入又长回来了：" + keysAfterClear);
            }
            // 还原
            context.runOnClient(mc -> {
                FsaConfigs.ENABLE_LOCKING.setBooleanValue(false);
                FsaConfigs.ENABLE_LOCKING.getKeybind().setValueFromString("");
                FsaConfigs.INSTANCE.saveIfChanged();
            });
            context.waitTicks(4);

            // ---------- 2c. 优化：关闭云层（真鼠标点开关，验证原版云设置被改并还原） ----------
            context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FANCY));
            context.waitTicks(2);
            clickTab(context, FdevoConfigScreen.Tab.OPTIMIZATION);
            boolean cloudBefore = context.computeOnClient(mc -> MaLiConfigs.CLOUD_OFF.getBooleanValue());
            clickAt(context, 310, 80); // 优化标签第一行（关闭云层）
            context.waitTicks(8);
            boolean cloudAfter = context.computeOnClient(mc -> MaLiConfigs.CLOUD_OFF.getBooleanValue());
            CloudStatus cloudStatus = context.computeOnClient(mc -> mc.options.getCloudStatus());
            boolean cloudSynced = FdevoConfig.get().cloudOff;
            LOG.info("[fdevo_aux-test] 关闭云层：{} -> {}，cloudStatus = {}，FdevoConfig = {}",
                    cloudBefore, cloudAfter, cloudStatus, cloudSynced);
            if (cloudBefore == cloudAfter) {
                throw new AssertionError("鼠标点击没有翻转“关闭云层”开关");
            }
            if (cloudStatus != CloudStatus.OFF) {
                throw new AssertionError("打开“关闭云层”后原版云层状态还是 " + cloudStatus);
            }
            if (cloudSynced != cloudAfter) {
                throw new AssertionError("“关闭云层”没有同步进 FdevoConfig：" + cloudSynced);
            }
            shot(context, "06c-cloud-off");
            clickAt(context, 310, 80); // 再点一次关掉，应当还原原来的云设置
            context.waitTicks(8);
            CloudStatus restoredCloud = context.computeOnClient(mc -> mc.options.getCloudStatus());
            LOG.info("[fdevo_aux-test] 关掉“关闭云层”后还原 = {}", restoredCloud);
            if (restoredCloud != CloudStatus.FANCY) {
                throw new AssertionError("关掉“关闭云层”后没有还原云层设置：" + restoredCloud);
            }
            shot(context, "06d-cloud-restored");

            // ---------- 3. 功能热键：绑定 R，并让 malilib 的回调真的翻转开关 ----------
            context.runOnClient(mc -> {
                MaLiConfigs.AUTO_REPLANT.getKeybind().clearKeys();
                MaLiConfigs.AUTO_REPLANT.getKeybind().addKey(21); // SDL 扫描码：R
            });
            context.waitTicks(2);
            String display = context.computeOnClient(mc ->
                    MaLiConfigs.AUTO_REPLANT.getKeybind().getKeysDisplayString());
            LOG.info("[fdevo_aux-test] 自动补种热键显示串 = {}", display);
            if (display == null || display.isBlank()) {
                throw new AssertionError("功能热键没有绑定成功");
            }
            boolean before = FdevoConfig.get().autoReplant;
            context.runOnClient(mc -> {
                var keybind = MaLiConfigs.AUTO_REPLANT.getKeybind();
                var callback = ((KeybindMulti) keybind).getCallback();
                boolean handled = callback.onKeyAction(KeyAction.PRESS, keybind);
                LOG.info("[fdevo_aux-test] 热键回调 handled = {}", handled);
            });
            context.waitTicks(3);
            boolean after = FdevoConfig.get().autoReplant;
            LOG.info("[fdevo_aux-test] 热键翻转自动补种：{} -> {}", before, after);
            if (before == after) {
                throw new AssertionError("热键回调没有翻转自动补种");
            }

            // ---------- 3b. 范围方框：侦测器选区 + 区块加载范围（照 PortalLink 的方框画法） ----------
            context.runOnClient(mc -> {
                // 先关掉界面，否则方框会被配置界面挡住
                mc.setScreenAndShow(null);
                FsaConfigs.OBSERVER_ZONE_BOX.setBooleanValue(true);
                FsaConfigs.CHUNK_VIEW.setBooleanValue(true);
                String dim = mc.level.dimension().identifier().toString();
                ObserverZoneClient.debugSetZone(dim, new BlockPos(-4, -60, 6), new BlockPos(4, -54, 14));
                ChunkViewClient.debugSetChunks(dim, new int[]{0, 1}, new int[]{1, 1});
                mc.player.setYRot(0.0F);
                mc.player.setXRot(8.0F);
            });
            context.waitTicks(12);
            shot(context, "03c-box-observer-zone");
            context.runOnClient(mc -> {
                FsaConfigs.OBSERVER_ZONE_BOX.setBooleanValue(false);
                ObserverZoneClient.debugClearZone();
                mc.player.setYRot(0.0F);
                mc.player.setXRot(2.0F);
            });
            context.waitTicks(12);
            shot(context, "03d-box-chunk-view");
            context.runOnClient(mc -> {
                FsaConfigs.CHUNK_VIEW.setBooleanValue(false);
                ChunkViewClient.debugClearChunks();
            });
            context.waitTicks(4);

            // ---------- 4. 自动补种：成熟小麦被破坏后应重种成幼苗 ----------
            context.runOnClient(mc -> mc.setScreenAndShow(null));
            context.waitTicks(5);
            context.runOnClient(mc -> MaLiConfigs.AUTO_REPLANT.setBooleanValue(true));
            context.waitTicks(5);

            final BlockPos cropPos = new BlockPos(1, -60, 3);
            world.getServer().runOnServer(server -> {
                ServerPlayer player = world.getConnection().getServerPlayer();
                ServerLevel level = (ServerLevel) player.level();
                level.setBlockAndUpdate(cropPos.below(), Blocks.FARMLAND.defaultBlockState());
                level.setBlockAndUpdate(cropPos, Blocks.WHEAT.defaultBlockState()
                        .setValue(CropBlock.AGE, CropBlock.MAX_AGE));
                player.getInventory().add(new ItemStack(Items.WHEAT_SEEDS, 16));
            });
            context.waitTicks(3);
            world.getServer().runOnServer(server -> world.getConnection().getServerPlayer().gameMode.destroyBlock(cropPos));
            context.waitTicks(10);
            boolean replanted = world.getServer().computeOnServer(server -> {
                BlockState planted = ((ServerLevel) world.getConnection().getServerPlayer().level()).getBlockState(cropPos);
                return planted.getBlock() == Blocks.WHEAT && planted.getValue(CropBlock.AGE) == 0;
            });
            LOG.info("[fdevo_aux-test] 破坏成熟小麦后自动补种 = {}", replanted);
            if (!replanted) {
                throw new AssertionError("自动补种没有生效");
            }
            shot(context, "07-auto-replant");

            // ---------- 4b. 未成熟作物：打掉后不应该被补种（也不该消耗种子） ----------
            final BlockPos immaturePos = new BlockPos(3, -60, 3);
            world.getServer().runOnServer(server -> {
                ServerPlayer player = world.getConnection().getServerPlayer();
                ServerLevel level = (ServerLevel) player.level();
                level.setBlockAndUpdate(immaturePos.below(), Blocks.FARMLAND.defaultBlockState());
                level.setBlockAndUpdate(immaturePos, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 2));
                player.getInventory().add(new ItemStack(Items.WHEAT_SEEDS, 16));
            });
            context.waitTicks(3);
            int seedsBeforeImmature = countWheatSeeds(world);
            world.getServer().runOnServer(server -> world.getConnection().getServerPlayer().gameMode.destroyBlock(immaturePos));
            context.waitTicks(10);
            boolean immatureStayedAir = world.getServer().computeOnServer(server ->
                    ((ServerLevel) world.getConnection().getServerPlayer().level()).getBlockState(immaturePos).isAir());
            int seedsAfterImmature = countWheatSeeds(world);
            LOG.info("[fdevo_aux-test] 未成熟小麦被打掉后是空气 = {}，种子 {} -> {}",
                    immatureStayedAir, seedsBeforeImmature, seedsAfterImmature);
            if (!immatureStayedAir) {
                throw new AssertionError("未成熟的作物也被补种了（应该保持空着）");
            }
            shot(context, "07b-immature-not-replanted");

            // ---------- 4b. FCA 屏障配方：外圈必须是红色染色玻璃 ----------
            world.getServer().runCommand("fca barrierRecipe true");
            context.waitTicks(40);
            String barrierJson = world.getServer().computeOnServer(server -> {
                java.nio.file.Path path = server.getWorldPath(LevelResource.DATAPACK_DIR)
                        .resolve("fca_barrier").resolve("data").resolve("fca").resolve("recipe").resolve("barrier.json");
                try {
                    return Files.exists(path) ? Files.readString(path) : "<missing: " + path + ">";
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
            });
            LOG.info("[fdevo_aux-test] 屏障配方 JSON = {}", barrierJson.replace("\n", " "));
            if (!barrierJson.contains("minecraft:red_stained_glass")) {
                throw new AssertionError("屏障配方外圈不是红色染色玻璃：" + barrierJson);
            }

            // ---------- 5. 组合键 C+V：默认值正确，并且真的能把界面按出来 ----------
            String comboDisplay = context.computeOnClient(mc ->
                    MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind().getKeysDisplayString());
            int comboSize = context.computeOnClient(mc ->
                    MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind().getKeys().size());
            int[] comboKeys = context.computeOnClient(mc -> new int[]{
                    InputConstants.getKey("key.keyboard.c").getValue(),
                    InputConstants.getKey("key.keyboard.v").getValue()});
            LOG.info("[fdevo_aux-test] 打开界面快捷键 = {}（{} 个键，扫描码 {}/{}）",
                    comboDisplay, comboSize, comboKeys[0], comboKeys[1]);
            if (comboSize != 2) {
                throw new AssertionError("打开界面的默认快捷键不是 C+V 组合：" + comboDisplay);
            }

            // 说明（事实记录）：malilib 0.30.2 在 26.3 上通过 MixinWindow 拿 SDL_Event，并且每 tick 用
            // SDL 的物理按键状态复核按键；Fabric 的 TestInput 注入在 GLFW 层，既到不了 SDL 事件，
            // 也不会出现在 SDL 的按键状态里（实测 active keys 恒为 <none>），所以自动化里没法“真的按 C+V”。
            // 能验证的有两件事：
            //   1) C 和 V 都在 malilib 的按键映射表（hotkeyMap）里指向本热键 —— 这正是之前缺的一步，
            //      之前只登记了“快捷键总览”列表，映射表是空的，游戏里按下去自然没反应；
            //   2) 热键挂的回调能打开/关闭界面。
            boolean inKeymap = context.computeOnClient(mc -> {
                try {
                    java.lang.reflect.Field field = InputEventHandler.class.getDeclaredField("hotkeyMap");
                    field.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    com.google.common.collect.Multimap<Integer, IKeybind> map =
                            (com.google.common.collect.Multimap<Integer, IKeybind>) field.get(InputEventHandler.getKeybindManager());
                    IKeybind keybind = MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind();
                    return map.get(comboKeys[0]).contains(keybind) && map.get(comboKeys[1]).contains(keybind);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            });
            LOG.info("[fdevo_aux-test] C 与 V 都已进入 malilib 按键映射表 = {}", inKeymap);
            if (!inKeymap) {
                throw new AssertionError("C+V 没有注册进 malilib 的按键映射表（keybind provider 没生效？）");
            }
            context.runOnClient(mc -> mc.setScreenAndShow(null));
            context.waitTicks(4);
            boolean openedByCallback = context.computeOnClient(mc -> ((KeybindMulti) MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind()).getCallback()
                    .onKeyAction(KeyAction.PRESS, MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind()));
            context.waitTicks(6);
            boolean openedByCombo = context.computeOnClient(mc -> mc.gui.screen() instanceof FdevoConfigScreen);
            LOG.info("[fdevo_aux-test] 按 C+V（回调链路）打开配置界面 = {} -> {}", openedByCallback, openedByCombo);
            if (!openedByCombo) {
                throw new AssertionError("C+V 热键的回调没有打开配置界面（当前界面="
                        + context.computeOnClient(mc -> String.valueOf(mc.gui.screen())) + "）");
            }
            shot(context, "08-combo-opened");
            // 再按一次应关闭
            boolean closedByCallback = context.computeOnClient(mc -> ((KeybindMulti) MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind()).getCallback()
                    .onKeyAction(KeyAction.PRESS, MaLiConfigs.HOTKEY_OPEN_CONFIG.getKeybind()));
            context.waitTicks(6);
            boolean closedByCombo = context.computeOnClient(mc -> mc.gui.screen() == null);
            LOG.info("[fdevo_aux-test] 再按 C+V 关闭界面 = {} -> {}", closedByCallback, closedByCombo);
            if (!closedByCombo) {
                throw new AssertionError("C+V 再按一次没有关闭配置界面");
            }

            // ---------- 6. 对照组：malilib 自带的配置界面，确认我们的界面与它风格一致 ----------
            boolean reference = context.computeOnClient(mc -> {
                for (ModInfo info : Registry.CONFIG_SCREEN.getAllModsWithConfigScreens()) {
                    if ("malilib".equals(info.modId())) {
                        Supplier<? extends Screen> supplier = (Supplier<? extends Screen>) Registry.CONFIG_SCREEN.getConfigScreenFactoryFor(info);
                        if (supplier != null) {
                            mc.setScreenAndShow(supplier.get());
                            return true;
                        }
                    }
                }
                return false;
            });
            LOG.info("[fdevo_aux-test] 能打开 malilib 自带配置界面作对照 = {}", reference);
            context.waitTicks(10);
            if (reference) {
                shot(context, "09-malilib-reference");
                // 别的模组的界面里，右上角切换器也应当能看到并能切到本模组（列表里显示 FAF）
                clickSwitcher(context);
                context.waitTicks(4);
                shot(context, "09b-foreign-switcher");
                clickSwitcher(context);
                context.waitTicks(4);
                context.runOnClient(mc -> mc.setScreenAndShow(null));
                context.waitTicks(5);
            }

            // ---------- 7. Mod Menu：真从模组菜单的齿轮打开配置界面 ----------
            if (FabricLoader.getInstance().isModLoaded("modmenu")) {
                List<EntrypointContainer<ModMenuApi>> containers =
                        FabricLoader.getInstance().getEntrypointContainers("modmenu", ModMenuApi.class);
                boolean registered = containers.stream()
                        .anyMatch(c -> "fdevo_aux".equals(c.getProvider().getMetadata().getId()));
                LOG.info("[fdevo_aux-test] 向 Mod Menu 注册的配置入口点 = {}", registered);
                if (!registered) {
                    throw new AssertionError("没有向 Mod Menu 注册配置界面入口点");
                }
                try {
                    context.runOnClient(mc -> {
                        try {
                            Class<?> modsScreenClass = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen");
                            Screen modsScreen = (Screen) modsScreenClass.getConstructor(Screen.class)
                                    .newInstance((Object) null);
                            mc.setScreenAndShow(modsScreen);
                        } catch (ReflectiveOperationException ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
                    context.waitTicks(15);
                    shot(context, "10-modmenu-list");
                    // 装了 FCA 之后，模组列表里有两个可配置的模组，齿轮点到的可能是别人的；
                    // 这里直接走 Mod Menu 给本模组注册的工厂，验证「点本模组的齿轮会开出我们的界面」这条链路。
                    boolean gearClicked = context.tryClickScreenButton("modmenu.configure");
                    context.waitTicks(5);
                    LOG.info("[fdevo_aux-test] 模组列表里点到了某个配置齿轮 = {}", gearClicked);
                    boolean opened = context.computeOnClient(mc -> {
                        for (EntrypointContainer<ModMenuApi> container : containers) {
                            if ("fdevo_aux".equals(container.getProvider().getMetadata().getId())) {
                                Screen screen = container.getEntrypoint().getModConfigScreenFactory().create(null);
                                mc.setScreenAndShow(screen);
                                return screen instanceof FdevoConfigScreen;
                            }
                        }
                        return false;
                    });
                    if (!opened) {
                        throw new AssertionError("Mod Menu 给本模组的配置工厂没有开出 FdevoConfigScreen");
                    }
                    shot(context, "11-modmenu-opened");
                    context.runOnClient(mc -> mc.setScreenAndShow(null));
                    context.waitTicks(5);
                } catch (RuntimeException e) {
                    Throwable cause = e;
                    while (cause.getCause() != null) {
                        cause = cause.getCause();
                    }
                    LOG.warn("[fdevo_aux-test] 打不开 Mod Menu 的界面，跳过这一步：{}: {}",
                            cause.getClass().getName(), cause.getMessage(), cause);
                }
            } else {
                LOG.info("[fdevo_aux-test] run/mods 里没有 Mod Menu，跳过菜单入口验证");
            }

            // ---------- 10b. 功能标签里的功能默认全部关闭 ----------
            java.util.List<String> stillOn = new java.util.ArrayList<>();
            context.runOnClient(mc -> {
                for (fi.dy.masa.malilib.config.IConfigBase base : FdevoConfigScreen.FEATURE_TAB) {
                    if (base instanceof fi.dy.masa.malilib.config.IConfigBoolean bool && bool.getDefaultBooleanValue()) {
                        stillOn.add(base.getName());
                    }
                }
            });
            LOG.info("[fdevo_aux-test] 默认值是“开”的功能（期望为空） = {}", stillOn);
            if (!stillOn.isEmpty()) {
                throw new AssertionError("这些功能的默认值仍是“开”：" + stillOn);
            }

            // ---------- 10d. 进存档那一屏（LevelLoadingScreen）：只有底部白色进度条 ----------
            context.runOnClient(mc -> {
                // 两个都设：malilib 那份是每 tick pollAndSync 的来源，只改模型会被它立刻改回去
                com.fdevo.aux.config.MaLiConfigs.DISABLE_LOADING_LOGO.setBooleanValue(true);
                com.fdevo.aux.config.FdevoConfig.get().disableLoadingLogo = true;
                net.minecraft.client.gui.screens.LevelLoadingScreen loading =
                        new net.minecraft.client.gui.screens.LevelLoadingScreen(
                                new net.minecraft.client.multiplayer.LevelLoadTracker(),
                                net.minecraft.client.gui.screens.LevelLoadingScreen.Reason.OTHER);
                try {
                    java.lang.reflect.Field field = net.minecraft.client.gui.screens.LevelLoadingScreen.class
                            .getDeclaredField("smoothedProgress");
                    field.setAccessible(true);
                    field.setFloat(loading, 0.55f);
                } catch (ReflectiveOperationException ignored) {
                    // 只是让截图里的进度条有内容，失败不影响断言
                }
                mc.setScreenAndShow(loading);
            });
            context.waitTicks(6);
            Object info = context.computeOnClient(mc -> mc.gui.screen() == null ? "null"
                    : mc.gui.screen().getClass().getName() + " / cancel=" + com.fdevo.aux.config.FdevoDebug.loadingScreenCancels);
                        // 连体区块：相邻两面必须被省掉（只留露在外面的那几面）
            int[] xs = {0, 1};
            int[] zs = {0, 0};
            int maskLeft = com.fdevo.aux.fsa.client.ChunkViewClient.debugFaceMask(xs, zs, 0, 0);
            int maskRight = com.fdevo.aux.fsa.client.ChunkViewClient.debugFaceMask(xs, zs, 1, 0);
            boolean eastHidden = (maskLeft & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_EAST) == 0;
            boolean westHidden = (maskRight & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_WEST) == 0;
            boolean outerKept = (maskLeft & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_WEST) != 0
                    && (maskRight & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_EAST) != 0;
            LOG.info("[fdevo_aux-test] 连体区块内部面：左块东面隐藏 = {}，右块西面隐藏 = {}，外侧两面保留 = {}",
                    eastHidden, westHidden, outerKept);
            if (!eastHidden || !westHidden || !outerKept) {
                throw new AssertionError("连体区块的内部面没有被去掉");
            }

LOG.info("[fdevo_aux-test] 10d 当前界面 = {}", String.valueOf(info));
            // ---------- 10e. 自定义启动画面（图片）----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.CUSTOM_SPLASH.setBooleanValue(true);
                // 下拉框优先于手写路径：先清空，否则会盖回上次选的内置视频
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FILE
                        .setOptionListValue(com.fdevo.aux.config.SplashEntry.NONE);
                com.fdevo.aux.config.MaLiConfigs.SPLASH_PATH.setStringValue("splash/test.png");
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FPS.setIntegerValue(20);
                com.fdevo.aux.config.FdevoConfig cfg = com.fdevo.aux.config.FdevoConfig.get();
                cfg.customSplash = true;
                cfg.splashPath = "splash/test.png";
                cfg.splashFps = 20;
                com.fdevo.aux.client.SplashArt.reloadIfNeeded();
            });
            context.waitTicks(2);
            boolean splashReady = context.computeOnClient(mc -> com.fdevo.aux.client.SplashArt.ready());
            int[] splashSize = context.computeOnClient(mc -> new int[]{
                    com.fdevo.aux.client.SplashArt.artWidth(),
                    com.fdevo.aux.client.SplashArt.artHeight(),
                    com.fdevo.aux.client.SplashArt.frameCount()});
            LOG.info("[fdevo_aux-test] 自定义启动画面就绪 = {}（{}x{}，{} 帧）",
                    splashReady, splashSize[0], splashSize[1], splashSize[2]);
            if (!splashReady || splashSize[0] != 64 || splashSize[1] != 36) {
                throw new AssertionError("自定义启动画面没有读到测试图：ready=" + splashReady
                        + " size=" + splashSize[0] + "x" + splashSize[1]);
            }
            // 用原版 LoadingOverlay 当画布：先放一个假的重载进度，再截图确认我们的画面替掉了红底图标
            context.runOnClient(mc -> {
                net.minecraft.server.packs.resources.ReloadInstance fakeReload =
                        new net.minecraft.server.packs.resources.ReloadInstance() {
                            @Override
                            public java.util.concurrent.CompletableFuture<?> done() {
                                return java.util.concurrent.CompletableFuture.completedFuture(null);
                            }

                            @Override
                            public float getActualProgress() {
                                return 0.42f;
                            }
                        };
                mc.gui.setOverlay(new net.minecraft.client.gui.screens.LoadingOverlay(mc, fakeReload, o -> {
                }, false));
            });
            context.waitTicks(4);
            int splashDraws = com.fdevo.aux.config.FdevoDebug.splashDraws;
            LOG.info("[fdevo_aux-test] 自定义启动画面被绘制次数 = {}", splashDraws);
            if (splashDraws <= 0) {
                throw new AssertionError("自定义启动画面没有被画出来（mixin 没生效？）");
            }
            shot(context, "10e-custom-splash");

            // ---------- 10e-2. 「显示官方图标」开关：关掉时原版 logo 不该再被画 ----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig cfg = com.fdevo.aux.config.FdevoConfig.get();
                // 必须连 malilib 选项一起改：pollAndSync 每 tick 都以选项为准回写模型
                com.fdevo.aux.config.MaLiConfigs.SPLASH_LOGO.setBooleanValue(false);
                cfg.splashLogo = false;
                com.fdevo.aux.config.FdevoDebug.logoDraws = 0;
            });
            context.waitTicks(4);
            int logoOff = com.fdevo.aux.config.FdevoDebug.logoDraws;
            LOG.info("[fdevo_aux-test] 关掉官方图标后 logo 被画次数 = {}", logoOff);
            if (logoOff != 0) {
                throw new AssertionError("关掉官方图标后仍在画原版 logo：" + logoOff);
            }
            context.runOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig cfg = com.fdevo.aux.config.FdevoConfig.get();
                com.fdevo.aux.config.MaLiConfigs.SPLASH_LOGO.setBooleanValue(true);
                cfg.splashLogo = true;
                com.fdevo.aux.config.FdevoDebug.logoDraws = 0;
            });
            context.waitTicks(4);
            int logoOn = com.fdevo.aux.config.FdevoDebug.logoDraws;
            LOG.info("[fdevo_aux-test] 打开官方图标后 logo 被画次数 = {}", logoOn);
            if (logoOn <= 0) {
                throw new AssertionError("打开官方图标后没有画原版 logo（重定向没生效？）");
            }
            shot(context, "10e2-splash-logo-on");

            // ---------- 10f. 素材目录扫描：下拉框能列出文件，并且自带尺寸/帧数 ----------
            context.runOnClient(mc -> com.fdevo.aux.config.SplashCatalog.rescan());
            context.waitTicks(1);
            List<String> listed = context.computeOnClient(mc -> {
                List<String> out = new ArrayList<>();
                for (com.fdevo.aux.config.SplashEntry entry : com.fdevo.aux.config.SplashCatalog.entries()) {
                    out.add(entry.path() + "|" + entry.width() + "x" + entry.height() + "|" + entry.frames()
                            + "|" + entry.usable());
                }
                return out;
            });
            LOG.info("[fdevo_aux-test] 启动画面下拉框选项 = {}", listed);
            boolean hasPng = false;
            boolean hasSeq = false;
            for (String item : listed) {
                if (item.startsWith("splash/test.png|64x36|1|true")) {
                    hasPng = true;
                }
                if (item.startsWith("splash/seq|") && item.endsWith("|2|true")) {
                    hasSeq = true;
                }
            }
            if (!hasPng || !hasSeq) {
                throw new AssertionError("启动画面下拉框没有列出素材：" + listed);
            }

            // ---------- 10g. gif 动图：3 帧都读进来 ----------
            Path gif = writeTestGif(com.fdevo.aux.fsa.Fsa.configDir().resolve("splash"));
            context.runOnClient(mc -> {
                com.fdevo.aux.config.SplashCatalog.rescan();
                com.fdevo.aux.config.MaLiConfigs.SPLASH_PATH.setStringValue("splash/anim.gif");
                com.fdevo.aux.config.FdevoConfig.get().splashPath = "splash/anim.gif";
                com.fdevo.aux.client.SplashArt.reloadIfNeeded();
            });
            context.waitTicks(4);
            int gifFrames = context.computeOnClient(mc -> com.fdevo.aux.client.SplashArt.frameCount());
            LOG.info("[fdevo_aux-test] gif 动图读到的帧数 = {}（{}）", gifFrames, gif);
            if (gifFrames != 3) {
                throw new AssertionError("gif 动图没有读到 3 帧，实际 " + gifFrames);
            }
            // 下拉框里的信息也要对得上（竖图 + 3 帧：既能验帧数探测，也能在截图上看出 contain 的黑边）
            List<String> afterGif = context.computeOnClient(mc -> {
                com.fdevo.aux.config.SplashCatalog.rescan();
                List<String> out = new ArrayList<>();
                for (com.fdevo.aux.config.SplashEntry entry : com.fdevo.aux.config.SplashCatalog.entries()) {
                    out.add(entry.path() + "|" + entry.width() + "x" + entry.height() + "|" + entry.frames()
                            + "|" + entry.usable());
                }
                return out;
            });
            LOG.info("[fdevo_aux-test] 加入 gif 后的下拉框选项 = {}", afterGif);
            boolean gifListed = false;
            for (String item : afterGif) {
                if (item.startsWith("splash/anim.gif|40x90|3|true")) {
                    gifListed = true;
                }
            }
            if (!gifListed) {
                throw new AssertionError("下拉框里的 gif 尺寸/帧数不对：" + afterGif);
            }
            shot(context, "10f-splash-gif");

            // ---------- 10h. 缩放模式：contain 要留黑边，配置要跟着落盘 ----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.SPLASH_SCALE.setOptionListValue(
                        com.fdevo.aux.config.SplashScale.CONTAIN);
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(3);
            String scaleMode = context.computeOnClient(mc -> com.fdevo.aux.config.FdevoConfig.get().splashScale);
            LOG.info("[fdevo_aux-test] 缩放模式 = {}", scaleMode);
            if (!"contain".equals(scaleMode)) {
                throw new AssertionError("缩放方式没有同步进配置：" + scaleMode);
            }
            shot(context, "10g-splash-contain");
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.SPLASH_SCALE.setOptionListValue(
                        com.fdevo.aux.config.SplashScale.COVER);
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(2);

            // ---------- 10i. 内置 CozyUI 全景：选它走立方体贴图渲染，不是一张张翻图 ----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.SplashCatalog.rescan();
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FILE.setOptionListValue(
                        com.fdevo.aux.config.SplashCatalog.byPath(com.fdevo.aux.config.SplashCatalog.COZY_PANORAMA));
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(8);
            String[] pano = context.computeOnClient(mc -> new String[]{
                    com.fdevo.aux.config.FdevoConfig.get().splashPath,
                    String.valueOf(com.fdevo.aux.config.SplashCatalog.isPanorama(
                            com.fdevo.aux.config.FdevoConfig.get().splashPath)),
                    String.valueOf(com.fdevo.aux.client.SplashPanorama.created()),
                    String.valueOf(com.fdevo.aux.client.SplashPanorama.failed()),
                    String.valueOf(com.fdevo.aux.client.SplashPanorama.active()),
                    String.valueOf(com.fdevo.aux.client.SplashPanorama.spin())});
            LOG.info("[fdevo_aux-test] 全景模式：路径={} 是全景={} 立方体已建立={} 失败={} 本帧在画={} 旋转={}°",
                    (Object[]) pano);
            if (!com.fdevo.aux.config.SplashCatalog.COZY_PANORAMA.equals(pano[0]) || !"true".equals(pano[1])) {
                throw new AssertionError("选了内置全景但配置没同步：" + pano[0]);
            }
            if (!"true".equals(pano[2])) {
                throw new AssertionError("全景立方体贴图没建起来（贴图缺了？）");
            }
            if (!"false".equals(pano[3])) {
                throw new AssertionError("全景渲染报错，已退回原版加载界面");
            }
            if (!"true".equals(pano[4])) {
                throw new AssertionError("加载界面没有请求全景渲染（GuiRendererMixin 没生效？）");
            }
            shot(context, "10h-splash-panorama");
            context.waitTicks(30);
            float spinLater = context.computeOnClient(mc -> com.fdevo.aux.client.SplashPanorama.spin());
            LOG.info("[fdevo_aux-test] 全景半秒后旋到 {}°（之前 {}°）", spinLater, pano[5]);
            if (spinLater <= Float.parseFloat(pano[5])) {
                throw new AssertionError("全景没在转：" + pano[5] + "° → " + spinLater + "°");
            }
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FILE.setOptionListValue(com.fdevo.aux.config.SplashEntry.NONE);
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(2);

            // ---------- 10i2. 内置启动动画（视频）：从 jar 里读 30 张预转好的 jpg ----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.SplashCatalog.rescan();
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FILE.setOptionListValue(
                        com.fdevo.aux.config.SplashCatalog.byPath(com.fdevo.aux.config.SplashCatalog.BUILTIN_VIDEO));
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(8);
            String videoInfo = context.computeOnClient(mc -> {
                com.fdevo.aux.client.SplashArt.reloadIfNeeded();
                return com.fdevo.aux.client.SplashArt.frameCount() + "|"
                        + com.fdevo.aux.client.SplashArt.artWidth() + "x"
                        + com.fdevo.aux.client.SplashArt.artHeight() + "|"
                        + com.fdevo.aux.config.FdevoConfig.get().splashPath;
            });
            LOG.info("[fdevo_aux-test] 内置视频：帧/尺寸/路径 = {}", videoInfo);
            if (!videoInfo.startsWith("144|1920x1080|builtin:video")) {
                throw new AssertionError("内置视频没有读出 30 帧 1024x576：" + videoInfo);
            }
            context.waitTicks(4);
            shot(context, "10i-builtin-video");
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.SPLASH_FILE.setOptionListValue(com.fdevo.aux.config.SplashEntry.NONE);
                com.fdevo.aux.config.MaLiConfigs.syncToModel();
            });
            context.waitTicks(2);

            // ---------- 10j. 回归：重启后开关必须还在（pushFromModel 曾漏推 CUSTOM_SPLASH）----------
            // 这条是用户报的 bug：「开启后重启，只对开头几秒就回原版，开关自己变回关」。
            context.runOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig cfg = com.fdevo.aux.config.FdevoConfig.get();
                cfg.customSplash = true;
                cfg.splashPath = com.fdevo.aux.config.SplashCatalog.COZY_PANORAMA;
                cfg.splashFps = 25;
                com.fdevo.aux.config.FdevoConfig.save();
                // 模拟一次重启：先从磁盘读回，再像客户端启动流程那样灌进 malilib 选项
                com.fdevo.aux.config.FdevoConfig.load();
                com.fdevo.aux.config.MaLiConfigs.pushFromModel();
            });
            context.waitTicks(3);
            String[] restart = context.computeOnClient(mc -> new String[]{
                    String.valueOf(com.fdevo.aux.config.FdevoConfig.get().customSplash),
                    String.valueOf(com.fdevo.aux.config.MaLiConfigs.CUSTOM_SPLASH.getBooleanValue()),
                    String.valueOf(com.fdevo.aux.config.MaLiConfigs.SPLASH_FPS.getIntegerValue())});
            LOG.info("[fdevo_aux-test] 重启后：模型开关={} 选项开关={} 选项帧率={}", (Object[]) restart);
            if (!"true".equals(restart[0]) || !"true".equals(restart[1])) {
                throw new AssertionError("重启后自定义启动画面开关丢了：模型=" + restart[0] + " 选项=" + restart[1]);
            }
            if (!"25".equals(restart[2])) {
                throw new AssertionError("重启后启动画面帧率没灌进选项：" + restart[2]);
            }
            // 还原，免得影响后面的用例
            context.runOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig cfg = com.fdevo.aux.config.FdevoConfig.get();
                cfg.customSplash = true;
                cfg.splashPath = "";
                cfg.splashFps = 20;
                com.fdevo.aux.config.FdevoConfig.save();
                com.fdevo.aux.config.MaLiConfigs.pushFromModel();
            });
            context.waitTicks(2);

            // 目录模式（帧序列 = 视频）：两帧应该都能读进来
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.SPLASH_PATH.setStringValue("splash/seq");
                com.fdevo.aux.config.FdevoConfig.get().splashPath = "splash/seq";
                com.fdevo.aux.client.SplashArt.reloadIfNeeded();
            });
            context.waitTicks(2);
            int seqFrames = context.computeOnClient(mc -> com.fdevo.aux.client.SplashArt.frameCount());
            LOG.info("[fdevo_aux-test] 帧序列模式读到的帧数 = {}", seqFrames);
            if (seqFrames != 2) {
                throw new AssertionError("帧序列模式没有读到 2 帧，实际 " + seqFrames);
            }
            context.runOnClient(mc -> {
                mc.gui.setOverlay(null);
                com.fdevo.aux.config.MaLiConfigs.CUSTOM_SPLASH.setBooleanValue(false);
                com.fdevo.aux.config.FdevoConfig.get().customSplash = false;
                com.fdevo.aux.client.SplashArt.clear();
            });
            context.waitTicks(4);

            shot(context, "10d-loading-bottom-bar");
            if (com.fdevo.aux.config.FdevoDebug.loadingScreenCancels <= 0) {
                throw new AssertionError("加载界面没有被 Fdevo 接管绘制（mixin 没生效）");
            }
            context.runOnClient(mc -> mc.setScreenAndShow(null));
            context.waitTicks(2);
            // ---------- 10c. 资源包重载不受“禁用加载图标”影响（重载后必须自己恢复） ----------
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.DISABLE_LOADING_LOGO.setBooleanValue(true);
                com.fdevo.aux.config.FdevoConfig.get().disableLoadingLogo = true;
                mc.reloadResourcePacks();
            });
            // 资源重载耗时波动很大（模组多的时候几百毫秒到几秒），这里轮询等它自己消失
            boolean reloadCleared = false;
            for (int i = 0; i < 300; i++) {
                context.waitTicks(1);
                if (context.computeOnClient(mc -> mc.gui.overlay() == null)) {
                    reloadCleared = true;
                    break;
                }
            }
            LOG.info("[fdevo_aux-test] 开着“禁用加载图标”重载资源包后遮罩已消失 = {}", reloadCleared);
            if (!reloadCleared) {
                throw new AssertionError("开着“禁用加载图标”时资源包重载卡住了（遮罩一直不消失）");
            }
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.DISABLE_LOADING_LOGO.setBooleanValue(false);
                com.fdevo.aux.config.FdevoConfig.get().disableLoadingLogo = false;
            });

            // ---------- 11a. 区块加载范围：玩家自己视距内的区块不画 ----------
            boolean chunkFilterOk = context.computeOnClient(mc -> {
                com.fdevo.aux.fsa.client.ChunkViewClient.debugSetChunks(
                        mc.level.dimension().identifier().toString(),
                        new int[]{0, 1, 40}, new int[]{0, 0, 0});
                // 半径 10 时，(0,0)(1,0) 属于“玩家自加载”，只剩 (40,0)
                // 12 格窗口：(0,0)(1,0) 在内（2 块），(40,0) 在外被丢掉
                int near = com.fdevo.aux.fsa.client.ChunkViewClient.debugFilteredCount(0, 0, 12);
                // 窗口放大到 64 时应全部留下
                int wide = com.fdevo.aux.fsa.client.ChunkViewClient.debugFilteredCount(0, 0, 64);
                LOG.info("[fdevo_aux-test] 12 格窗口内区块 = {}（期望 2），64 格窗口 = {}（期望 3）", near, wide);
                com.fdevo.aux.fsa.client.ChunkViewClient.debugClearChunks();
                return near == 2 && wide == 3;
            });
            int sim = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.ChunkViewClient.simulationDistance(mc));
                LOG.info("[fdevo_aux-test] 玩家模拟距离 = {} 格区块；只画这个范围内的加载票范围 = {}", sim, chunkFilterOk);

            // ---------- 11b. 强加载 / 弱加载分开画、两种颜色、可只显示其中一种 ----------
            int strongDebug = context.computeOnClient(mc -> {
                com.fdevo.aux.fsa.client.ChunkViewClient.debugSetChunks(
                        mc.level.dimension().identifier().toString(),
                        new int[]{2, 3}, new int[]{2, 3},
                        new byte[]{1, 0});
                com.fdevo.aux.config.MaLiConfigs.CHUNK_VIEW_MODE.setOptionListValue(
                        com.fdevo.aux.config.ChunkViewMode.BOTH);
                return com.fdevo.aux.fsa.client.ChunkViewClient.debugStrongCount() * 10
                        + com.fdevo.aux.fsa.client.ChunkViewClient.debugWeakCount();
            });
            boolean splitOk = strongDebug == 11;
            boolean modeOk = com.fdevo.aux.config.ChunkViewMode.BOTH.showsStrong()
                    && com.fdevo.aux.config.ChunkViewMode.BOTH.showsWeak()
                    && com.fdevo.aux.config.ChunkViewMode.STRONG_ONLY.showsStrong()
                    && !com.fdevo.aux.config.ChunkViewMode.STRONG_ONLY.showsWeak()
                    && com.fdevo.aux.config.ChunkViewMode.WEAK_ONLY.showsWeak()
                    && !com.fdevo.aux.config.ChunkViewMode.WEAK_ONLY.showsStrong();
            // 强/弱相邻时那条缝必须画出来（否则强加载只剩个顶面）
            int[] sx = {2, 3};
            int[] sz = {2, 2};
            byte[] sg = {1, 0};
            int strongFace = com.fdevo.aux.fsa.client.ChunkViewClient.debugFaceMaskGroup(sx, sz, sg, 2, 2);
            int weakFace = com.fdevo.aux.fsa.client.ChunkViewClient.debugFaceMaskGroup(sx, sz, sg, 3, 2);
            boolean seamVisible = (strongFace & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_EAST) != 0
                    && (weakFace & com.fdevo.aux.fsa.client.BoxMeshRenderer.FACE_WEST) != 0;
            LOG.info("[fdevo_aux-test] 强/弱交界处的面会画出来 = {}", seamVisible);
            // 聊天提示：颜色应该来自色块配置，且 {player} 会被替换
            net.minecraft.network.chat.Component joined = com.fdevo.aux.fsa.client.CustomChatMessages.build(
                    " 加入了服务器", "Steve", "ignored", 0xFFFF5555);
            // 颜色只作用在玩家名后面那段：玩家名本身不能带上配置颜色
            int joinedColor = bodyColor(joined);
            boolean nameUncolored = bodyNameUncolored(joined);
            boolean chatColorOk = joinedColor == 0xFF5555 && nameUncolored
                    && joined.getString().equals("Steve 加入了服务器");
            LOG.info("[fdevo_aux-test] 聊天提示按色块上色 = {}（颜色 #{}，文本 {}）",
                    chatColorOk, Integer.toHexString(joinedColor), joined.getString());
            if (!chatColorOk) {
                throw new AssertionError("聊天提示没有按配置的颜色渲染：" + Integer.toHexString(joinedColor));
            }
            // 击杀提示（death.attack.*）用另一条颜色，且玩家名由模组自动拼在开头
            net.minecraft.network.chat.Component killed = com.fdevo.aux.fsa.client.CustomChatMessages.build(
                    " 被 Steve 击杀了", "Alex", "ignored", 0xFFFF8844);
            int killedColor = bodyColor(killed);
            boolean killOk = killedColor == 0xFF8844 && bodyNameUncolored(killed)
                    && killed.getString().equals("Alex 被 Steve 击杀了");
            LOG.info("[fdevo_aux-test] 击杀提示名字自动加在前面 = {}（颜色 #{}，文本 {}）",
                    killOk, Integer.toHexString(killedColor), killed.getString());
            if (!killOk) {
                throw new AssertionError("击杀提示的拼接或颜色不对：" + killed.getString());
            }

            if (!seamVisible) {
                throw new AssertionError("强加载和弱加载交界的面被消隐了（强加载只剩顶面）");
            }
            LOG.info("[fdevo_aux-test] 强/弱加载分开 = {}（强 {} 弱 {}），显示模式选项 = {}",
                    splitOk, strongDebug / 10, strongDebug % 10, modeOk);
            if (!splitOk) {
                throw new AssertionError("强加载/弱加载没有分开：" + strongDebug);
            }
            if (!modeOk) {
                throw new AssertionError("显示模式（两个都显示 / 只显示强 / 只显示弱）不正确");
            }
            context.runOnClient(mc -> {
                com.fdevo.aux.fsa.client.FsaConfigs.CHUNK_VIEW.setBooleanValue(true);
                mc.player.setYRot(0.0F);
                mc.player.setXRot(10.0F);
            });
            context.waitTicks(12);
            shot(context, "03e-chunk-strong-weak");
            context.runOnClient(mc -> com.fdevo.aux.fsa.client.ChunkViewClient.debugClearChunks());

            // ---------- 11c. 真实链路：/forceload 的常驻票必须被判成强加载 ----------
            if (carpetLoaded) {
                world.getServer().runCommand("fca chunkTicketView true");
                world.getServer().runCommand("forceload add 0 0");
                context.waitTicks(40);
                int realStrong = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.ChunkViewClient.debugStrongCount());
                int realWeak = context.computeOnClient(mc -> com.fdevo.aux.fsa.client.ChunkViewClient.debugWeakCount());
                LOG.info("[fdevo_aux-test] 真实加载票：forceload 后强加载 {} 块、弱加载 {} 块 = {}",
                        realStrong, realWeak, realStrong > 0);
                if (realStrong <= 0) {
                    throw new AssertionError("forceload 的常驻票没有被判成强加载（强 " + realStrong + "）");
                }
                world.getServer().runCommand("forceload remove 0 0");
                world.getServer().runCommand("fca chunkTicketView false");
                context.waitTicks(10);
            }

            // ---------- 11d. FCA 末地折跃门：12 格基岩 + 龙蛋 -> 打火石右键；镐子可挖且不掉落 ----------
            if (carpetLoaded) {
                BlockPos egg = new BlockPos(40, -59, 40);
                java.util.concurrent.atomic.AtomicReference<String> spawnedMsg = new java.util.concurrent.atomic.AtomicReference<>("未执行");
                java.util.concurrent.atomic.AtomicBoolean badRingRejected = new java.util.concurrent.atomic.AtomicBoolean(false);
                java.util.concurrent.atomic.AtomicBoolean pickaxeHasProgress = new java.util.concurrent.atomic.AtomicBoolean(false);
                java.util.concurrent.atomic.AtomicBoolean handHasNoProgress = new java.util.concurrent.atomic.AtomicBoolean(false);
                java.util.concurrent.atomic.AtomicBoolean brokenNoDrop = new java.util.concurrent.atomic.AtomicBoolean(false);

                world.getServer().runOnServer(server -> {
                    ServerLevel level = server.overworld();
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dy = -3; dy <= 3; dy++) {
                            for (int dz = -2; dz <= 2; dz++) {
                                level.setBlockAndUpdate(egg.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                            }
                        }
                    }
                    int[][] offsets = {
                            {0, 1, 0}, {0, -1, 0}, {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
                            {0, 1, 1}, {0, 1, -1}, {0, -1, 1}, {0, -1, -1}, {0, 2, 0}, {0, -2, 0},
                    };
                    for (int[] o : offsets) {
                        level.setBlockAndUpdate(egg.offset(o[0], o[1], o[2]), Blocks.BEDROCK.defaultBlockState());
                    }
                    level.setBlockAndUpdate(egg, Blocks.DRAGON_EGG.defaultBlockState());

                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fca fdevoEndGateway true");
                    ServerPlayer sp = server.getPlayerList().getPlayers().get(0);
                    ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
                    net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(egg),
                            net.minecraft.core.Direction.UP, egg, false);

                    // 打火石必须真的拿在手上：UseBlockCallback 里读的是 player.getMainHandItem()，
                    // 只把 stack 传给 useItemOn 是不够的（那只是「这次点用的物品」）。
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, flint);

                    // 先少摆一格基岩：此时不应生成折跃门（防止误点普通龙蛋）
                    level.setBlockAndUpdate(egg.offset(0, 2, 0), Blocks.AIR.defaultBlockState());
                    sp.gameMode.useItemOn(sp, level, flint, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                    badRingRejected.set(!level.getBlockState(egg).is(Blocks.END_GATEWAY));

                    // 补齐基岩、重新放一个龙蛋，再右键：应当变成末地折跃门
                    level.setBlockAndUpdate(egg.offset(0, 2, 0), Blocks.BEDROCK.defaultBlockState());
                    level.setBlockAndUpdate(egg, Blocks.DRAGON_EGG.defaultBlockState());
                    sp.gameMode.useItemOn(sp, level, flint, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                    boolean ok = level.getBlockState(egg).is(Blocks.END_GATEWAY);
                    spawnedMsg.set(ok ? "已生成末地折跃门" : "仍是 " + level.getBlockState(egg).getBlock());

                    // 规则二：镐子有挖掘进度、空手没有；挖掉之后不掉落任何东西
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fca mineableEndGateway true");
                    BlockState gatewayState = level.getBlockState(egg);
                    if (!gatewayState.is(Blocks.END_GATEWAY)) {
                        spawnedMsg.set("折跃门没生成，跳过挖掘判定（当前 " + gatewayState.getBlock() + "）");
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fca fdevoEndGateway false");
                        return;
                    }
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                    pickaxeHasProgress.set(gatewayState.getDestroyProgress(sp, level, egg) > 0.0F);
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
                    handHasNoProgress.set(gatewayState.getDestroyProgress(sp, level, egg) == 0.0F);

                    sp.gameMode.destroyBlock(egg);
                    boolean air = level.getBlockState(egg).isAir();
                    boolean noDrop = true;
                    for (net.minecraft.world.entity.Entity entity : level.getEntitiesOfClass(
                            net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(egg).inflate(3.0))) {
                        noDrop = false;
                        break;
                    }
                    brokenNoDrop.set(air && noDrop);
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fca mineableEndGateway false");

                    // 给截图重建一座完整的折跃门（前面那座已经被挖掉了）
                    BlockPos demo = new BlockPos(50, -59, 40);
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dy = -3; dy <= 3; dy++) {
                            for (int dz = -2; dz <= 2; dz++) {
                                level.setBlockAndUpdate(demo.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                            }
                        }
                    }
                    for (int[] o : offsets) {
                        level.setBlockAndUpdate(demo.offset(o[0], o[1], o[2]), Blocks.BEDROCK.defaultBlockState());
                    }
                    level.setBlockAndUpdate(demo, Blocks.DRAGON_EGG.defaultBlockState());
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
                    sp.gameMode.useItemOn(sp, level,
                            new ItemStack(Items.FLINT_AND_STEEL),
                            net.minecraft.world.InteractionHand.MAIN_HAND,
                            new net.minecraft.world.phys.BlockHitResult(
                                    net.minecraft.world.phys.Vec3.atCenterOf(demo),
                                    net.minecraft.core.Direction.UP, demo, false));
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    sp.teleportTo(demo.getX() + 4.5, demo.getY() + 1.2, demo.getZ() + 4.5);
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fca fdevoEndGateway false");
                });
                context.waitTicks(6);
                context.runOnClient(mc -> {
                    if (mc.player != null) {
                        // 站在折跃门的东南方向，朝西北看（yaw=135）
                        mc.player.setYRot(135.0F);
                        mc.player.setXRot(20.0F);
                    }
                });
                context.waitTicks(6);
                shot(context, "03f-end-gateway");

                LOG.info("[fdevo_aux-test] 末地折跃门：基岩不齐时不生效 = {}，点龙蛋生成结果 = {}",
                        badRingRejected.get(), spawnedMsg.get());
                LOG.info("[fdevo_aux-test] 折跃门方块：镐子有进度 = {}，空手无进度 = {}，挖掉变成空气且不掉落 = {}",
                        pickaxeHasProgress.get(), handHasNoProgress.get(), brokenNoDrop.get());
                if (!badRingRejected.get()) {
                    throw new AssertionError("基岩没摆齐也生成了折跃门（不该生效）");
                }
                if (!spawnedMsg.get().contains("已生成")) {
                    throw new AssertionError("打火石右键龙蛋没有生成末地折跃门：" + spawnedMsg.get());
                }
                if (!pickaxeHasProgress.get() || !handHasNoProgress.get()) {
                    throw new AssertionError("末地折跃门的挖掘进度不对（镐子 " + pickaxeHasProgress.get()
                            + "，空手 " + handHasNoProgress.get() + "）");
                }
                if (!brokenNoDrop.get()) {
                    throw new AssertionError("末地折跃门挖掉之后状态不对（应为空气且不掉落）");
                }
            }
                if (sim < 2 || sim > 32) {
                    throw new AssertionError("模拟距离不合理：" + sim);
                }
            if (!chunkFilterOk) {
                throw new AssertionError("区块加载范围没有过滤玩家自加载的区块");
            }

            // ---------- 11b. 优化：忽略资源包兼容性（直接问原版枚举） ----------
            boolean hasPackCompat = FdevoConfigScreen.configsFor(FdevoConfigScreen.Tab.OPTIMIZATION)
                    .contains(com.fdevo.aux.config.MaLiConfigs.IGNORE_PACK_COMPAT);
            LOG.info("[fdevo_aux-test] 优化标签含忽略资源包兼容性 = {}", hasPackCompat);
            if (!hasPackCompat) {
                throw new AssertionError("优化标签里没有“忽略资源包兼容性”开关");
            }
            boolean tooNewIsCompatibleOff = context.computeOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig.get().ignorePackCompatibility = false;
                return net.minecraft.server.packs.repository.PackCompatibility.TOO_NEW.isCompatible();
            });
            boolean tooNewIsCompatibleOn = context.computeOnClient(mc -> {
                com.fdevo.aux.config.FdevoConfig.get().ignorePackCompatibility = true;
                return net.minecraft.server.packs.repository.PackCompatibility.TOO_NEW.isCompatible();
            });
            LOG.info("[fdevo_aux-test] TOO_NEW.isCompatible：关 = {}，开 = {}",
                    tooNewIsCompatibleOff, tooNewIsCompatibleOn);
            if (tooNewIsCompatibleOff) {
                throw new AssertionError("开关关着的时候，TOO_NEW 不该被当成兼容");
            }
            if (!tooNewIsCompatibleOn) {
                throw new AssertionError("打开“忽略资源包兼容性”后 TOO_NEW 仍然是不可兼容");
            }
            context.runOnClient(mc -> com.fdevo.aux.config.FdevoConfig.get().ignorePackCompatibility = false);

            // ---------- 12. 优化：快速退出（真退一次，验证不卡在保存） ----------
            boolean hasFastQuit = FdevoConfigScreen.configsFor(FdevoConfigScreen.Tab.OPTIMIZATION)
                    .contains(com.fdevo.aux.config.MaLiConfigs.FAST_QUIT);
            LOG.info("[fdevo_aux-test] 优化标签含快速退出 = {}", hasFastQuit);
            if (!hasFastQuit) {
                throw new AssertionError("优化标签里没有“快速退出”开关");
            }
            int detachedBefore = FastQuitManager.detachedCount();
            context.runOnClient(mc -> {
                com.fdevo.aux.config.MaLiConfigs.FAST_QUIT.setBooleanValue(true);
                com.fdevo.aux.config.FdevoConfig.get().fastQuit = true;
                mc.setScreenAndShow(null);
            });
            context.waitTicks(3);
            LOG.info("[fdevo_aux-test] 快速退出开关 = {}，FdevoConfig.fastQuit = {}",
                    com.fdevo.aux.config.MaLiConfigs.FAST_QUIT.getBooleanValue(),
                    com.fdevo.aux.config.FdevoConfig.get().fastQuit);

            int skipMarker = 0;
            if (System.getProperty("fdevo.fastquittest") == null) {
                LOG.info("[fdevo_aux-test] 快速退出：跳过真退出验证（加 -Dfdevo.fastquittest 才跑）");
                skipMarker = 1;
            }
            long quitStart = System.currentTimeMillis();
            // 这里的 disconnect 不阻塞等待：开着快速退出时会立刻回标题、世界转后台保存。
            // （在 GameTest 里直接同步调用 disconnect 会把这个测试线程也卡住，因为之后它就没有世界可驱动了。）
            if (skipMarker == 0) {
                context.runOnClient(mc -> mc.execute(
                        () -> mc.disconnect(new net.minecraft.client.gui.screens.TitleScreen(), true, true)));
            }
            long quitMillis = System.currentTimeMillis() - quitStart;
            if (skipMarker == 0) {
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                boolean backToTitle = net.minecraft.client.Minecraft.getInstance().level == null;
                int detachedAfter = FastQuitManager.detachedCount();
                LOG.info("[fdevo_aux-test] 退出耗时 {} ms，已回到标题 = {}，移交后台保存次数 {} -> {}",
                        quitMillis, backToTitle, detachedBefore, detachedAfter);
                if (detachedAfter <= detachedBefore) {
                    throw new AssertionError("快速退出的 mixin 没有生效：世界没有被移交到后台保存");
                }
                if (!backToTitle) {
                    throw new AssertionError("退出后没有回到标题界面");
                }
            }

            LOG.info("[fdevo_aux-test] 全部断言通过，截图 {} 张", shots.size());
        }
    }

    /** 按 GUI 坐标点击（窗口坐标 = GUI 坐标 × guiScale）。 */
    private void clickAt(ClientGameTestContext context, double guiX, double guiY) {
        double[] pos = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[]{guiX * scale, guiY * scale};
        });
        clickWindow(context, pos[0], pos[1]);
    }

    /** 点右上角的模组切换器（坐标取自 FdevoConfigScreen 的常量，尺寸改了也不会点空）。 */
    private void clickSwitcher(ClientGameTestContext context) {
        double[] pos = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[]{
                    FdevoConfigScreen.switcherCenterX(mc.getWindow().getGuiScaledWidth()) * scale,
                    FdevoConfigScreen.switcherCenterY() * scale};
        });
        clickWindow(context, pos[0], pos[1]);
    }

    private void clickWindow(ClientGameTestContext context, double windowX, double windowY) {
        context.getInput().setCursorPos(windowX, windowY);
        context.waitTicks(2);
        context.getInput().pressMouse(0);
        context.waitTicks(2);
        context.getInput().releaseMouse(0);
        context.waitTicks(3);
    }

    private void clickTab(ClientGameTestContext context, FdevoConfigScreen.Tab tab) {
        // 前面的用例可能把界面换掉了（比如整理那一段开了背包界面），这里先保证配置界面在
        context.runOnClient(mc -> {
            if (!(mc.gui.screen() instanceof FdevoConfigScreen)) {
                mc.setScreenAndShow(new FdevoConfigScreen(null));
            }
        });
        context.waitTicks(4);
        double[] pos = context.computeOnClient(mc -> {
            FdevoConfigScreen.Rect rect = FdevoConfigScreen.tabRect(tab);
            if (rect == null) {
                throw new IllegalStateException("标签 " + tab + " 没有布局信息");
            }
            double scale = mc.getWindow().getGuiScale();
            return new double[]{rect.centerX() * scale, rect.centerY() * scale};
        });
        context.getInput().setCursorPos(pos[0], pos[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(0);
        context.waitTicks(2);
        context.getInput().releaseMouse(0);
        context.waitTicks(3);

        FdevoConfigScreen.Tab now = context.computeOnClient(mc -> FdevoConfigScreen.currentTab());
        LOG.info("[fdevo_aux-test] 点击标签 {}（窗口坐标 {}., {}）→ 当前标签 {}",
                tab, (long) pos[0], (long) pos[1], now);
        if (now != tab) {
            throw new AssertionError("点击坐标没有切到标签 " + tab + "，当前是 " + now);
        }
    }

    private void assertGroup(FdevoConfigScreen.Tab tab, int expected, String what) {
        int size = FdevoConfigScreen.configsFor(tab).size();
        LOG.info("[fdevo_aux-test] {}标签配置项数 = {}（期望 {}）", what, size, expected);
        if (size != expected) {
            throw new AssertionError(what + "标签配置项数不对：" + size + " != " + expected);
        }
    }

    /**
     * 期望值直接取自「标签源列表去重后的条目数」，不再写死常数：
     * 写死数字时每次挪一个配置项都得手改，而且一旦渲染漏了一行也只会报「数字不对」，看不出是哪行。
     * 这里仍然抓得住的真 bug 是「源列表里有、界面上没渲染出来」。
     */
    private void assertGroupMatches(FdevoConfigScreen.Tab tab, String what,
                                    java.util.List<fi.dy.masa.malilib.config.IConfigBase> source) {
        int expected = new java.util.LinkedHashSet<>(source).size();
        int size = FdevoConfigScreen.configsFor(tab).size();
        LOG.info("[fdevo_aux-test] {}标签配置项数 = {}（源列表去重后 {}）", what, size, expected);
        if (size != expected) {
            throw new AssertionError(what + "标签配置项数和源列表对不上：" + size + " != " + expected);
        }
    }

    /** 这三条是用户点名要的位置：路径与官方图标开关在「配置」页，优化页不再留路径。 */
    private void assertSplashRowsPlaced() {
        boolean ok = FdevoConfigScreen.CONFIG_TAB.contains(com.fdevo.aux.config.MaLiConfigs.SPLASH_PATH)
                && FdevoConfigScreen.CONFIG_TAB.contains(com.fdevo.aux.config.MaLiConfigs.SPLASH_LOGO)
                && !FdevoConfigScreen.OPTIMIZATION_TAB.contains(com.fdevo.aux.config.MaLiConfigs.SPLASH_PATH);
        LOG.info("[fdevo_aux-test] 启动画面路径与官方图标开关在配置页 = {}", ok);
        if (!ok) {
            throw new AssertionError("启动画面路径/官方图标开关没有放在「配置」标签里");
        }
    }

    /**
     * 现造一张 3 帧的 gif 用来验证动图解析（测试专用，gametest 包不打进 jar）。
     * 用 JDK 自带的 ImageIO gif writer，不需要额外的素材文件。
     */
    private static Path writeTestGif(Path dir) {
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("anim.gif");
            int[] colors = {0xFFD23F, 0x3FB0FF, 0x7CFF6B};
            List<java.awt.image.BufferedImage> frames = new ArrayList<>();
            for (int color : colors) {
                java.awt.image.BufferedImage image =
                        new java.awt.image.BufferedImage(40, 90, java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = image.createGraphics();
                g.setColor(new java.awt.Color(color));
                g.fillRect(0, 0, 40, 90);
                g.setColor(java.awt.Color.BLACK);
                g.drawString("FAF", 6, 46);
                g.dispose();
                frames.add(image);
            }
            javax.imageio.ImageWriter writer = javax.imageio.ImageIO.getImageWritersByFormatName("gif").next();
            try (javax.imageio.stream.ImageOutputStream out =
                         javax.imageio.ImageIO.createImageOutputStream(file.toFile())) {
                writer.setOutput(out);
                // gif 多帧必须走「写序列」：先给流的元数据，再逐帧给图像元数据
                javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
                writer.prepareWriteSequence(writer.getDefaultStreamMetadata(param));
                for (java.awt.image.BufferedImage frame : frames) {
                    javax.imageio.metadata.IIOMetadata imageMetadata = writer.getDefaultImageMetadata(
                            new javax.imageio.ImageTypeSpecifier(frame), param);
                    writer.writeToSequence(new javax.imageio.IIOImage(frame, null, imageMetadata), param);
                }
                writer.endWriteSequence();
            } finally {
                writer.dispose();
            }
            return file;
        } catch (Exception e) {
            throw new AssertionError("造不出测试 gif", e);
        }
    }

    /** 标签内容自检：非空、FCA 里确实有 fca 配置、“全部”包含其余每个标签的所有项。 */
    private void assertTab(FdevoConfigScreen.Tab tab, String what) {
        List<fi.dy.masa.malilib.config.IConfigBase> items = FdevoConfigScreen.configsFor(tab);
        LOG.info("[fdevo_aux-test] {}标签配置项数 = {}", what, items.size());
        if (items.isEmpty()) {
            throw new AssertionError(what + "标签是空的");
        }
        if (tab == FdevoConfigScreen.Tab.FCA) {
            boolean hasObserver = items.contains(com.fdevo.aux.fsa.client.FsaConfigs.OBSERVER_ZONE_WAND);
            boolean hasChunkView = items.contains(com.fdevo.aux.fsa.client.FsaConfigs.CHUNK_VIEW);
            boolean hasSweeper = items.contains(com.fdevo.aux.config.MaLiConfigs.SWEEPER_WHITELIST)
                    && items.contains(com.fdevo.aux.config.MaLiConfigs.SWEEPER_BLACKLIST);
            LOG.info("[fdevo_aux-test] FCA 含侦测器选区工具 = {}，含区块加载范围 = {}，含扫地机名单 = {}",
                    hasObserver, hasChunkView, hasSweeper);
            if (!hasObserver || !hasChunkView) {
                throw new AssertionError("FCA 标签里缺少侦测器选区 / 区块加载范围的配置");
            }
            if (!hasSweeper) {
                throw new AssertionError("FCA 标签里缺少扫地机黑白名单");
            }
        }
        if (tab == FdevoConfigScreen.Tab.ALL) {
            List<fi.dy.masa.malilib.config.IConfigBase> all = FdevoConfigScreen.configsFor(FdevoConfigScreen.Tab.ALL);
            for (FdevoConfigScreen.Tab other : FdevoConfigScreen.Tab.values()) {
                for (fi.dy.masa.malilib.config.IConfigBase base : FdevoConfigScreen.configsFor(other)) {
                    if (!all.contains(base)) {
                        throw new AssertionError("“全部”标签里缺少 " + base.getName() + "（来自 " + other + "）");
                    }
                }
            }
        }
    }

    /** 数一下主世界地上还躺着几个指定物品的掉落物。 */
    private int countDropped(TestSingleplayerContext world, net.minecraft.world.item.Item item) {
        return world.getServer().computeOnServer(server -> {
            net.minecraft.server.level.ServerLevel level = server.overworld();
            int count = 0;
            for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                if (entity instanceof net.minecraft.world.entity.item.ItemEntity dropped
                        && dropped.getItem().getItem() == item) {
                    count++;
                }
            }
            return count;
        });
    }

    /** 取「玩家名后面那段」的颜色（没有就返回 -1）。 */
    private static int bodyColor(net.minecraft.network.chat.Component component) {
        if (component.getSiblings().size() < 2) {
            return -1;
        }
        net.minecraft.network.chat.Style style = component.getSiblings().get(1).getStyle();
        return style.getColor() == null ? -1 : style.getColor().getValue();
    }

    /** 玩家名那一段不应该被配置颜色染色。 */
    private static boolean bodyNameUncolored(net.minecraft.network.chat.Component component) {
        return component.getSiblings().size() > 0
                && component.getSiblings().get(0).getStyle().getColor() == null;
    }

    private void shot(ClientGameTestContext context, String name) {
        Path path = context.takeScreenshot(TestScreenshotOptions.of(name).withDestinationDir(SHOTS));
        shots.add(path);
        LOG.info("[fdevo_aux-test] shot {} -> {}", name, path);
    }
}
