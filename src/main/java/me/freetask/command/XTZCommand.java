package me.freetask.command;

import me.freetask.Main;
import me.freetask.data.TaskData;
import me.freetask.data.TaskProgressEntry;
import me.freetask.task.TaskType;
import me.freetask.util.CycleKey;
import me.freetask.util.ProgressHelper;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

/**
 * XTZ 专属命令系统：/tztask（别名 task / tz）。
 *
 * 玩家命令：
 *   /tztask                 打开任务面板
 *   /tztask list            查看已分配的日/周/月任务
 *   /tztask progress <名称> 查看单个任务的进度
 *   /tztask claim <名称>    领取指定任务的奖励
 *   /tztask submit          将背包物品提交给「物品提交」类任务
 *
 * 管理员命令（需 freetask.admin）：
 *   /tztask reload                      重载配置与任务
 *   /tztask reset                       重置自己的每日任务（玩家自助）
 *   /tztask reset <玩家>                重置某玩家全部任务（管理员）
 *   /tztask reset <玩家> <名称>         重置某玩家某任务进度（管理员）
 *   /tztask give <玩家> <名称/ID>       手动为玩家分配任务
 *   /tztask remove <玩家> <名称>        移除某玩家的任务分配
 *
 * 通用：
 *   /tztask help            显示帮助
 */
public class XTZCommand implements CommandExecutor {

    private final Main plugin;

    public XTZCommand(Main plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        try {
        if (args.length == 0) {
            return openGui(sender);
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "o":
            case "open":
            case "gui":
            case "menu":
                return openGui(sender);
            case "l":
            case "list":
            case "tasks":
                return listTasks(sender);
            case "p":
            case "progress":
            case "info":
                return showProgress(sender, args);
            case "c":
            case "claim":
            case "receive":
                return claimTask(sender, args);
            case "s":
            case "submit":
            case "handin":
                return submitItems(sender);
            case "r":
            case "reload":
                return reload(sender);
            case "rs":
            case "reset":
                return reset(sender, args);
            case "g":
            case "give":
            case "assign":
                return give(sender, args);
            case "rm":
            case "remove":
            case "unassign":
                return remove(sender, args);
            case "h":
            case "help":
            case "?":
                return help(sender);
            default:
                sender.sendMessage(prefix() + "未知命令，输入 /" + label + " help 查看帮助");
                return true;
        }
        } catch (Throwable t) {
            // 命令执行异常：醒目上报，并给操作者友好提示，避免静默失败
            me.freetask.util.ErrorReporter.report("命令-/" + label + " " + String.join(" ", args), t);
            sender.sendMessage(prefix() + "§c执行命令时出错，已记录到后台日志（详见控制台 [XTZ 报错] 与 logs/tztask-errors.log）");
            return true;
        }
    }

    private String prefix() {
        return plugin.getConfigManager().getMessage("prefix", "§8[§cXTZ§8] ");
    }

