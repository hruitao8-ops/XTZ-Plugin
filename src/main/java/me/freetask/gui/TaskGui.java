package me.freetask.gui;

import me.freetask.Main;
import me.freetask.data.TaskData;
import me.freetask.data.TaskProgressEntry;
import me.freetask.manager.TaskManager;
import me.freetask.task.TaskType;
import me.freetask.util.CycleKey;
import me.freetask.util.ItemUtil;
import me.freetask.util.ProgressHelper;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 任务 GUI：依据 gui/task.yml 的布局与材质定义渲染任务面板。
 *
 * 支持：任务展示（目标/奖励/状态）、周期切换（S）、翻页（箭头）、点击领取。
 * 无任何授权或云端相关逻辑。
 */
public class TaskGui {

    private final Main plugin;
    private static final int SIZE = 54;

    /** 库存 -> (槽位 -> 任务ID) 映射，用于点击识别任务 */
    public static final Map<Inventory, Map<Integer, String>> SLOT_TASK = new WeakHashMap<>();

    public TaskGui(Main plugin) {
        this.plugin = plugin;
    }

    /** 周期中文名 */
    private String cycleCn(String cycle) {
        switch (cycle.toUpperCase()) {
            case "WEEK": return "每周任务";
            case "MONTH": return "每月任务";
            default: return "每日任务";
        }
    }

    private String nextCycle(String cycle) {
        switch (cycle.toUpperCase()) {
            case "DAY": return "WEEK";
            case "WEEK": return "MONTH";
            default: return "DAY";
        }
    }

    public void open(Player player, String cycle, int page) {
        TaskManager tm = plugin.getTaskManager();
        List<TaskData> tasks = tm.getAssigned(player, cycle);

        Inventory inv = Bukkit.createInventory(new Holder(cycle, page), SIZE,
                ChatColor.translateAlternateColorCodes('&',
                        plugin.getConfigManager().getGui().getString("title", "§0{cycle_type}")
                                .replace("{cycle_type}", cycleCn(cycle))));

        ConfigurationSection gui = plugin.getConfigManager().getGui();
        ConfigurationSection mats = gui.getConfigurationSection("materials");
        String[] layout = gui.getStringList("layout").toArray(new String[0]);
        int[] pageSlots = findPlusSlots(layout);

        Map<Integer, String> slotTask = new java.util.HashMap<>();
        SLOT_TASK.put(inv, slotTask);

        int perPage = pageSlots.length;
        int maxPage = Math.max(0, (tasks.size() - 1) / Math.max(1, perPage));
        page = Math.max(0, Math.min(page, maxPage));

        // 任务物品
        int start = page * perPage;
        for (int i = 0; i < pageSlots.length && start + i < tasks.size(); i++) {
            TaskData task = tasks.get(start + i);
            inv.setItem(pageSlots[i], buildTaskItem(task, player));
            slotTask.put(pageSlots[i], task.id);
        }

        // 边框 / 周期按钮 / 空白
        for (int row = 0; row < layout.length; row++) {
            String line = layout[row];
            for (int col = 0; col < line.length(); col++) {
                char c = line.charAt(col);
                int slot = row * 9 + col;
                if (c == ' ' || c == '+') continue;
                if (c == '#') {
                    inv.setItem(slot, buildMaterialItem(mats, "#"));
                } else if (c == 'S') {
                    ItemStack s = buildMaterialItem(mats, "S");
                    if (s != null) inv.setItem(slot, s);
                } else {
                    ItemStack m = buildMaterialItem(mats, String.valueOf(c));
                    inv.setItem(slot, m != null ? m : buildMaterialItem(mats, "#"));
                }
            }
        }

        // 翻页箭头（取自 button.pageUp / pageDown 的数值槽位）
        ConfigurationSection btn = gui.getConfigurationSection("button");
        if (btn != null) {
            int up = btn.getInt("pageUp", -1);
            int down = btn.getInt("pageDown", -1);
            int resetSlot = btn.getInt("reset", -1);
            if (up >= 0 && up < SIZE) inv.setItem(up, buildMaterialItem(mats, "pageUp"));
            if (down >= 0 && down < SIZE) inv.setItem(down, buildMaterialItem(mats, "pageDown"));
            if (resetSlot >= 0 && resetSlot < SIZE) inv.setItem(resetSlot, buildMaterialItem(mats, "reset"));
        }

        player.openInventory(inv);
    }

