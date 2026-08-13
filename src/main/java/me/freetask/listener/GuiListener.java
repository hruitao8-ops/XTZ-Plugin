package me.freetask.listener;

import me.freetask.Main;
import me.freetask.data.TaskData;
import me.freetask.data.TaskProgressEntry;
import me.freetask.gui.TaskGui;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * 任务 GUI 交互：右键领取奖励、左键打开详情、点击箭头翻页。
 * 本版本仅展示每日任务，周期切换按钮保留为装饰/刷新按钮。
 */
public class GuiListener implements Listener {

    private final Main plugin;

    public GuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory inv = e.getInventory();

        // 仅处理任务面板本体的点击；忽略玩家点击自己背包格（否则背包槽位 0~35 与 GUI 任务槽 9~35 重叠，
        // 可能误触发任务详情/领取），也忽略点击界面外（null）。
        if (e.getClickedInventory() == null || e.getClickedInventory() != inv) return;

        // 任务详情面板（任务列表左键打开）
        if (inv.getHolder() instanceof TaskGui.DetailHolder) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player)) return;
            Player p = (Player) e.getWhoClicked();
            TaskGui.DetailHolder dh = (TaskGui.DetailHolder) inv.getHolder();
            int slot = e.getRawSlot();
            if (slot == 49) {
                // 返回任务列表
                plugin.getTaskGui().open(p, dh.returnCycle, dh.returnPage);
                return;
            }
            if (slot == 51) {
                // 物品提交类任务：提交按钮
                TaskData task = plugin.getTaskManager().getTask(dh.taskId);
                if (task != null && "ITEM_SUBMIT".equalsIgnoreCase(task.taskType) && e.isLeftClick()) {
                    int n = plugin.getTaskManager().onItemSubmit(p);
                    if (n > 0) {
                        p.sendMessage(plugin.getConfigManager().getMessage("item_submit_success",
                                "§7已提交物品，§e{0} §7个任务进度已更新").replace("{0}", String.valueOf(n)));
                    } else {
                        p.sendMessage(plugin.getConfigManager().getMessage("item_submit_none",
                                "§7背包中没有可提交的任务物品，或对应任务已完成"));
                    }
                    plugin.getTaskGui().openDetail(p, task, dh.returnCycle, dh.returnPage);
                }
                return;
            }
            return;
        }

        if (!(inv.getHolder() instanceof TaskGui.Holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();

        ItemStack item = e.getCurrentItem();
        if (item == null) return;

        TaskGui.Holder holder = (TaskGui.Holder) inv.getHolder();
        int slot = e.getRawSlot();
        String title = inv.getTitle();

        // 周期按钮（NETHER_STAR）—— 本版本固定每日任务，点击仅刷新当前页面
        if (item.getType().name().equals("NETHER_STAR")
                && e.getRawSlot() < inv.getSize()) {
            plugin.getTaskGui().open(p, holder.cycle, holder.page);
            return;
        }

        // 重置任务按钮（BARRIER，槽位取自 gui/task.yml button.reset）
        int resetSlot = plugin.getConfigManager().getGui().getInt("button.reset", -1);
        if (resetSlot >= 0 && e.getRawSlot() == resetSlot
                && item.getType().name().equals("BARRIER")) {
            plugin.getTaskManager().resetAllCycle(p, holder.cycle);
            p.sendMessage(prefix() + plugin.getConfigManager()
                    .getMessage("task_reset_self", "§7已重置当前周期的全部任务"));
            plugin.getTaskGui().open(p, holder.cycle, holder.page);
            return;
        }

        // 翻页箭头
        Map<Integer, String> slotTask = TaskGui.SLOT_TASK.get(inv);
        if (slotTask != null && slotTask.containsKey(slot)) {
            String taskId = slotTask.get(slot);
            TaskData task = plugin.getTaskManager().getTask(taskId);
            if (task == null) return;
            if (e.isRightClick()) {
                // 领取奖励
                TaskProgressEntry ent = getEntry(p, task);
                if (ent != null && ent.claimed) {
                    p.sendMessage(prefix() + "§a该任务已完成");
                } else if (!plugin.getTaskManager().claim(p, task)) {
                    if (!plugin.getTaskManager().isComplete(task, ent)) {
                        p.sendMessage("§7任务尚未完成，无法领取奖励。");
                    }
                }
            } else {
                // 左键：打开任务详情面板（展示目标/奖励/状态与任务介绍）
                plugin.getTaskGui().openDetail(p, task, holder.cycle, holder.page);
            }
            return;
        }

        // 箭头翻页：依据材质判断（ARROW）
        if (item.getType().name().equals("ARROW")) {
            int perPage = countPlus(holder);
            int maxPage = Math.max(0, (plugin.getTaskManager().getAssigned(p, holder.cycle).size() - 1)
                    / Math.max(1, perPage));
            int newPage = e.getRawSlot() <= 36 ? holder.page - 1 : holder.page + 1;
            newPage = Math.max(0, Math.min(maxPage, newPage));
            if (newPage == holder.page) {
                // 已在边界：给出提示，避免“点了没反应”的错觉
                if (e.getRawSlot() <= 36) p.sendMessage(prefix() + "§7已经是第一页了");
                else p.sendMessage(prefix() + "§7已经是最后一页了");
                return;
            }
            plugin.getTaskGui().open(p, holder.cycle, newPage);
        }
    }

    private int countPlus(TaskGui.Holder holder) {
        return plugin.getConfigManager().getGui().getStringList("layout").stream()
                .mapToInt(l -> (int) l.chars().filter(c -> c == '+').count()).sum();
    }

    private me.freetask.data.TaskProgressEntry getEntry(Player p, TaskData task) {
        me.freetask.data.PlayerData pd = plugin.getPlayerDataManager().load(p);
        String cycle = task.cycleType == null ? "DAY" : task.cycleType.toUpperCase();
        return pd.getContainer(cycle, me.freetask.util.CycleKey.of(cycle)).get(task.id);
    }

    private String prefix() {
        return plugin.getConfigManager().getMessage("gui_prefix", "§8[§c每日任务§8] ");
    }
}
