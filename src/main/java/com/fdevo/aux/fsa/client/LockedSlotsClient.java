package com.fdevo.aux.fsa.client;

import com.google.gson.JsonArray;

import java.util.HashSet;
import java.util.Set;

public final class LockedSlotsClient {
    private static final Set<Integer> LOCKED = new HashSet<>();

    private LockedSlotsClient() {
    }

    public static void setFromJson(JsonArray array) {
        LOCKED.clear();
        if (array == null) {
            return;
        }
        for (var element : array) {
            int slot = element.getAsInt();
            if (slot >= 0 && slot < 36) {
                LOCKED.add(slot);
            }
        }
    }

    public static boolean isLocked(int slot) {
        return LOCKED.contains(slot);
    }

    public static void setLocked(int slot, boolean locked) {
        if (locked) {
            LOCKED.add(slot);
        } else {
            LOCKED.remove(slot);
        }
    }
}
