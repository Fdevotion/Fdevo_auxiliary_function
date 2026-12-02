package com.fdevo.aux.fsa.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.brigadier.suggestion.Suggestion;

import net.minecraft.network.chat.Component;

/** 指令补全列表里使用的中文含义提示。 */
public final class CommandHints {
    private static final Map<String, String> HINTS = new HashMap<>();

    private CommandHints() {
    }

    /** 内置词典优先（保证 Carpet 等英文 tooltip 也显示中文），没有时再用模组自带提示。 */
    public static String hintFor(String input, Suggestion suggestion) {
        if (suggestion == null) {
            return "";
        }
        String builtIn = lookup(input, suggestion.getText(), false);
        if (!builtIn.isEmpty()) {
            return builtIn;
        }
        if (suggestion.getTooltip() != null) {
            String tooltip = suggestion.getTooltip().getString().trim();
            if (!tooltip.isEmpty()) {
                return tooltip;
            }
        }
        // 没有精确条目时退回该指令的顶层中文说明，保证每个补全项都有提示。
        return lookup(input, suggestion.getText(), true);
    }

    /**
     * @param input      聊天栏当前完整内容（可带开头的 /）
     * @param suggestion 补全项文本
     * @return 中文提示，没有对应条目时返回空字符串
     */
    public static String hintFor(String input, String suggestion) {
        return lookup(input, suggestion, true);
    }

