package me.freetask.data;

/**
 * 单个任务的玩家进度条目
 *
 * configuration 文本以 "目标名: 需要/已完成" 逐行存储，
 * 例如 "小蜘蛛: 20/5\n游荡者: 20/3"。空字符串表示该任务尚未开始统计。
 */
public class TaskProgressEntry {

    public String configuration = "";

    /**
     * 是否已领取/已完成：领取奖励后置为 true。
     * 任务完成后不再从条目中移除，而是保留并标记为已完成，
     * 这样 GUI 中仍能展示该任务且状态显示「已完成」。
     */
    public boolean claimed = false;

    public TaskProgressEntry() {
    }

    public TaskProgressEntry(String configuration) {
        this.configuration = configuration == null ? "" : configuration;
    }
}
