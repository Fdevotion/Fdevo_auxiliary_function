package com.fdevo.aux.fsa.client;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * 客户端聊天提示替换：加入 / 退出 / 死亡 / 击杀。
 *
 * <p>只处理原版游戏消息（{@code ClientReceiveMessageEvents.MODIFY_GAME}），不会碰玩家聊天。
 * 模板为空时保持原版消息；模板只写「玩家名后面的内容」，玩家名由本类自动拼在最前面，
 * 而且**玩家名不吃配置颜色**，配置颜色只作用在名字后面那段文字上。</p>
 */
public final class CustomChatMessages {
    private CustomChatMessages() {
    }

    public static void init() {
        ClientReceiveMessageEvents.MODIFY_GAME.register(CustomChatMessages::modify);
    }

    private static Component modify(Component message, boolean overlay) {
        if (!FsaConfigs.CUSTOM_CHAT_MESSAGES.getBooleanValue()
                || !(message.getContents() instanceof TranslatableContents contents)) {
            return message;
        }

        String key = contents.getKey();
        String template;
        int color;
        if (key.startsWith("multiplayer.player.joined")) {
            template = FsaConfigs.JOIN_MESSAGE.getStringValue();
            color = FsaConfigs.JOIN_COLOR.getIntegerValue();
        } else if (key.startsWith("multiplayer.player.left")) {
            template = FsaConfigs.QUIT_MESSAGE.getStringValue();
            color = FsaConfigs.QUIT_COLOR.getIntegerValue();
        } else if (key.startsWith("death.attack")) {
            // 被玩家/生物打死：走「击杀提示」的颜色
            template = FsaConfigs.DEATH_MESSAGE.getStringValue();
            color = FsaConfigs.KILL_COLOR.getIntegerValue();
        } else if (key.startsWith("death.")) {
            template = FsaConfigs.DEATH_MESSAGE.getStringValue();
            color = FsaConfigs.DEATH_COLOR.getIntegerValue();
        } else {
            return message;
        }

        if (template == null || template.isBlank()) {
            return message;
        }

        String original = message.getString();
        String player = firstArg(contents);
        return build(template, player, original, color);
    }

    /**
     * 把模板拼成一条聊天组件（开发验收和实际渲染走同一条路）。
     *
     * <p>玩家名原样拼在最前面、保持默认颜色；配置里的颜色只作用在它后面那段文字上。
     * 那段文字里如果写了 {@code &a} / {@code §a} 这类传统颜色码，会按码切段上色，
     * 没有写码的部分才用配置里的色块颜色。</p>
     */
    public static Component build(String template, String playerName, String original, int color) {
        String body = template
                .replace("{player}", "")
                .replace("{message}", original);

        MutableComponent out = Component.empty();
        out.append(Component.literal(playerName));
        appendLegacy(out, body, color & 0xFFFFFF);
        return out;
    }

    /** 按 {@code &}/{@code §} 颜色码切段；没有码的段落用 {@code defaultColor}。 */
    private static void appendLegacy(MutableComponent out, String text, int defaultColor) {
        Style current = Style.EMPTY.withColor(defaultColor);
        StringBuilder buffer = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < text.length()) {
                ChatFormatting formatting = ChatFormatting.getByCode(Character.toLowerCase(text.charAt(i + 1)));
                if (formatting != null) {
                    if (!buffer.isEmpty()) {
                        out.append(Component.literal(buffer.toString()).withStyle(current));
                        buffer.setLength(0);
                    }
                    current = formatting == ChatFormatting.RESET
                            ? Style.EMPTY.withColor(defaultColor)
                            : current.applyLegacyFormat(formatting);
                    i++;
                    continue;
                }
            }
            buffer.append(c);
        }
        if (!buffer.isEmpty()) {
            out.append(Component.literal(buffer.toString()).withStyle(current));
        }
    }

    private static String firstArg(TranslatableContents contents) {
        Object[] args = contents.getArgs();
        if (args.length == 0) {
            return "";
        }
        Object first = args[0];
        return first instanceof Component component ? component.getString() : String.valueOf(first);
    }
}
