package com.fdevo.aux.fsa;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 服务端权威的玩家物品栏槽位锁。
 *
 * <p>锁定索引是玩家物品栏的 container slot（0–8 快捷栏，9–35 主物品栏），
 * 不是当前打开菜单的 slotId。锁只保护玩家自己的物品栏；容器里的槽位不参与。</p>
 */
public final class LockedSlots {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, Set<Integer>> LOCKS = new HashMap<>();

    private LockedSlots() {
    }

    private static Path file() {
        return Fsa.configDir().resolve("locked_slots.json");
    }

    public static void load() {
        LOCKS.clear();
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement element = GSON.fromJson(
                    Files.readString(file, StandardCharsets.UTF_8), JsonElement.class);
            if (element == null || !element.isJsonObject()) {
                return;
            }
            for (var entry : element.getAsJsonObject().entrySet()) {
                UUID uuid = UUID.fromString(entry.getKey());
                Set<Integer> slots = new HashSet<>();
                for (JsonElement slot : entry.getValue().getAsJsonArray()) {
                    int index = slot.getAsInt();
                    if (index >= 0 && index < 36) {
                        slots.add(index);
                    }
                }
                if (!slots.isEmpty()) {
                    LOCKS.put(uuid, slots);
                }
            }
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to load locked slots {}", file, ex);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(Fsa.configDir());
            JsonObject root = new JsonObject();
            for (var entry : LOCKS.entrySet()) {
                if (entry.getValue().isEmpty()) {
                    continue;
                }
                JsonArray array = new JsonArray();
                entry.getValue().stream().sorted().forEach(array::add);
                root.add(entry.getKey().toString(), array);
            }
            Files.writeString(file(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            Fsa.LOGGER.warn("Failed to save locked slots {}", file(), ex);
        }
    }

    public static boolean isLocked(Player player, int inventorySlot) {
        if (inventorySlot < 0 || inventorySlot >= 36) {
            return false;
        }
        Set<Integer> slots = LOCKS.get(player.getUUID());
        return slots != null && slots.contains(inventorySlot);
    }

    public static boolean setLocked(ServerPlayer player, int inventorySlot, boolean locked) {
        if (inventorySlot < 0 || inventorySlot >= 36) {
            return false;
        }
        Set<Integer> slots = LOCKS.computeIfAbsent(player.getUUID(), ignored -> new HashSet<>());
        boolean changed = locked ? slots.add(inventorySlot) : slots.remove(inventorySlot);
        if (changed) {
            save();
        }
        return changed;
    }

    /** 当前菜单里这个 slotId 是否是一个被锁的玩家物品栏槽位。 */
    public static boolean blocksClick(ServerPlayer player, int slotId) {
        if (slotId < 0 || slotId >= player.containerMenu.slots.size()) {
            return false;
        }
        Slot slot = player.containerMenu.getSlot(slotId);
        if (slot.container != player.getInventory()) {
            return false;
        }
        return isLocked(player, slot.getContainerSlot());
    }

    public static JsonArray toJson(ServerPlayer player) {
        JsonArray array = new JsonArray();
        Set<Integer> slots = LOCKS.get(player.getUUID());
        if (slots != null) {
            slots.stream().sorted().forEach(array::add);
        }
        return array;
    }

    public static List<Integer> slots(Player player) {
        Set<Integer> slots = LOCKS.get(player.getUUID());
        return slots == null ? List.of() : new ArrayList<>(slots);
    }
}
