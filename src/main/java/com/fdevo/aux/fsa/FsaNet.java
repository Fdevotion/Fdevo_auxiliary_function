package com.fdevo.aux.fsa;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 唯一的网络包：内容是一个 JSON 信封。
 * C2S: {"op":"request"} / {"op":"sort_inventory"} / {"op":"lock_slot",...} / {"op":"auto_water"} / {"op":"chat_config",...}
 * S2C: {"op":"sync","lockedSlots":[...],"message":"..."}
 */
public record FsaNet(String json) implements CustomPacketPayload {
    public static final Gson GSON = new Gson();
    public static final Type<FsaNet> TYPE =
            new Type<>(Identifier.parse(Fsa.MOD_ID + ":main"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FsaNet> CODEC =
            CustomPacketPayload.codec(
                    (payload, buf) -> buf.writeUtf(payload.json, 2_000_000),
                    buf -> new FsaNet(buf.readUtf(2_000_000)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    public static FsaNet of(JsonObject object) {
        return new FsaNet(GSON.toJson(object));
    }

    public JsonObject object() {
        return GSON.fromJson(json, JsonObject.class);
    }
}
