package com.fdevo.aux.fsa.client;

import com.fdevo.aux.fsa.Fsa;
import com.fdevo.aux.fsa.FsaNet;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * 客户端网络：接收服务端同步（槽位锁 / 聊天提示），并发送整理、锁槽、落地保护、聊天配置等请求。
 */
public final class FsaClientNet {

    private FsaClientNet() {
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(FsaNet.TYPE, (payload, context) ->
                context.client().execute(() -> handle(payload.json())));
    }

    private static void handle(String raw) {
        JsonObject msg;
        try {
            msg = FsaNet.GSON.fromJson(raw, JsonObject.class);
        } catch (Exception ex) {
            return;
        }
        if (msg == null || !msg.has("op")) {
            return;
        }
        if (!"sync".equals(msg.get("op").getAsString())) {
            return;
        }
        if (msg.has("chatEnabled")) {
            FsaConfigs.setChatFromServer(
                    msg.get("chatEnabled").getAsBoolean(),
                    msg.has("chatJoin") ? msg.get("chatJoin").getAsString() : "",
                    msg.has("chatQuit") ? msg.get("chatQuit").getAsString() : "",
                    msg.has("chatDeath") ? msg.get("chatDeath").getAsString() : "");
        }
        LockedSlotsClient.setFromJson(msg.getAsJsonArray("lockedSlots"));
        String message = msg.has("message") ? msg.get("message").getAsString() : null;
        if (message != null && !message.isEmpty()) {
            ClientUiMessages.show(message);
        }
    }

    public static void requestSync() {
        JsonObject o = new JsonObject();
        o.addProperty("op", "request");
        send(o);
    }

    public static void sendChatConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("op", "chat_config");
        o.addProperty("enabled", FsaConfigs.CUSTOM_CHAT_MESSAGES.getBooleanValue());
        o.addProperty("join", FsaConfigs.JOIN_MESSAGE.getStringValue());
        o.addProperty("quit", FsaConfigs.QUIT_MESSAGE.getStringValue());
        o.addProperty("death", FsaConfigs.DEATH_MESSAGE.getStringValue());
        send(o);
    }

    public static void sendSortInventory() {
        Fsa.LOGGER.info("FSA client sends sort_inventory");
        JsonObject o = new JsonObject();
        o.addProperty("op", "sort_inventory");
        send(o);
    }

    public static void sendAutoWater() {
        JsonObject o = new JsonObject();
        o.addProperty("op", "auto_water");
        send(o);
    }

    /** 把本地扫地机名单推到服务端，让它写进自己的 config/fdevo_aux/sweeper_filter.json。 */
    public static void sendSweeperFilter(String whitelist, String blacklist) {
        JsonObject o = new JsonObject();
        o.addProperty("op", "sweeper_filter");
        o.addProperty("whitelist", whitelist == null ? "" : whitelist);
        o.addProperty("blacklist", blacklist == null ? "" : blacklist);
        send(o);
    }

    public static void sendLockSlot(int slot, boolean locked) {
        Fsa.LOGGER.info("FSA client sends lock_slot {} -> {}", slot, locked);
        JsonObject o = new JsonObject();
        o.addProperty("op", "lock_slot");
        o.addProperty("slot", slot);
        o.addProperty("locked", locked);
        send(o);
    }

    private static void send(JsonObject o) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPlayNetworking.send(FsaNet.of(o));
    }
}
