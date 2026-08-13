package me.freetask.task;

/**
 * 任务类型，与任务 JSON 的 taskType 字段对应。
 *
 * 本插件实现的核心类型：KILL_ENTITY、KILL_MYTHICMOBS、BLOCK_BREAK、
 * ATTACK_DAMAGE、ONLINE_TIME、ITEM_SUBMIT。
 * 其余类型保留枚举以便数据兼容，暂以"未配置"处理。
 */
public enum TaskType {

    KILL_ENTITY,
    KILL_MYTHICMOBS,
    BLOCK_BREAK,
    ATTACK_DAMAGE,
    ONLINE_TIME,
    ITEM_SUBMIT,
    PLACEHOLDER,
    NONE;

    public static TaskType from(String s) {
        if (s == null) return NONE;
        try {
            return valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }
}
