package me.freetask.data;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务奖励（对应 TaskData.taskReward）
 */
public class TaskReward {

    /** 物品奖励：每个元素是 base64(gzip(Bukkit 序列化 ItemStack)) 字符串 */
    public List<String> itemStacks = new ArrayList<>();

    /** 命令奖励：支持 %player_name% 占位符；以 "op:" 开头则以后台 OP 权限执行 */
    public List<String> commands = new ArrayList<>();

    public double money = 0;        // 金币（需 Vault）
    public int playerpoints = 0;    // 点券（需 PlayerPoints）
    public double exp = 0;          // 经验
    public boolean auto = false;     // 完成后是否自动领取
}
