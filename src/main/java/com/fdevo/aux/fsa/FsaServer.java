package com.fdevo.aux.fsa;

import com.fdevo.aux.config.SweeperFilterFile;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;

/**
 * 服务端：处理移植过来的这些功能在服务端的部分（物品整理、槽位锁、落地保护、聊天提示）。
 *
 * <p>原 FSA 的配方编辑与扫地机功能已按要求移除。
 */
public final class FsaServer {

    /** 最近一次从客户端带过来的扫地机名单条目数（-1 = 还没同步过），给自动验收读。 */
    public static volatile int lastSweeperSyncCount = -1;

    private FsaServer() {
    }

    public static void init() {
        AutoWater.init();
        LockedSlots.load();
        ChatConfig.load();
    }

    public static void handle(ServerPlayer player, String raw) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        JsonObject msg;
        try {
            msg = FsaNet.GSON.fromJson(raw, JsonObject.class);
        } catch (Exception ex) {
            return;
        }
        if (msg == null) {
            return;
        }
        String op = msg.has("op") ? msg.get("op").getAsString() : "";
        switch (op) {
            case "request" -> sendSync(player, null);
            case "sort_inventory" -> {
                Fsa.LOGGER.info("FSA server sort_inventory from {}", player.getName().getString());
                InventorySorter.sort(player);
                sendSync(player, null);
            }
            case "lock_slot" -> {
                int slot = msg.has("slot") ? msg.get("slot").getAsInt() : -1;
                boolean locked = msg.has("locked") && msg.get("locked").getAsBoolean();
                Fsa.LOGGER.info("FSA server lock_slot {} -> {} from {}", slot, locked,
                        player.getName().getString());
                if (slot >= 0 && slot < 36) {
                    LockedSlots.setLocked(player, slot, locked);
                    sendSync(player, null);
                }
            }
            case "auto_water" -> AutoWater.request(player);
            case "sweeper_filter" -> {
                // 客户端开界面改了名单 → 自动带到（专用）服务器：写到本机的 config/fdevo_aux/sweeper_filter.json，
                // 地毯附加包的扫地机每秒比对文件时间戳，一个 tick 内就热加载，不用手动拷文件。
                if (!canEdit(player)) {
                    sendSync(player, "没有权限修改扫地机名单（需要 OP 2 级）");
                    return;
                }
                String whitelist = string(msg, "whitelist");
                String blacklist = string(msg, "blacklist");
                int count = SweeperFilterFile.write(whitelist, blacklist);
                lastSweeperSyncCount = count;
                Fsa.LOGGER.info("FSA server sweeper_filter from {} -> {} 项，写入 {}",
                        player.getName().getString(), count, SweeperFilterFile.file());
                sendSync(player, "扫地机名单已同步到服务器（" + count + " 项）");
            }
            case "chat_config" -> {
                if (!canEdit(player)) {
                    sendSync(player, "没有权限修改聊天提示（需要 OP 2 级）");
                    return;
                }
                ChatConfig.enabled = !msg.has("enabled") || msg.get("enabled").getAsBoolean();
                ChatConfig.join = string(msg, "join");
                ChatConfig.quit = string(msg, "quit");
                ChatConfig.death = string(msg, "death");
                ChatConfig.save();
                broadcastSync(server, null);
            }
            default -> sendSync(player, "未知请求");
        }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }

    public static boolean canEdit(ServerPlayer player) {
        if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        MinecraftServer server = player.level().getServer();
        return server != null && server.isSingleplayer()
                && server.isSingleplayerOwner(new NameAndId(player.getGameProfile()));
    }

    public static void sendSync(ServerPlayer player, String message) {
        JsonObject o = new JsonObject();
        o.addProperty("op", "sync");
        o.add("lockedSlots", LockedSlots.toJson(player));
        o.addProperty("chatEnabled", ChatConfig.enabled);
        o.addProperty("chatJoin", ChatConfig.join);
        o.addProperty("chatQuit", ChatConfig.quit);
        o.addProperty("chatDeath", ChatConfig.death);
        if (message != null) {
            o.addProperty("message", message);
        }
        ServerPlayNetworking.send(player, FsaNet.of(o));
    }

    public static void broadcastSync(MinecraftServer server, String message) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendSync(player, message);
        }
    }
}
