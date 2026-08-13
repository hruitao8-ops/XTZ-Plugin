package me.freetask.data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务定义（对应 data/task/*.json）
 *
 * 支持击杀实体、MythicMobs、挖掘方块、造成伤害、在线时长、物品提交等任务类型。
 */
public class TaskData {

    public String id;
    public String name;
    public String cycleType;      // DAY / WEEK / MONTH
    public String taskType;       // KILL_ENTITY / KILL_MYTHICMOBS / BLOCK_BREAK / ...
    public String icon;           // 材质名，如 IRON_SWORD
    public TaskReward taskReward; // 奖励
    public TaskConfig config;     // 目标配置
    public int weight = 100;      // 随机分配权重
    public String permission = "";// 领取所需权限（空=所有人）
    public boolean enable = true; // 是否启用
    public long createTime;       // 创建时间戳
    public String description = ""; // 任务介绍/背景文案（可选），左键详情面板展示，支持换行

    /**
     * 权限组奖励：key=权限节点（如 tz.vip），value=该组玩家领取时实际发放的奖励，覆盖基础 taskReward。
     * 仅在玩家拥有对应权限节点时生效；玩家不匹配任何 key 时，仍使用 taskReward 基础奖励。
     * 这样无需为 VIP 另写一份任务——只要在原任务下追加权限组奖励即可实现“基础任务 + VIP 加成”。
     */
    public Map<String, TaskReward> permissionRewards = new LinkedHashMap<>();

    public TaskConfig getConfig() {
        return config == null ? new TaskConfig() : config;
    }

    public TaskReward getReward() {
        return taskReward == null ? new TaskReward() : taskReward;
    }

    /** 目标配置对象（含 configuration 文本） */
    public static class TaskConfig {
        public String configuration = "";
    }
}
