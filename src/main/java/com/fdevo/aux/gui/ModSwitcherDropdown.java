package com.fdevo.aux.gui;

import fi.dy.masa.malilib.gui.widgets.WidgetDropDownList;
import fi.dy.masa.malilib.util.data.ModInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/**
 * 右上角的模组切换下拉框。
 *
 * <p>malilib 自带的那个（GuiConfigsBase 里的匿名子类）表头与列表行都只用 ModInfo.modName 一个字符串，
 * 没法做到「表头显示全名 Fdevo auxiliary function / 列表里显示短名 FAF」。
 * 这里换成一个自己的子类：下拉收起时表头用全名，展开后每一行用 ModInfo.modName（本模组那条就是 FAF）。</p>
 */
public class ModSwitcherDropdown extends WidgetDropDownList<ModInfo> {

    private final String headerText;
    private final String ownModId;
    /** 每帧渲染时重置：用来区分“表头那一次取字”和“列表行的取字”。 */
    private int displayCalls;

    public ModSwitcherDropdown(int x, int y, int width, int height, int maxHeight, int entryHeight,
                               List<ModInfo> entries, ModInfo selected, String headerText, String ownModId) {
        super(x, y, width, height, maxHeight, entryHeight, entries, modInfo -> modInfo == null ? "" : modInfo.modName());
        this.headerText = headerText;
        this.ownModId = ownModId;

        // 直接写字段而不是调 setSelectedEntry(...)，否则会在构造期就触发界面切换
        this.selectedEntry = selected;
        this.selectedIndex = entries.indexOf(selected);
    }

    @Override
    protected String getDisplayString(ModInfo entry) {
        // 表头（每一帧里第一次取显示串）始终用全名；展开后的列表行一律用各自的 modName（本模组是 FAF）
        boolean headerSlot = this.displayCalls++ == 0;
        if (headerSlot && this.headerText != null) {
            return this.headerText;
        }
        if (!this.isOpen && entry != null && entry.equals(this.getSelectedEntry()) && this.headerText != null) {
            return this.headerText;
        }
        return super.getDisplayString(entry);
    }

    @Override
    public void render(fi.dy.masa.malilib.render.GuiContext context, int mouseX, int mouseY, boolean isActive) {
        this.displayCalls = 0;
        super.render(context, mouseX, mouseY, isActive);
    }

    @Override
    protected void setSelectedEntry(int index) {
        super.setSelectedEntry(index);

        ModInfo info = this.getSelectedEntry();
        if (info == null || info.configScreenSupplier() == null) {
            return;
        }
        // 选自己就不要再开一个新界面了
        if (this.ownModId.equals(info.modId())) {
            return;
        }

        Screen screen = info.configScreenSupplier().get();
        if (screen != null) {
            Minecraft.getInstance().gui.setScreen(screen);
        }
    }
}
