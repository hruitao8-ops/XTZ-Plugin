package me.freetask.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 玩家数据（对应 data/player/&lt;玩家名&gt;.json）
 *
 * daily/weekly/monthlyTaskData 使用 "日期 -> 任务ID -> 进度条目" 三层映射，
 * onlineTimeData 记录在线时长。
 */
public class PlayerData {

    /** 每日任务：日期(yyyyMMdd) -> 任务ID -> 进度 */
    public Map<String, Map<String, TaskProgressEntry>> dailyTaskData = new LinkedHashMap<>();

    /** 每周任务：周期key(yyyyWW) -> 任务ID -> 进度 */
    public Map<String, Map<String, TaskProgressEntry>> weeklyTaskData = new LinkedHashMap<>();

    /** 每月任务：周期key(yyyyMM) -> 任务ID -> 进度 */
    public Map<String, Map<String, TaskProgressEntry>> monthlyTaskData = new LinkedHashMap<>();

    /** 在线时长（毫秒）：key 为 日/周/月 周期标识 */
    public Map<String, Long> onlineTimeData = new LinkedHashMap<>();

    /** 累计总在线时长（毫秒），用于 %onlinereward_all% 变量 */
    public long totalOnlineMillis = 0;

    /**
     * 已分配历史：周期key(如 20260812) -> 曾分配过的任务ID集合。
     * 用于防止“领完被移除的任务”在同周期内被重复补回（修复重启/重进服后已领任务又出现）。
     */
    public Map<String, java.util.LinkedHashSet<String>> assignedHistory = new LinkedHashMap<>();

    /**
     * 取指定周期的进度容器（周期key -> 任务ID -> 进度）
     *
     * @param cycle DAY / WEEK / MONTH
     * @param key   周期标识（与 TaskManager 生成的周期 key 一致）
     * @return 任务ID -> 进度 的映射
     */
    public Map<String, TaskProgressEntry> getContainer(String cycle, String key) {
        Map<String, Map<String, TaskProgressEntry>> container;
        switch (cycle) {
            case "WEEK":
                container = weeklyTaskData;
                break;
            case "MONTH":
                container = monthlyTaskData;
                break;
            default:
                container = dailyTaskData;
        }
        return container.computeIfAbsent(key, k -> new LinkedHashMap<>());
    }
}
