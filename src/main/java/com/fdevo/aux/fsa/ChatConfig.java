package com.fdevo.aux.fsa;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 服务端的加入/退出/死亡聊天提示配置。
 *
 * <p>模板支持 {@code {player}}、{@code {message}} 和 {@code &} 颜色代码。
 * 配置在 {@code config/fdevo-survival-assistant/chat.json}，由服务端在
 * {@link net.minecraft.server.players.PlayerList#broadcastSystemMessage}
 * 广播前替换，因此所有客户端都能看到。</p>
 */
public final class ChatConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static boolean enabled = false;
    public static String join = "";
    public static String quit = "";
    public static String death = "";

    private ChatConfig() {
    }

    public static Path file() {
        return Fsa.configDir().resolve("chat.json");
    }

    public static void load() {
        enabled = false;
        join = "";
        quit = "";
        death = "";
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (!json.isEmpty() && json.charAt(0) == '\uFEFF') {
                json = json.substring(1);
            }
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            if (root == null) {
                return;
            }
            enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
            join = string(root, "join");
            quit = string(root, "quit");
            death = string(root, "death");
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to load chat config {}", file, ex);
        }
    }

    private static String string(JsonObject root, String key) {
        return root.has(key) && !root.get(key).isJsonNull() ? root.get(key).getAsString() : "";
    }

    public static void save() {
        try {
            Files.createDirectories(file().getParent());
            JsonObject root = new JsonObject();
            root.addProperty("enabled", enabled);
            root.addProperty("join", join);
            root.addProperty("quit", quit);
            root.addProperty("death", death);
            Files.writeString(file(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            Fsa.LOGGER.error("Failed to save chat config", ex);
        }
    }

    /** 在服务端广播前替换加入/退出/死亡消息；其他消息原样返回。 */
    public static Component apply(Component message) {
        if (message == null || !enabled || !(message.getContents() instanceof TranslatableContents contents)) {
            return message;
        }
        String key = contents.getKey();
        String template;
        if (key.startsWith("multiplayer.player.joined")) {
            template = join;
        } else if (key.startsWith("multiplayer.player.left")) {
            template = quit;
        } else if (key.startsWith("death.")) {
            template = death;
        } else {
            return message;
        }
        if (template == null || template.isBlank()) {
            return message;
        }

        String player = "";
        Object[] args = contents.getArgs();
        if (args.length > 0) {
            player = args[0] instanceof Component component
                    ? component.getString()
                    : String.valueOf(args[0]);
        }
        String text = template
                .replace("{player}", player)
                .replace("{message}", message.getString())
                .replace('&', '\u00a7');
        return Component.literal(text);
    }
}