    private static String lookup(String input, String suggestion, boolean allowTopLevelFallback) {
        String text = suggestion == null ? "" : suggestion.trim();
        if (text.isEmpty()) {
            return "";
        }
        text = stripNamespace(text);

        String raw = input == null ? "" : input.trim();
        if (raw.startsWith("/")) {
            raw = raw.substring(1);
        }

        List<String> tokens = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String part : raw.split("\\s+")) {
                if (!part.isEmpty()) {
                    tokens.add(part);
                }
            }
        }

        boolean trailingSpace = input != null && !input.isEmpty()
                && Character.isWhitespace(input.charAt(input.length() - 1));
        List<String> base = new ArrayList<>(tokens);
        if (!trailingSpace && !base.isEmpty()) {
            base.remove(base.size() - 1);
        }

        List<String> path = new ArrayList<>(base);
        path.add(text);

        // Carpet 规则本身：直接读取 carpet.rule.<rule>.desc 的本地化说明，
        // 这样所有 Carpet 附属模组的规则也能自动显示中文。
        if (path.size() == 2 && "carpet".equalsIgnoreCase(stripNamespace(path.get(0)))) {
            String rule = stripNamespace(path.get(1));
            String key = "carpet.rule." + rule + ".desc";
            String description = Component.translatable(key).getString();
            if (!description.isEmpty() && !description.equals(key)) {
                return description;
            }
        }

        // Carpet 的 /player <名字> <动作>：优先取动作含义，避免被顶层 player 提示截断。
        if (path.size() >= 3 && "player".equalsIgnoreCase(stripNamespace(path.get(0)))) {
            String action = HINTS.get("player " + stripNamespace(path.get(path.size() - 1)).toLowerCase(Locale.ROOT));
            if (action != null) {
                return action;
            }
        }

        for (int length = path.size(); length >= 2; length--) {
            String key = join(path.subList(0, length));
            String hint = HINTS.get(key);
            if (hint != null) {
                return hint;
            }
        }

        if (path.size() == 1) {
            String hint = HINTS.get(join(path));
            if (hint != null) {
                return hint;
            }
        }

        if (allowTopLevelFallback) {
            String topLevel = HINTS.get(stripNamespace(path.get(0)).toLowerCase(Locale.ROOT));
            if (topLevel != null) {
                return topLevel;
            }
        }
        return "";
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(stripNamespace(part).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static String stripNamespace(String value) {
        String text = value.trim();
        int colon = text.indexOf(':');
        if (colon >= 0 && colon + 1 < text.length()) {
            return text.substring(colon + 1);
        }
        return text;
    }

    private static void put(String key, String hint) {
        HINTS.put(key.toLowerCase(Locale.ROOT), hint);
    }

    static {
        // 顶层指令
        put("advancement", "进度与成就");
        put("attribute", "修改实体属性");
        put("ban", "封禁玩家");
        put("ban-ip", "封禁 IP");
        put("banlist", "查看封禁列表");
        put("bossbar", "Boss 血条");
        put("clear", "清空物品");
        put("clone", "复制方块区域");
        put("damage", "对实体造成伤害");
        put("data", "读写实体/方块数据");
        put("datapack", "数据包管理");
        put("debug", "调试功能");
        put("defaultgamemode", "设置默认游戏模式");
        put("deop", "取消管理员");
        put("dialog", "显示对话框");
        put("difficulty", "设置游戏难度");
        put("effect", "状态效果");
        put("enchant", "给物品附魔");
        put("execute", "执行命令");
        put("experience", "经验值");
        put("fill", "填充方块区域");
        put("forceload", "强制加载区块");
        put("function", "运行函数");
        put("gamemode", "切换游戏模式");
        put("gamerule", "修改游戏规则");
        put("give", "给予物品");
        put("help", "查看指令帮助");
        put("item", "修改物品");
        put("jfr", "性能分析");
        put("kick", "踢出玩家");
        put("kill", "杀死实体");
        put("list", "在线玩家列表");
        put("locate", "定位结构或生物群系");
        put("loot", "生成掉落物");
        put("me", "发送动作消息");
        put("msg", "发送私聊");
        put("op", "授予管理员");
        put("pardon", "解除封禁");
        put("pardon-ip", "解除 IP 封禁");
        put("particle", "生成粒子效果");
        put("place", "放置结构或特征");
        put("player", "玩家操作");
        put("playsound", "播放声音");
        put("profile", "玩家档案");
        put("publish", "公开局域网世界");
        put("random", "生成随机数");
        put("recipe", "解锁或移除配方");
        put("reload", "重载数据包");
        put("return", "设置命令返回值");
        put("ride", "骑乘或解除骑乘");
        put("save-all", "保存世界");
        put("save-off", "关闭自动保存");
        put("save-on", "开启自动保存");
        put("say", "广播消息");
        put("schedule", "计划执行函数");
        put("scoreboard", "计分板");
        put("seed", "查看世界种子");
        put("setblock", "放置单个方块");
        put("setidletimeout", "设置挂机踢出时间");
        put("setworldspawn", "设置世界出生点");
        put("spawnpoint", "设置玩家出生点");
        put("spectate", "旁观实体");
        put("spreadplayers", "随机分散玩家");
        put("stop", "停止服务器");
        put("stopsound", "停止播放声音");
        put("summon", "生成实体");
        put("tag", "修改实体标签");
        put("team", "队伍管理");
        put("teleport", "传送实体");
        put("tell", "发送私聊");
        put("tellraw", "发送富文本消息");
        put("fillbiome", "填充生物群系");
        put("jigsaw", "拼图结构生成");
        put("teammsg", "发送队伍消息");
        put("tm", "发送队伍消息");
        put("w", "发送私聊");
        put("version", "查看服务器版本");
        put("spark", "性能分析");
        put("test", "运行游戏测试");
        put("tick", "控制游戏刻");
        put("time", "设置或查询时间");
        put("title", "显示标题或动作栏");
        put("tp", "传送实体");
        put("transfer", "转移玩家到其他服务器");
        put("trigger", "触发计分板");
        put("waypoint", "路径点管理");
        put("weather", "设置天气");
        put("whitelist", "白名单管理");
        put("worldborder", "世界边界");
        put("xp", "经验值");

        // Carpet 及常见附属模组
        put("carpet", "Carpet 规则设置");
        put("counter", "计数器");
        put("distance", "测量两点距离");
        put("draw", "绘制形状");
        put("info", "查询玩家或实体信息");
        put("log", "日志记录器");
        put("mobai", "生物 AI 控制");
        put("perimeterinfo", "查询边界信息");
        put("ping", "查询网络延迟");
        put("profile", "性能分析");
        put("spawn", "生成实体或生物");
        put("carpet test", "运行 Carpet 测试");
        put("scarpet", "Scarpet 脚本");
        put("script", "脚本");
        put("tis", "TIS 设置");
        put("lifetime", "实体寿命追踪");
        put("microtiming", "微计时");
        put("manipulate", "实体操作");
        put("raycast", "射线检测");
        put("search", "搜索实体或方块");
        put("tracking", "实体追踪");
        put("raid", "袭击信息");
        put("ams", "AMS 设置");
        put("dds", "DDS 设置");
        put("org", "Org 设置");
        put("finder", "查找实体或方块");
        put("highlight", "高亮目标");
        put("dictionary", "词典查询");
        put("fga", "FGA 设置");
        put("igny", "IGNY 设置");
        put("neko", "Neko 设置");
        put("gugle", "Gugle 设置");
        put("crystal", "Crystal 设置");
        put("rems", "REMS 设置");
        put("hao", "Hao 设置");
        put("antideath", "AntiDeath 设置");
        put("extra", "Carpet Extra 设置");
        put("voidwarehouse", "虚空仓库");
        put("warehouse", "仓库");
        put("zoneguard", "区域保护");
        put("petTransfer", "宠物转移");
        put("commandBlockWhitelist", "命令方块白名单");
        put("easyPlaceEntity", "简易放置实体");
        put("rocketShulker", "火箭潜影盒");

        // Carpet 常用子指令
        put("carpet list", "列出所有 Carpet 规则");
        put("carpet reload", "重载 Carpet 设置");
        put("carpet setdefault", "设置规则默认值");
        put("carpet removedefault", "移除规则默认值");
        put("carpet search", "搜索 Carpet 规则");
        put("log list", "列出日志记录器");
        put("log subscribed", "查看已订阅日志");
        put("log unsubscribed", "查看未订阅日志");
        put("tick freeze", "冻结游戏刻");
        put("tick step", "单步执行游戏刻");
        put("tick sprint", "加速运行游戏刻");
        put("tick rate", "设置游戏刻速率");
        put("tick health", "查看游戏刻健康度");
        put("tick entities", "查看实体计时");
        put("tick status", "查看游戏刻状态");
        put("scarpet run", "运行 Scarpet 脚本");
        put("scarpet eval", "执行 Scarpet 表达式");
        put("scarpet event", "触发 Scarpet 事件");

        // 常用子指令
        put("time set", "设置世界时间");
        put("time add", "增加世界时间");
        put("time query", "查询世界时间");
        put("weather clear", "清除天气");
        put("weather rain", "开始下雨");
        put("weather thunder", "开始雷雨");
        put("gamemode survival", "生存模式");
        put("gamemode creative", "创造模式");
        put("gamemode adventure", "冒险模式");
        put("gamemode spectator", "旁观模式");
        put("difficulty peaceful", "和平难度");
        put("difficulty easy", "简单难度");
        put("difficulty normal", "普通难度");
        put("difficulty hard", "困难难度");
        put("effect give", "给予状态效果");
        put("effect clear", "清除状态效果");
        put("xp add", "增加经验");
        put("xp set", "设置经验");
        put("xp query", "查询经验");
        put("experience add", "增加经验");
        put("experience set", "设置经验");
        put("experience query", "查询经验");
        put("scoreboard objectives", "计分项管理");
        put("scoreboard players", "玩家分数管理");
        put("team add", "创建队伍");
        put("team remove", "删除队伍");
        put("team join", "加入队伍");
        put("team leave", "离开队伍");
        put("team list", "队伍列表");
        put("team modify", "修改队伍");
        put("team empty", "清空队伍");
        put("bossbar add", "创建 Boss 血条");
        put("bossbar remove", "删除 Boss 血条");
        put("bossbar set", "设置 Boss 血条");
        put("bossbar get", "查询 Boss 血条");
        put("bossbar list", "Boss 血条列表");
        put("datapack enable", "启用数据包");
        put("datapack disable", "禁用数据包");
        put("datapack list", "数据包列表");
        put("datapack reload", "重载数据包");
        put("execute run", "执行命令");
        put("execute as", "以实体身份执行");
        put("execute at", "在实体位置执行");
        put("execute if", "条件执行");
        put("execute unless", "反向条件执行");
        put("execute store", "存储命令结果");
        put("execute positioned", "指定位置执行");
        put("execute facing", "指定朝向执行");
        put("execute align", "对齐坐标执行");
        put("execute anchored", "指定锚点执行");
        put("execute in", "指定维度执行");
        put("execute rotated", "指定旋转执行");
        put("execute summon", "生成实体并执行");
        put("worldborder set", "设置世界边界大小");
        put("worldborder center", "设置世界边界中心");
        put("worldborder damage", "设置边界伤害");
        put("worldborder get", "查询世界边界");
        put("worldborder warning", "设置边界警告");
        put("whitelist add", "添加白名单玩家");
        put("whitelist remove", "移除白名单玩家");
        put("whitelist list", "白名单列表");
        put("whitelist on", "开启白名单");
        put("whitelist off", "关闭白名单");
        put("whitelist reload", "重载白名单");
        put("banlist ips", "查看 IP 封禁列表");
        put("banlist players", "查看玩家封禁列表");
        put("schedule function", "计划执行函数");
        put("schedule clear", "清除计划任务");
        put("tag add", "添加标签");
        put("tag remove", "移除标签");
        put("tag list", "列出标签");
        put("recipe give", "解锁配方");
        put("recipe take", "移除配方");
        put("advancement grant", "授予进度");
        put("advancement revoke", "撤销进度");
        put("attribute get", "查询属性");
        put("attribute set", "设置属性");
        put("attribute modifier", "修改属性修饰符");
        put("item replace", "替换物品");
        put("item modify", "修改物品");
        put("item give", "给予物品");
        put("loot give", "给予战利品");
        put("loot spawn", "生成战利品");
        put("loot insert", "放入战利品");
        put("place structure", "放置结构");
        put("place feature", "放置地物");
        put("place jigsaw", "拼图结构");
        put("random value", "随机取值");
        put("random roll", "随机掷骰");
        put("ride mount", "骑乘实体");
        put("ride dismount", "解除骑乘");
        put("waypoint add", "添加路径点");
        put("waypoint remove", "移除路径点");
        put("waypoint list", "路径点列表");
        put("dialog show", "显示对话框");
        put("dialog clear", "关闭对话框");

        // 原版常用子指令补全
        put("data get", "读取方块/实体数据");
        put("data merge", "合并数据");
        put("data modify", "修改数据");
        put("data remove", "删除数据");
        put("forceload add", "添加强制加载区块");
        put("forceload remove", "移除强制加载区块");
        put("forceload query", "查询强制加载区块");
        put("locate biome", "定位生物群系");
        put("locate poi", "定位兴趣点");
        put("locate structure", "定位结构");
        put("jigsaw generate", "生成拼图结构");
        put("scoreboard objectives add", "添加计分项");
        put("scoreboard objectives remove", "删除计分项");
        put("scoreboard objectives list", "列出计分项");
        put("scoreboard objectives setdisplay", "设置计分板显示位置");
        put("scoreboard objectives modify", "修改计分项");
        put("scoreboard players add", "增加分数");
        put("scoreboard players remove", "减少分数");
        put("scoreboard players set", "设置分数");
        put("scoreboard players get", "查询分数");
        put("scoreboard players reset", "重置分数");
        put("scoreboard players enable", "启用触发器");
        put("scoreboard players operation", "分数运算");
        put("title clear", "清除标题");
        put("title reset", "重置标题");
        put("title subtitle", "设置副标题");
        put("title title", "设置主标题");
        put("title times", "设置标题显示时间");
        put("title actionbar", "设置动作栏消息");
        put("waypoint modify", "修改路径点");
        put("waypoint list", "列出路径点");
        put("test block", "测试方块");
        put("test clear", "清除测试");
        put("test function", "测试函数");
        put("test run", "运行测试");
        put("execute on", "在指定关系上执行");
        put("execute positioned as", "以实体位置执行");
        put("execute if block", "条件：方块匹配");
        put("execute if blocks", "条件：区域方块匹配");
        put("execute if entity", "条件：实体存在");
        put("execute if score", "条件：分数比较");
        put("execute if data", "条件：数据存在");
        put("execute if dimension", "条件：维度匹配");
        put("execute if loaded", "条件：区块已加载");
        put("execute if function", "条件：函数成功");
        put("execute unless block", "反向条件：方块匹配");
        put("execute unless entity", "反向条件：实体存在");
        put("execute unless score", "反向条件：分数比较");
        put("return run", "执行并返回结果");
        put("return fail", "返回失败");
        put("random reset", "重置随机序列");
        put("loot replace", "替换容器战利品");
        put("item give", "给予物品");
        put("fillbiome replace", "替换生物群系");
        put("bossbar set players", "设置血条可见玩家");
        put("bossbar set color", "设置血条颜色");
        put("bossbar set style", "设置血条样式");
        put("bossbar set value", "设置血条数值");
        put("bossbar set max", "设置血条最大值");
        put("bossbar set name", "设置血条名称");
        put("bossbar set visible", "设置血条可见性");
        put("datapack enable", "启用数据包");
        put("datapack disable", "禁用数据包");
        put("datapack list", "数据包列表");
        put("datapack reload", "重载数据包");
        put("worldborder add", "扩大世界边界");
        put("worldborder buffer", "设置边界缓冲");
        put("worldborder damage amount", "设置边界伤害量");
        put("worldborder damage buffer", "设置边界伤害缓冲");
        put("whitelist reload", "重载白名单");
        put("banlist ips", "查看 IP 封禁列表");
        put("banlist players", "查看玩家封禁列表");
        put("schedule function", "计划执行函数");
        put("schedule clear", "清除计划任务");
        put("tag add", "添加标签");
        put("tag remove", "移除标签");
        put("tag list", "列出标签");
        put("recipe give", "解锁配方");
        put("recipe take", "移除配方");
        put("advancement grant", "授予进度");
        put("advancement revoke", "撤销进度");
        put("attribute get", "查询属性");
        put("attribute set", "设置属性");
        put("attribute modifier", "修改属性修饰符");
        put("item replace", "替换物品");
        put("item modify", "修改物品");
        put("loot give", "给予战利品");
        put("loot spawn", "生成战利品");
        put("loot insert", "放入战利品");
        put("place structure", "放置结构");
        put("place feature", "放置地物");
        put("place jigsaw", "拼图结构");
        put("random value", "随机取值");
        put("random roll", "随机掷骰");
        put("ride mount", "骑乘实体");
        put("ride dismount", "解除骑乘");
        put("dialog show", "显示对话框");
        put("dialog clear", "关闭对话框");

        // Carpet /player 常用动作
        put("player attack", "执行左键攻击");
        put("player use", "执行右键使用");
        put("player jump", "跳跃");
        put("player sneak", "潜行");
        put("player sprint", "疾跑");
        put("player stop", "停止当前动作");
        put("player drop", "掉落当前持有的物品");
        put("player dropStack", "掉落整组物品");
        put("player swap", "交换主副手");
        put("player mount", "骑乘附近的实体");
        put("player dismount", "下骑");
        put("player move", "朝指定方向移动");
        put("player look", "朝指定方向看");
        put("player turn", "转身");
        put("player kill", "杀死假玩家");
        put("player respawn", "重生假玩家");
        put("player shadow", "跟随玩家");
        put("player spawn", "生成假玩家");
        put("player teleport", "传送假玩家");
    }
}
