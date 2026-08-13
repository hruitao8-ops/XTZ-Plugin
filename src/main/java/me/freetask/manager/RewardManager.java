package me.freetask.manager;

import me.freetask.Main;
import me.freetask.data.TaskData;
import me.freetask.data.TaskReward;
import me.freetask.util.ErrorReporter;
import me.freetask.util.ItemUtil;

import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 奖励发放管理器：发放物品、执行命令、金币、点券、经验。
 *
 * Vault（金币）与 PlayerPoints（点券）通过反射对接，插件在没有这些依赖时也能正常编译运行，
 * 仅对应奖励项会被跳过并提示。无任何授权/云端/收费逻辑。
 */
public class RewardManager {

    private final Main plugin;

    public RewardManager(Main plugin) {
        this.plugin = plugin;
    }

    public void give(Player player, TaskData task) {
        TaskReward r = resolveReward(player, task);

        // 物品
        if (r.itemStacks != null) {
            for (String encoded : r.itemStacks) {
                try {
                    ItemStack item = ItemUtil.decode(encoded);
                    if (item == null) continue;
                    player.getInventory().addItem(item).forEach((k, v) ->
                            player.getWorld().dropItemNaturally(player.getLocation(), v));
                } catch (Throwable t) {
                    ErrorReporter.report("发奖-物品(" + player.getName() + "," + task.name + ")", t);
                }
            }
        }

        // 经验
        try {
            if (r.exp > 0) {
                player.giveExp((int) r.exp);
            }
        } catch (Throwable t) {
            ErrorReporter.report("发奖-经验(" + player.getName() + "," + task.name + ")", t);
        }

        // 金币（Vault）
        try {
            if (r.money > 0) {
                depositMoney(player, r.money);
            }
        } catch (Throwable t) {
            ErrorReporter.report("发奖-金币(" + player.getName() + "," + task.name + ")", t);
        }

        // 点券（PlayerPoints）
        try {
            if (r.playerpoints > 0) {
                givePlayerPoints(player, r.playerpoints);
            }
        } catch (Throwable t) {
            ErrorReporter.report("发奖-点券(" + player.getName() + "," + task.name + ")", t);
        }

        // 命令
        if (r.commands != null) {
            for (String cmd : r.commands) {
                if (cmd == null || cmd.isEmpty()) continue;
                try {
                    String replaced = cmd.replace("%player_name%", player.getName());
                    if (replaced.startsWith("op:")) {
                        String real = replaced.substring(3).trim();
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), real);
                    } else {
                        player.performCommand(replaced);
                    }
                } catch (Throwable t) {
                    ErrorReporter.report("发奖-命令(" + player.getName() + "," + task.name + "): " + cmd, t);
                }
            }
        }

    }

    /**
     * 解析玩家实际应得的奖励：
     * 若任务配置了 permissionRewards，则按声明顺序检查玩家是否拥有其中的权限节点，
     * 命中第一个即返回该权限组奖励（覆盖基础奖励）；若都不匹配，则返回基础 taskReward。
     * 这样同一份基础任务即可实现“普通玩家拿基础奖励、VIP 权限组拿更高奖励”，无需另写任务。
     */
    public TaskReward resolveReward(Player player, TaskData task) {
        if (task.permissionRewards != null && !task.permissionRewards.isEmpty()) {
            for (Map.Entry<String, TaskReward> e : task.permissionRewards.entrySet()) {
                // 直接匹配 key，或拼成完整权限节点 tz.<key> 匹配（兼容短名写法）
                if (player.hasPermission(e.getKey()) || player.hasPermission("tz." + e.getKey())) {
                    return e.getValue() != null ? e.getValue() : task.getReward();
                }
            }
        }
        return task.getReward();
    }

    /** 通过反射调用 Vault Economy 存入金币 */
    private void depositMoney(Player player, double amount) {
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            org.bukkit.plugin.RegisteredServiceProvider<?> reg = Bukkit.getServicesManager()
                    .getRegistration(econClass);
            if (reg == null) {
                plugin.getLogger().info("未检测到 Vault，金币奖励(" + amount + ")已跳过。");
                return;
            }
            Object econ = reg.getProvider();
            Method deposit = econClass.getMethod("depositPlayer", org.bukkit.OfflinePlayer.class, double.class);
            deposit.invoke(econ, player, amount);
        } catch (ClassNotFoundException e) {
            plugin.getLogger().info("未安装 Vault，金币奖励(" + amount + ")已跳过。");
        } catch (Exception e) {
            plugin.getLogger().warning("发放金币失败: " + e.getMessage());
        }
    }

    /**
     * 获取 PlayerPoints 的 API 实例，兼容 2.x / 3.x / 4.x。
     * - 3.x/4.x：主类 extends RosePlugin，API 需通过 PlayerPoints.getInstance().getAPI() 取得；
     * - 2.x：API 是独立类，需 new PlayerPointsAPI(PlayerPoints 主类实例)；
     * - 部分版本还会把 API 注册到 Bukkit 服务。
     */
    private Object getPlayerPointsAPI() {
        try {
            Class<?> apiClass = Class.forName("org.black_ixx.playerpoints.PlayerPointsAPI");
            Class<?> ppClass = Class.forName("org.black_ixx.playerpoints.PlayerPoints");
            // 1) 3.x/4.x：PlayerPoints.getInstance().getAPI()
            try {
                Object pp = ppClass.getMethod("getInstance").invoke(null);
                if (pp != null) {
                    Object api = ppClass.getMethod("getAPI").invoke(pp);
                    if (api != null) return api;
                }
            } catch (Throwable ignored) { /* 2.x 无 getInstance/getAPI */ }
            // 2) 服务注册（部分版本）
            org.bukkit.plugin.RegisteredServiceProvider<?> reg =
                    Bukkit.getServicesManager().getRegistration(apiClass);
            if (reg != null && reg.getProvider() != null) return reg.getProvider();
            // 3) 2.x：new PlayerPointsAPI(PlayerPoints 主类实例)
            org.bukkit.plugin.Plugin ppPlugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
            if (ppPlugin != null && ppClass.isInstance(ppPlugin)) {
                try {
                    Constructor<?> ctor = apiClass.getConstructor(ppClass);
                    return ctor.newInstance(ppPlugin);
                } catch (Throwable ignored) { /* 构造失败则放弃 */ }
            }
        } catch (ClassNotFoundException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    /** 启用时打印经济/点券挂钩状态，便于排查奖励是否正常接入（非调试垃圾日志，可长期保留） */
    public void logHookStatus() {
        // Vault 经济
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            org.bukkit.plugin.RegisteredServiceProvider<?> reg =
                    Bukkit.getServicesManager().getRegistration(econClass);
            if (reg != null && reg.getProvider() != null) {
                plugin.getLogger().info("已接入 Vault 经济（金币奖励可用）");
            } else {
                plugin.getLogger().info("未检测到 Vault 经济插件，金币奖励将跳过");
            }
        } catch (ClassNotFoundException e) {
            plugin.getLogger().info("未安装 Vault，金币奖励将跳过");
        } catch (Exception e) {
            plugin.getLogger().info("Vault 经济状态检测异常: " + e.getMessage());
        }
        // PlayerPoints
        Object api = getPlayerPointsAPI();
        if (api != null) {
            plugin.getLogger().info("已接入 PlayerPoints（点券奖励可用）");
        } else {
            plugin.getLogger().info("未检测到 PlayerPoints，点券奖励将跳过");
        }
    }

    /**
     * 通过反射调用 PlayerPoints 发放点券。
     * 兼容 2.x 的 give(String,int) 与 3.x 的 give(UUID,int) 两套 API，
     * 这样无论玩家装的是哪个大版本，点券奖励都能正常发放。
     */
    private void givePlayerPoints(Player player, int amount) {
        try {
            Class<?> apiClass = Class.forName("org.black_ixx.playerpoints.PlayerPointsAPI");
            Object api = getPlayerPointsAPI();
            if (api == null) {
                plugin.getLogger().info("未安装 PlayerPoints，点券奖励(" + amount + ")已跳过。");
                return;
            }
            // 优先使用 3.x 的 give(UUID,int)，方法不存在则退回 2.x 的 give(String,int)
            try {
                Method give = apiClass.getMethod("give", UUID.class, int.class);
                give.invoke(api, player.getUniqueId(), amount);
            } catch (NoSuchMethodException ex) {
                Method give = apiClass.getMethod("give", String.class, int.class);
                give.invoke(api, player.getName(), amount);
            }
        } catch (ClassNotFoundException e) {
            plugin.getLogger().info("未安装 PlayerPoints，点券奖励(" + amount + ")已跳过。");
        } catch (Exception e) {
            plugin.getLogger().warning("发放点券失败: " + e.getMessage());
        }
    }

    /** 读取玩家金币余额（Vault Economy）。未安装 Vault/经济插件时返回 -1。 */
    public double getMoneyBalance(Player player) {
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            org.bukkit.plugin.RegisteredServiceProvider<?> reg =
                    Bukkit.getServicesManager().getRegistration(econClass);
            if (reg == null) return -1;
            Object econ = reg.getProvider();
            Method m = econClass.getMethod("getBalance", org.bukkit.OfflinePlayer.class);
            Object r = m.invoke(econ, player);
            return (r instanceof Number) ? ((Number) r).doubleValue() : -1;
        } catch (ClassNotFoundException e) {
            return -1;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 读取玩家点券余额（PlayerPoints）。未安装时返回 -1。兼容 2.x/3.x 的 look 接口。 */
    public int getPointsBalance(Player player) {
        try {
            Class<?> apiClass = Class.forName("org.black_ixx.playerpoints.PlayerPointsAPI");
            Object api = getPlayerPointsAPI();
            if (api == null) return -1;
            try {
                Method look = apiClass.getMethod("look", UUID.class);
                Object r = look.invoke(api, player.getUniqueId());
                return (r instanceof Number) ? ((Number) r).intValue() : -1;
            } catch (NoSuchMethodException e) {
                Method look = apiClass.getMethod("look", String.class);
                Object r = look.invoke(api, player.getName());
                return (r instanceof Number) ? ((Number) r).intValue() : -1;
            }
        } catch (ClassNotFoundException e) {
            return -1;
        } catch (Exception e) {
            return -1;
        }
    }
}
