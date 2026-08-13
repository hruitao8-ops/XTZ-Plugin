package me.freetask.util;

import me.freetask.data.TaskData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务目标/进度解析工具。
 *
 * 目标配置（TaskData.config.configuration）格式为逐行 "目标名: 需要数量"，
 * 例如：<pre>小蜘蛛: 20
 * 游荡者: 20
 * 亡灵: 10</pre>
 *
 * 进度条目（TaskProgressEntry.configuration）格式为逐行 "目标名: 需要/已完成"。
 */
public final class ProgressHelper {

    private ProgressHelper() {
    }

    /** 解析目标配置为 目标名 -> 需要数量 */
    public static Map<String, Integer> parseTargets(TaskData task) {
        Map<String, Integer> map = new LinkedHashMap<>();
        String cfg = task.getConfig().configuration;
        if (cfg == null || cfg.trim().isEmpty()) {
            return map;
        }
        // ONLINE_TIME 可能是纯数字（分钟）
        if (task.taskType != null && task.taskType.equalsIgnoreCase("ONLINE_TIME")) {
            String t = cfg.trim();
            try {
                int minutes = Integer.parseInt(t);
                map.put("online-time", minutes);
                return map;
            } catch (NumberFormatException ignore) {
                // 继续按 name:count 解析
            }
        }
        for (String line : cfg.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            int idx = line.lastIndexOf(':');
            if (idx <= 0) continue;
            String name = line.substring(0, idx).trim();
            String num = line.substring(idx + 1).trim();
            try {
                map.put(name, Integer.parseInt(num));
            } catch (NumberFormatException ignore) {
                // 跳过无法解析的行
            }
        }
        return map;
    }

    /**
     * 解析进度条目文本为 目标名 -> 已完成数量
     * 若进度为空，则按目标配置初始化为全 0。
     */
    public static Map<String, Integer> parseProgress(TaskData task, String progressText) {
        Map<String, Integer> done = new LinkedHashMap<>();
        Map<String, Integer> targets = parseTargets(task);
        for (String key : targets.keySet()) {
            done.put(key, 0);
        }
        if (progressText == null || progressText.trim().isEmpty()) {
            return done;
        }
        for (String line : progressText.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            int idx = line.lastIndexOf(':');
            if (idx <= 0) continue;
            String name = line.substring(0, idx).trim();
            String rest = line.substring(idx + 1).trim();
            int slash = rest.lastIndexOf('/');
            String numStr = slash >= 0 ? rest.substring(slash + 1).trim() : rest;
            try {
                done.put(name, Integer.parseInt(numStr));
            } catch (NumberFormatException ignore) {
                // 忽略
            }
        }
        return done;
    }

    /** 将 目标/已完成 状态序列化为进度文本 */
    public static String buildProgressText(Map<String, Integer> targets, Map<String, Integer> done) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : targets.entrySet()) {
            int d = done.getOrDefault(e.getKey(), 0);
            if (sb.length() > 0) sb.append("\n");
            sb.append(e.getKey()).append(": ").append(e.getValue()).append("/").append(d);
        }
        return sb.toString();
    }

    /** 所有目标是否都已完成 */
    public static boolean isComplete(Map<String, Integer> targets, Map<String, Integer> done) {
        for (Map.Entry<String, Integer> e : targets.entrySet()) {
            if (done.getOrDefault(e.getKey(), 0) < e.getValue()) {
                return false;
            }
        }
        return !targets.isEmpty();
    }
}
