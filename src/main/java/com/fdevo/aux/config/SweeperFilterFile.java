package com.fdevo.aux.config;

import com.fdevo.aux.FdevoAux;
import com.fdevo.aux.fsa.Fsa;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 扫地机名单的共享文件：{@code config/fdevo_aux/sweeper_filter.json}。
 *
 * <p>扫地机本身跑在 Fdevo 地毯附加包（fdevo-carpet-addition）里，规则叫 {@code fdevoSweeper}；
 * 它每秒看一眼这个文件的时间戳，变了就热加载。所以这里改完立刻生效，
 * 不需要网络包，也不需要重启。</p>
 *
 * <p>文件的格式必须和附加包那边的 {@code SweeperFilter} 保持一致：</p>
 * <pre>{@code
 * { "whitelist": ["minecraft:apple"], "blacklist": [] }
 * }</pre>
 */
public final class SweeperFilterFile {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private SweeperFilterFile() {
    }

    public static Path file() {
        return Fsa.configDir().resolve("sweeper_filter.json");
    }

    /** 磁盘上的白名单，拼成一行逗号分隔文本（给配置界面显示）。 */
    public static String readWhitelist() {
        return join(read().get(0));
    }

    /** 磁盘上的黑名单。 */
    public static String readBlacklist() {
        return join(read().get(1));
    }

    /** 把界面上编辑的两行文本写回文件；返回写进去的条目数（白 + 黑）。 */
    public static int write(String whitelistText, String blacklistText) {
        List<String> whitelist = parse(whitelistText);
        List<String> blacklist = parse(blacklistText);
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            JsonObject root = new JsonObject();
            root.add("whitelist", toArray(whitelist));
            root.add("blacklist", toArray(blacklist));
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 写入扫地机名单失败：{}", file(), e);
            return 0;
        }
        return whitelist.size() + blacklist.size();
    }

    public static int readCount() {
        List<List<String>> lists = read();
        return lists.get(0).size() + lists.get(1).size();
    }

    private static List<List<String>> read() {
        List<List<String>> result = List.of(new ArrayList<String>(), new ArrayList<String>());
        Path path = file();
        if (!Files.isRegularFile(path)) {
            return result;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            if (!json.isEmpty() && json.charAt(0) == '\uFEFF') {
                json = json.substring(1);
            }
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            if (root == null) {
                return result;
            }
            result.get(0).addAll(readList(root.get("whitelist")));
            result.get(1).addAll(readList(root.get("blacklist")));
        } catch (Exception e) {
            FdevoAux.LOGGER.warn("[fdevo_aux] 读取扫地机名单失败：{}", path, e);
        }
        return result;
    }

    private static List<String> readList(JsonElement element) {
        List<String> out = new ArrayList<>();
        if (element == null || !element.isJsonArray()) {
            return out;
        }
        for (JsonElement entry : element.getAsJsonArray()) {
            String id = normalize(entry.getAsString());
            if (id != null && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private static JsonArray toArray(List<String> list) {
        JsonArray array = new JsonArray();
        for (String id : list) {
            array.add(id);
        }
        return array;
    }

    /** 逗号/空格/中文逗号分隔 → 去重后的物品 id（认不出的直接丢掉）。 */
    public static List<String> parse(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text != null) {
            for (String part : text.split("[,，\\s]+")) {
                String id = normalize(part);
                if (id != null) {
                    result.add(id);
                }
            }
        }
        return new ArrayList<>(result);
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String id = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (id.isEmpty()) {
            return null;
        }
        if (id.indexOf(':') < 0) {
            id = "minecraft:" + id;
        }
        return Fsa.itemExists(id) ? id : null;
    }

    private static String join(List<String> list) {
        return String.join(", ", list);
    }
}
