package com.fdevo.aux.fsa.mixin;

import com.fdevo.aux.fsa.client.CommandHints;
import com.fdevo.aux.fsa.client.FsaConfigs;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * 把指令补全列表改成“指令 - 中文含义”的一行式显示。
 * 优先使用 Carpet 等模组通过 Suggestion tooltip 提供的说明，
 * 没有时使用 FSA 内置的原版指令词典。
 */
@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public abstract class CommandSuggestionsMixin {
    private static final int ROW_HEIGHT = 12;
    private static final int MAX_ROWS = 10;

    @Shadow @Final private Rect2i rect;
    @Shadow @Final private List<Suggestion> suggestionList;
    @Shadow private int offset;
    @Shadow private int current;
    @Shadow @Final private String originalContents;

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void fsa$drawChineseHints(GuiGraphicsExtractor ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!FsaConfigs.COMMAND_HINTS.getBooleanValue()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int rows = Math.min(this.suggestionList.size() - this.offset, MAX_ROWS);
        if (rows <= 0) {
            return;
        }

        String[] labels = new String[rows];
        String[] hints = new String[rows];
        boolean hasAnyHint = false;
        int maxWidth = this.rect.getWidth();

        for (int row = 0; row < rows; row++) {
            Suggestion suggestion = this.suggestionList.get(this.offset + row);
            String label = suggestion.getText();
            String hint = CommandHints.hintFor(this.originalContents, suggestion)
                    .replace('\n', ' ')
                    .replace('\r', ' ')
                    .trim();
            labels[row] = label;
            hints[row] = hint;
            if (!hint.isEmpty()) {
                hasAnyHint = true;
            }
            int width = hint.isEmpty()
                    ? mc.font.width(label)
                    : mc.font.width(label) + mc.font.width(" - ") + mc.font.width(hint);
            maxWidth = Math.max(maxWidth, width);
        }

        if (!hasAnyHint) {
            return;
        }

        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int maxTextWidth = Math.max(1, screenWidth - this.rect.getX() - 8);
        maxWidth = Math.min(maxWidth, maxTextWidth);

        for (int row = 0; row < rows; row++) {
            String label = labels[row];
            String hint = hints[row];
            if (!hint.isEmpty()) {
                while (!hint.isEmpty()
                        && mc.font.width(label) + mc.font.width(" - ") + mc.font.width(hint) > maxWidth) {
                    hint = hint.substring(0, hint.length() - 1);
                }
            }

            int x = this.rect.getX() + 2;
            int y = this.rect.getY() + row * ROW_HEIGHT + 2;
            int rowRight = this.rect.getX() + maxWidth + 4;
            ctx.fill(this.rect.getX(), y - 2, rowRight, y + ROW_HEIGHT - 2, 0xFF101010);

            boolean selected = this.offset + row == this.current;
            ctx.text(mc.font, label, x, y, selected ? 0xFFFFFF00 : 0xFFAAAAAA);
            if (!hint.isEmpty()) {
                int hintX = x + mc.font.width(label);
                ctx.text(mc.font, " - ", hintX, y, 0xFF777777);
                ctx.text(mc.font, hint, hintX + mc.font.width(" - "), y, 0xFFBBBBBB);
            }
        }
    }
}