    public void open(Player player) {
        open(player, "DAY", 0);
    }

    /**
     * 打开单个任务的详情面板（任务列表左键触发）。
     * 展示完整目标 / 奖励 / 状态，以及可选的「任务介绍」(task.description)。
     * 提供「返回」按钮回到列表；物品提交类任务额外提供「提交物品」按钮。
     */
    public void openDetail(Player player, TaskData task, String returnCycle, int returnPage) {
        Inventory inv = Bukkit.createInventory(new DetailHolder(task.id, returnCycle, returnPage), SIZE,
                ChatColor.translateAlternateColorCodes('&', "§0任务详情"));
        inv.setItem(13, buildDetailItem(task, player));

        // 返回按钮（槽 49）
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        if (bm != null) {
            bm.setDisplayName(ChatColor.translateAlternateColorCodes('&', "§f返回任务列表"));
            bm.setLore(Arrays.asList(ChatColor.translateAlternateColorCodes('&', "§7点击返回上一页任务面板")));
            back.setItemMeta(bm);
        }
        inv.setItem(49, back);

        // 物品提交类任务：详情内提供提交按钮（槽 51）
        if ("ITEM_SUBMIT".equalsIgnoreCase(task.taskType)) {
            ItemStack submit = new ItemStack(Material.CHEST);
            ItemMeta sm = submit.getItemMeta();
            if (sm != null) {
                sm.setDisplayName(ChatColor.translateAlternateColorCodes('&', "§a提交任务物品"));
                sm.setLore(Arrays.asList(ChatColor.translateAlternateColorCodes('&', "§7左键点击提交背包内对应物品")));
                submit.setItemMeta(sm);
            }
            inv.setItem(51, submit);
        }
        player.openInventory(inv);
    }