    private boolean openGui(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(prefix() + "§7该命令只能由玩家执行。");
            return true;
        }
        Player p = (Player) sender;
        // 龙核(DragonCore)可用时优先使用龙核界面，否则回退原生 GUI
        if (plugin.getDragonCoreGui() != null) {
            try {
                plugin.getDragonCoreGui().open(p);
                return true;
            } catch (Throwable t) {
                me.freetask.util.ErrorReporter.report("龙核界面打开", t);
                sender.sendMessage(prefix() + "§c龙核界面打开失败，已回退原生界面");
            }
        }
        // 龙核已安装但当前走原生界面（开关关闭/未启用）：先关掉可能残留的龙核自定义界面，
        // 否则客户端仍显示旧龙核界面，会盖在原生箱子界面之上，表现为“打不开 / 切换无效”。
        if (Bukkit.getPluginManager().getPlugin("DragonCore") != null) {
            try { me.freetask.gui.DragonCoreGui.closeOpen(p); } catch (Throwable ignore) { /* 龙核缺失时忽略 */ }
        }
        plugin.getTaskGui().open(p);
        return true;
    }

    private boolean listTasks(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(prefix() + "§7该命令只能由玩家执行。");
            return true;
        }
        Player p = (Player) sender;
        sender.sendMessage(prefix() + "§7===== 已分配任务 =====");
        boolean any = false;
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            List<TaskData> list = plugin.getTaskManager().getAssigned(p, cycle);
            if (list.isEmpty()) continue;
            sender.sendMessage("§e" + cycleCn(cycle) + "§7:");
            for (TaskData t : list) {
                any = true;
                TaskProgressEntry entry = entryFor(p, t);
                boolean complete = entry != null && plugin.getTaskManager().isComplete(t, entry);
                boolean claimed = entry != null && entry.claimed;
                String status = claimed ? "§a已完成" : (complete ? "§a可领取" : "§e进行中");
                sender.sendMessage("  §b▪ §f" + t.name + " §7[" + status + "§7]");
            }
        }
        if (!any) sender.sendMessage("  §7当前没有已分配的任务");
        return true;
    }

    private boolean showProgress(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(prefix() + "§7该命令只能由玩家执行。");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(prefix() + "§7用法: /tztask progress <任务名>");
            return true;
        }
        Player p = (Player) sender;
        TaskData t = findByName(p, args[1]);
        if (t == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("task_not_found", "§7未找到任务 §e{0}").replace("{0}", args[1]));
            return true;
        }
        TaskProgressEntry entry = entryFor(p, t);
        Map<String, Integer> targets = ProgressHelper.parseTargets(t);
        Map<String, Integer> done = ProgressHelper.parseProgress(t, entry == null ? "" : entry.configuration);
        sender.sendMessage(prefix() + "§f" + t.name + " §7进度:");
        TaskType type = TaskType.from(t.taskType);
        for (Map.Entry<String, Integer> e : targets.entrySet()) {
            String name = e.getKey();
            if (type == TaskType.ITEM_SUBMIT || type == TaskType.BLOCK_BREAK) name = plugin.getConfigManager().materialCn(e.getKey());
            else if (type == TaskType.KILL_ENTITY || type == TaskType.ATTACK_DAMAGE) name = plugin.getConfigManager().entityCn(name);
            else if (type == TaskType.ONLINE_TIME) name = "在线时长";
            sender.sendMessage("  §b▪ §7" + name + " ("
                    + done.getOrDefault(e.getKey(), 0) + "/" + e.getValue() + ")");
        }
        return true;
    }

    private boolean claimTask(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(prefix() + "§7该命令只能由玩家执行。");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(prefix() + "§7用法: /tztask claim <任务名>");
            return true;
        }
        Player p = (Player) sender;
        TaskData t = findByName(p, args[1]);
        if (t == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("task_not_found", "§7未找到任务 §e{0}").replace("{0}", args[1]));
            return true;
        }
        if (!plugin.getTaskManager().claim(p, t)) {
            sender.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_claim_false", "§7任务 §e{0} §7尚未完成或不在可领取状态").replace("{0}", args[1]));
        }
        return true;
    }

    private boolean submitItems(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(prefix() + "§7该命令只能由玩家执行。");
            return true;
        }
        Player p = (Player) sender;
        int n = plugin.getTaskManager().onItemSubmit(p);
        if (n > 0) {
            p.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("item_submit_success", "§7已提交物品，§e{0} §7个任务进度已更新").replace("{0}", String.valueOf(n)));
        } else {
            p.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("item_submit_none", "§7背包中没有可提交的任务物品，或对应任务已完成"));
        }
        return true;
    }

    private boolean reload(CommandSender sender) {
        if (!sender.hasPermission("freetask.admin")) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("admin_only", "§7该命令需要管理员权限 (freetask.admin)"));
            return true;
        }
        plugin.getTaskManager().reload();
        // 重载后重新判断龙核开关，使 dragoncore.enabled 的修改即时生效（无需重启）
        plugin.reevaluateDragonCoreGui();
        sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("reload", "§7配置与任务重载成功"));
        return true;
    }

    private boolean reset(CommandSender sender, String[] args) {
        // 无参数：玩家自己重置「当前周期(默认每日)」任务（自助重置，无需权限）
        if (args.length == 1) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(prefix() + "§7控制台使用: /tztask reset <玩家> [任务名]");
                return true;
            }
            Player p = (Player) sender;
            plugin.getTaskManager().resetAllCycle(p, "DAY");
            p.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_reset_self", "§7已重置你的每日任务"));
            return true;
        }
        // 带参数：管理员重置指定玩家
        if (!sender.hasPermission("freetask.admin")) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("admin_only", "§7该命令需要管理员权限 (freetask.admin)"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("online_false", "§7玩家 §e{0} §7不在线").replace("{0}", args[1]));
            return true;
        }
        if (args.length >= 3) {
            // /tztask reset <玩家> <任务名>：重置指定任务
            boolean ok = plugin.getTaskManager().resetTask(target, args[2]);
            if (ok) sender.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_reset_true", "§7玩家 §e{0} §7的 §e{1} §7已重置")
                    .replace("{0}", target.getName()).replace("{1}", args[2]));
            else sender.sendMessage(prefix() + "§7未找到该玩家的对应任务。");
        } else {
            // /tztask reset <玩家>：重置该玩家全部周期任务
            plugin.getTaskManager().resetAll(target);
            sender.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_reset_all", "§7已重置玩家 §e{0} §7的全部任务")
                    .replace("{0}", target.getName()));
        }
        return true;
    }

    private boolean give(CommandSender sender, String[] args) {
        if (!sender.hasPermission("freetask.admin")) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("admin_only", "§7该命令需要管理员权限 (freetask.admin)"));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(prefix() + "§7用法: /tztask give <玩家> <任务名或ID>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("online_false", "§7玩家 §e{0} §7不在线").replace("{0}", args[1]));
            return true;
        }
        TaskData t = plugin.getTaskManager().getTask(args[2]);
        if (t == null) t = findByName(target, args[2]);
        if (t == null) {
            // 兜底：在所有任务定义中按名称匹配（含尚未分配给该玩家的任务）
            for (TaskData td : plugin.getTaskManager().getAllTasks()) {
                if (td.name != null && td.name.equalsIgnoreCase(args[2])) {
                    t = td;
                    break;
                }
            }
        }
        if (t == null || !t.enable) {
            sender.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_give_false", "§7分配失败：未找到任务 §e{0}").replace("{0}", args[2]));
            return true;
        }
        String cycle = t.cycleType == null ? "DAY" : t.cycleType.toUpperCase();
        me.freetask.data.PlayerData pd = plugin.getPlayerDataManager().load(target);
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
        if (entries.containsKey(t.id)) {
            sender.sendMessage(prefix() + "§7该玩家已拥有此任务。");
            return true;
        }
        entries.put(t.id, new TaskProgressEntry(""));
        plugin.getPlayerDataManager().save(target);
        sender.sendMessage(prefix() + plugin.getConfigManager()
                .getMessage("task_give_true", "§7已为 §e{0} §7分配任务 §e{1}")
                .replace("{0}", target.getName()).replace("{1}", t.name));
        return true;
    }

    private boolean remove(CommandSender sender, String[] args) {
        if (!sender.hasPermission("freetask.admin")) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("admin_only", "§7该命令需要管理员权限 (freetask.admin)"));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(prefix() + "§7用法: /tztask remove <玩家> <任务名>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("online_false", "§7玩家 §e{0} §7不在线").replace("{0}", args[1]));
            return true;
        }
        TaskData t = findByName(target, args[2]);
        if (t == null) {
            sender.sendMessage(prefix() + plugin.getConfigManager().getMessage("task_not_found", "§7未找到任务 §e{0}").replace("{0}", args[2]));
            return true;
        }
        boolean removed = plugin.getTaskManager().removeTask(target, t);
        if (removed) sender.sendMessage(prefix() + "§7已移除玩家 §e" + target.getName() + " §7的任务 §e" + t.name);
        else sender.sendMessage(prefix() + "§7该玩家未分配该任务。");
        return true;
    }

    private boolean help(CommandSender sender) {
        sender.sendMessage(prefix() + "§7===== XTZ 命令帮助（主命令 /tztask 可简写为 /tz）=====");
        sender.sendMessage("  §b/tz §7或 §b/tz o §7打开任务面板");
        sender.sendMessage("  §b/tz l §7查看已分配任务");
        sender.sendMessage("  §b/tz p <名称> §7查看任务进度");
        sender.sendMessage("  §b/tz c <名称> §7领取任务奖励");
        sender.sendMessage("  §b/tz s §7提交背包物品完成物品任务");
        sender.sendMessage("  §b/tz r §7[管理员] 重载配置");
        sender.sendMessage("  §b/tz rs §7重置自己的每日任务");
        sender.sendMessage("  §b/tz rs <玩家> §7[管理员] 重置该玩家全部任务");
        sender.sendMessage("  §b/tz rs <玩家> <名称> §7[管理员] 重置指定任务");
        sender.sendMessage("  §b/tz g <玩家> <名称> §7[管理员] 分配任务");
        sender.sendMessage("  §b/tz rm <玩家> <名称> §7[管理员] 移除任务");
        sender.sendMessage("  §b/tz h §7显示本帮助");
        sender.sendMessage("  §7（完整写法 /tztask <子命令> 同样可用，r=reload l=list p=progress c=claim s=submit rs=reset g=give rm=remove h=help）");
        return true;
    }

    // ===== 辅助 =====

    private TaskData findByName(Player p, String name) {
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            for (TaskData t : plugin.getTaskManager().getAssigned(p, cycle)) {
                if (t.name != null && t.name.equalsIgnoreCase(name)) return t;
            }
        }
        TaskData byId = plugin.getTaskManager().getTask(name);
        if (byId != null) {
            for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
                if (plugin.getTaskManager().getAssigned(p, cycle).contains(byId)) return byId;
            }
        }
        return null;
    }

    private TaskProgressEntry entryFor(Player p, TaskData t) {
        String cycle = t.cycleType == null ? "DAY" : t.cycleType.toUpperCase();
        return plugin.getPlayerDataManager().load(p).getContainer(cycle, CycleKey.of(cycle)).get(t.id);
    }

    private String cycleCn(String c) {
        switch (c.toUpperCase()) {
            case "WEEK":
                return "每周任务";
            case "MONTH":
                return "每月任务";
            default:
                return "每日任务";
        }
    }

}