    /** 详情面板中央的任务物品（含完整 lore） */
    private ItemStack buildDetailItem(TaskData task, Player player) {
        Material icon = Material.matchMaterial(task.icon != null ? task.icon : "");
        if (icon == null) icon = Material.BOOK;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        TaskManager tm = plugin.getTaskManager();
        me.freetask.data.PlayerData pd = plugin.getPlayerDataManager().load(player);
        String cycle = task.cycleType == null ? "DAY" : task.cycleType.toUpperCase();
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
        TaskProgressEntry entry = entries.get(task.id);
        boolean complete = entry != null && tm.isComplete(task, entry);
        boolean claimed = entry != null && entry.claimed;
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                    "§f" + (task.name != null ? task.name : "未命名任务")));
            meta.setLore(buildDetailLore(task, player, entry, complete, claimed));
            item.setItemMeta(meta);
        }
        return item;
    }

    /** 详情面板 lore：目标 + 奖励 + 状态 + 可选任务介绍 */
    private List<String> buildDetailLore(TaskData task, Player player, TaskProgressEntry entry, boolean complete, boolean claimed) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("§8- §3任务目标");
        lore.addAll(buildTargetLines(task, entry));
        lore.add("");
        lore.add("§8- §3任务奖励");
        lore.addAll(buildRewardLines(task, player));
        lore.add("");
        lore.add("§b▪ §7状态: " + (claimed ? "§a已完成" : (complete ? "§a可领取" : "§e进行中")));
        if (task.description != null && !task.description.trim().isEmpty()) {
            lore.add("");
            lore.add("§8- §3任务介绍");
            for (String line : task.description.split("\n")) {
                lore.add("§7" + line);
            }
        }
        return lore;
    }

    /** 详情面板持有者：记录返回列表所需的周期与页码 */
    public static class DetailHolder implements InventoryHolder {
        public final String taskId;
        public final String returnCycle;
        public final int returnPage;

        public DetailHolder(String taskId, String returnCycle, int returnPage) {
            this.taskId = taskId;
            this.returnCycle = returnCycle;
            this.returnPage = returnPage;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private int[] findPlusSlots(String[] layout) {
        List<Integer> slots = new ArrayList<>();
        for (int row = 0; row < layout.length; row++) {
            String line = layout[row];
            for (int col = 0; col < line.length(); col++) {
                if (line.charAt(col) == '+') slots.add(row * 9 + col);
            }
        }
        return slots.stream().mapToInt(Integer::intValue).toArray();
    }

    private ItemStack buildMaterialItem(ConfigurationSection mats, String key) {
        if (mats == null) return null;
        ConfigurationSection sec = mats.getConfigurationSection(key);
        if (sec == null) return null;
        Material mat = Material.matchMaterial(sec.getString("material", "STONE"));
        if (mat == null) mat = Material.STONE;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (sec.contains("name")) {
                meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', sec.getString("name")));
            }
            if (sec.contains("lore")) {
                List<String> lore = new ArrayList<>();
                for (String l : sec.getStringList("lore")) {
                    lore.add(ChatColor.translateAlternateColorCodes('&', l));
                }
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildTaskItem(TaskData task, Player player) {
        // 图标：优先任务 json 的 icon；未配置/无效则回退到 gui 配置 materials.task.material（默认 BOOK）
        Material icon = Material.matchMaterial(task.icon != null ? task.icon : "");
        if (icon == null) {
            ConfigurationSection taskSec0 = plugin.getConfigManager().getGuiSection("materials.task");
            String defMat = taskSec0 != null ? taskSec0.getString("material", "BOOK") : "BOOK";
            icon = Material.matchMaterial(defMat);
        }
        if (icon == null) icon = Material.BOOK;
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();

        TaskManager tm = plugin.getTaskManager();
        me.freetask.data.PlayerData pd = plugin.getPlayerDataManager().load(player);
        String cycle = task.cycleType == null ? "DAY" : task.cycleType.toUpperCase();
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
        TaskProgressEntry entry = entries.get(task.id);
        boolean complete = entry != null && tm.isComplete(task, entry);
        boolean claimed = entry != null && entry.claimed;

        // 取 gui 配置 materials.task 节（图标默认值 / 显示名 / lore 模板）
        ConfigurationSection mats = plugin.getConfigManager().getGui().getConfigurationSection("materials");
        ConfigurationSection taskSec = mats != null ? mats.getConfigurationSection("task") : null;

        // 显示名模板（默认 §f{task_name}）
        String nameTpl = (taskSec != null && taskSec.contains("name")) ? taskSec.getString("name") : "§f{task_name}";
        String name = ChatColor.translateAlternateColorCodes('&',
                nameTpl.replace("{task_name}", task.name != null ? task.name : "未命名任务"));

        // lore：优先用 gui 配置 materials.task.lore 模板；缺失则回退内置默认
        List<String> lore;
        if (taskSec != null && taskSec.contains("lore")) {
            lore = expandTaskLore(taskSec.getStringList("lore"), task, player, entry, complete, claimed);
        } else {
            lore = buildDefaultLore(task, player, entry, complete, claimed);
        }

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 依据 gui/task.yml 的 materials.task.lore 模板渲染任务物品描述。
     * 占位符说明：
     *   {task_name}  {task_status}       —— 内联替换（状态带颜色：可领取=绿 / 进行中=黄）
     *   {task_target}{task_reward}{task_info} —— 若独占一行则展开为多行（子项自带前缀）；
     *                                         若嵌在文字中则合并为一行。
     */
    private List<String> expandTaskLore(List<String> template, TaskData task, Player player,
                                        TaskProgressEntry entry, boolean complete, boolean claimed) {
        List<String> result = new ArrayList<>();
        List<String> targetLines = buildTargetLines(task, entry);
        List<String> rewardLines = buildRewardLines(task, player);
        List<String> infoLines = java.util.Arrays.asList(
                "§8➥ §f左键 §3任务详情", "§8➥ §f右键 §3领取奖励");
        String statusText = claimed ? "§a已完成" : (complete ? "§a可领取" : "§e进行中");
        for (String line : template) {
            String trimmed = line.trim();
            if (trimmed.equals("{task_target}")) {
                result.addAll(targetLines);
            } else if (trimmed.equals("{task_reward}")) {
                result.addAll(rewardLines);
            } else if (trimmed.equals("{task_info}")) {
                result.addAll(infoLines);
            } else {
                String replaced = line
                        .replace("{task_name}", task.name != null ? task.name : "未命名任务")
                        .replace("{task_status}", statusText)
                        .replace("{task_target}", join(targetLines, "  "))
                        .replace("{task_reward}", join(rewardLines, "  "))
                        .replace("{task_info}", join(infoLines, "  "));
                result.add(ChatColor.translateAlternateColorCodes('&', replaced));
            }
        }
        return result;
    }

    /** 内置默认 lore（gui 未配置 materials.task.lore 时回退，保持旧行为） */
    private List<String> buildDefaultLore(TaskData task, Player player, TaskProgressEntry entry, boolean complete, boolean claimed) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("§8- §3任务目标");
        lore.addAll(buildTargetLines(task, entry));
        lore.add("");
        lore.add("§8- §3任务奖励");
        lore.addAll(buildRewardLines(task, player));
        lore.add("");
        lore.add("§b▪ §7状态: " + (claimed ? "§a已完成" : (complete ? "§a可领取" : "§e进行中")));
        lore.add("");
        lore.add("§8➥ §f左键 §3任务详情");
        lore.add("§8➥ §f右键 §3领取奖励");
        return lore;
    }

    /** 用分隔符拼接多行（用于内联占位符合并成一行） */
    private String join(List<String> lines, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private List<String> buildTargetLines(TaskData task, TaskProgressEntry entry) {
        List<String> lines = new ArrayList<>();
        Map<String, Integer> targets = ProgressHelper.parseTargets(task);
        Map<String, Integer> done = ProgressHelper.parseProgress(task, entry == null ? "" : entry.configuration);
        TaskType type = TaskType.from(task.taskType);
        for (Map.Entry<String, Integer> e : targets.entrySet()) {
            int d = done.getOrDefault(e.getKey(), 0);
            String name = e.getKey();
            if (type == TaskType.ITEM_SUBMIT || type == TaskType.BLOCK_BREAK) {
                name = prettyMaterial(e.getKey());
            } else if (type == TaskType.KILL_ENTITY || type == TaskType.ATTACK_DAMAGE) {
                name = plugin.getConfigManager().entityCn(e.getKey());
            } else if (type == TaskType.ONLINE_TIME) {
                name = "在线时长";
            }
            lines.add("§b▪ §7" + name + " (" + d + "/" + e.getValue() + ")");
        }
        if (targets.isEmpty()) lines.add("§b▪ §7未配置");
        return lines;
    }

    private List<String> buildRewardLines(TaskData task, Player player) {
        List<String> lines = new ArrayList<>();
        me.freetask.data.TaskReward r = plugin.getRewardManager().resolveReward(player, task);
        if (r.itemStacks != null) {
            for (String enc : r.itemStacks) {
                ItemStack it = ItemUtil.decode(enc);
                if (it != null) {
                    lines.add("§b▪ §7" + it.getType().name() + " × " + it.getAmount());
                }
            }
        }
        if (r.money > 0) lines.add("§b▪ §7金币 × " + r.money);
        if (r.playerpoints > 0) lines.add("§b▪ §7点券 × " + r.playerpoints);
        if (r.exp > 0) lines.add("§b▪ §7经验 × " + r.exp);
        if (r.commands != null && !r.commands.isEmpty()) lines.add("§b▪ §7命令奖励 × " + r.commands.size());
        if (lines.isEmpty()) lines.add("§b▪ §7无");
        return lines;
    }

    /** 将材质名转为可读名称（优先中文映射，如 DIAMOND -> 钻石），用于物品提交类任务展示 */
    private String prettyMaterial(String key) {
        String cn = plugin.getConfigManager().materialCn(key.toUpperCase());
        if (!cn.equalsIgnoreCase(key)) return cn;
        Material m = Material.matchMaterial(key.toUpperCase());
        if (m == null) return key;
        String n = m.name().toLowerCase().replace('_', ' ');
        StringBuilder sb = new StringBuilder();
        for (String part : n.split(" ")) {
            if (!part.isEmpty()) sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    /** 库存持有者，记录当前周期与页码 */
    public static class Holder implements InventoryHolder {
        public final String cycle;
        public final int page;

        public Holder(String cycle, int page) {
            this.cycle = cycle;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }

        public String nextCycle() {
            switch (cycle.toUpperCase()) {
                case "DAY": return "WEEK";
                case "WEEK": return "MONTH";
                default: return "DAY";
            }
        }
    }
}
