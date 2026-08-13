package me.freetask.manager;

import me.freetask.Main;
import me.freetask.data.PlayerData;
import me.freetask.data.TaskData;
import me.freetask.data.TaskProgressEntry;
import me.freetask.data.TaskReward;
import me.freetask.task.TaskType;
import me.freetask.util.CycleKey;
import me.freetask.util.ProgressHelper;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 任务管理器：加载任务定义、为玩家分配任务、统计进度、判定完成并触发奖励。
 *
 * 任务定义目录：plugins/FreeTask/data/task/&lt;UUID&gt;.json
 */
public class TaskManager {

    private final Main plugin;
    private final Map<String, TaskData> tasks = new ConcurrentHashMap<>();
    private File taskDir;
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    /** 上次检测到的本地日期（yyyyMMdd），用于每日0点翻篇判断 */
    private String lastDayKey = null;

    public TaskManager(Main plugin) {
        this.plugin = plugin;
    }

    public void init() {
        taskDir = new File(plugin.getDataFolder(), "data/task");
        taskDir.mkdirs();
        ensureExampleTasks();
        loadTasks();
        lastDayKey = CycleKey.of("DAY");
    }

    /**
     * 首次运行且 data/task 为空时，从 jar 内 example-tasks 拷贝示例任务，
     * 便于开箱即用（尤其是演示 ITEM_SUBMIT 模块）。若已有任务则跳过，避免覆盖用户数据。
     */
    private void ensureExampleTasks() {
        File[] existing = taskDir.listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                String lower = name.toLowerCase();
                return lower.endsWith(".yml") || lower.endsWith(".yaml")
                        || lower.endsWith(".jsonc") || lower.endsWith(".json");
            }
        });
        if (existing != null && existing.length > 0) return;
        String[] examples = {"online-demo.yml", "kill-zombie-demo.yml",
                "item-submit-demo.yml", "kill-guardianboss-demo.yml", "task-template.yml"};
        for (String name : examples) {
            try (java.io.InputStream in = plugin.getResource("example-tasks/" + name)) {
                if (in == null) continue;
                java.nio.file.Files.copy(in,
                        new java.io.File(taskDir, name).toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.io.IOException ignored) {
                // 示例任务仅为便利，单文件失败不影响主流程
            }
        }
    }

    public void loadTasks() {
        tasks.clear();
        if (!taskDir.exists()) return;
        Gson gson = new GsonBuilder().create();
        File[] files = taskDir.listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                String lower = name.toLowerCase();
                return lower.endsWith(".yml") || lower.endsWith(".yaml")
                        || lower.endsWith(".jsonc") || lower.endsWith(".json");
            }
        });
        if (files == null) return;
        for (File f : files) {
            try {
                String lower = f.getName().toLowerCase();
                TaskData t;
                if (lower.endsWith(".yml") || lower.endsWith(".yaml")) {
                    // 优先按 YAML 解析（天然支持 # 注释，字段顺序无关）
                    YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
                    t = parseTaskFromYaml(y);
                } else {
                    // 兼容旧版 .json / .jsonc（.jsonc 支持行注释，加载前先剥离 // 行）
                    String raw = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                    String stripped = stripJsonComments(raw);
                    t = gson.fromJson(stripped, TaskData.class);
                }
                if (t != null && t.id != null) {
                    tasks.put(t.id, t);
                }
            } catch (IOException | com.google.gson.JsonSyntaxException e) {
                plugin.getLogger().warning("读取任务失败: " + f.getName() + " -> " + e.getMessage());
            }
        }
        plugin.getLogger().info("已加载 " + tasks.size() + " 个任务定义");
    }

    /**
     * 从 YAML 配置节解析任务定义（用于 data/task/*.yml）。
     * 字段与 TaskData 一一对应，yaml 原生 # 注释，可读性优于 json。
     */
    private TaskData parseTaskFromYaml(ConfigurationSection sec) {
        if (sec == null) return null;
        TaskData t = new TaskData();
        t.id = sec.getString("id");
        if (t.id == null || t.id.trim().isEmpty()) {
            plugin.getLogger().warning("任务定义缺少 id，已跳过");
            return null;
        }
        t.name = sec.getString("name", t.id);
        t.cycleType = sec.getString("cycleType", "DAY");
        t.taskType = sec.getString("taskType", "KILL_ENTITY");
        t.icon = sec.getString("icon", "");
        t.weight = sec.getInt("weight", 100);
        t.permission = sec.getString("permission", "");
        t.enable = sec.getBoolean("enable", true);
        t.description = sec.getString("description", "");
        t.createTime = sec.getLong("createTime", 0);
        ConfigurationSection cfg = sec.getConfigurationSection("config");
        if (cfg != null) {
            t.config = new TaskData.TaskConfig();
            t.config.configuration = cfg.getString("configuration", "");
        }
        ConfigurationSection rewardSec = sec.getConfigurationSection("taskReward");
        if (rewardSec != null) t.taskReward = parseReward(rewardSec);
        ConfigurationSection prSec = sec.getConfigurationSection("permissionRewards");
        if (prSec != null) {
            collectPermissionRewards(prSec, "", t.permissionRewards);
        }
        return t;
    }

    /**
     * 递归收集权限组奖励。
     * Bukkit Configuration 默认把 "." 当路径分隔符，配置里写 "tz.vip" 会被拆成
     * "tz" -> "vip" 两级嵌套；这里递归下钻到真正含奖励字段的节，并把完整路径
     * 还原为权限组 key（如 tz.vip），避免奖励被解析成空对象导致显示"无"。
     */
    private void collectPermissionRewards(ConfigurationSection sec, String prefix,
                                          Map<String, TaskReward> out) {
        if (sec == null) return;
        for (String raw : sec.getKeys(false)) {
            ConfigurationSection child = sec.getConfigurationSection(raw);
            if (child == null) continue;
            String key = prefix.isEmpty() ? raw : (prefix + "." + raw);
            // 含任一奖励字段即视为奖励节；否则是被点号拆出的中间节点，继续下钻
            if (child.contains("playerpoints") || child.contains("money")
                    || child.contains("itemStacks") || child.contains("commands")
                    || child.contains("exp")) {
                out.put(key, parseReward(child));
            } else {
                collectPermissionRewards(child, key, out);
            }
        }
    }

    /** 从 YAML 配置节解析奖励对象（taskReward / permissionRewards.* 共用） */
    private TaskReward parseReward(ConfigurationSection sec) {
        TaskReward r = new TaskReward();
        if (sec == null) return r;
        r.itemStacks = sec.getStringList("itemStacks");
        r.commands = sec.getStringList("commands");
        r.money = sec.getDouble("money", 0);
        r.playerpoints = sec.getInt("playerpoints", 0);
        r.exp = sec.getDouble("exp", 0);
        r.auto = sec.getBoolean("auto", false);
        return r;
    }

    /** 去除 JSON 行注释：仅跳过以 // 开头的整行（不破坏字符串内内容），便于任务文件用 .jsonc 写注释 */
    private static String stripJsonComments(String src) {
        StringBuilder sb = new StringBuilder();
        for (String line : src.split("\n", -1)) {
            if (line.trim().startsWith("//")) continue;
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    public void reload() {
        loadTasks();
        plugin.getConfigManager().load();
        // 重载后，把新增任务补充分配给在线玩家（保留已有进度），并立即落盘
        refreshAssignmentsOnReload();
    }

    /** 重载后为在线玩家补充分配新增任务，并立即落盘 */
    public void refreshAssignmentsOnReload() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            assignFor(p, "DAY");
            assignFor(p, "WEEK");
            assignFor(p, "MONTH");
        }
        flushDirty();
    }

    /**
     * 每日0点自动翻篇：检测本地日期是否跨天，跨天时为在线玩家重新分配每日任务。
     * 旧日期的任务进度会被 pruneStaleDaily 一并清理（玩家跨0点无需重进服即可拿到新一天任务）。
     * 由 Main 的定时任务（每 60 秒）周期调用。
     */
    public void checkDailyRollover() {
        String today = CycleKey.of("DAY");
        if (today.equals(lastDayKey)) return;
        lastDayKey = today;
        for (Player p : Bukkit.getOnlinePlayers()) {
            assignFor(p, "DAY");
        }
        flushDirty();
        plugin.getLogger().info("每日任务已自动刷新（" + today + "）");
    }

    /** 删除该玩家 dailyTaskData 中除 todayKey 以外的所有旧日期容器，避免每日数据无限增长 */
    private void pruneStaleDaily(Player player, String todayKey) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        boolean changed = false;
        java.util.Iterator<String> it = pd.dailyTaskData.keySet().iterator();
        while (it.hasNext()) {
            if (!it.next().equals(todayKey)) { it.remove(); changed = true; }
        }
        // 同步清理已分配历史中的旧日 key，确保新一天能重新分配（且不会把旧日已领任务带过来）。
        // 仅清理 8 位日格式(yyyyMMdd)且非今日的 key，避免误删周/月历史（周/月为 6 位格式）。
        java.util.Iterator<String> hit = pd.assignedHistory.keySet().iterator();
        while (hit.hasNext()) {
            String hk = hit.next();
            if (hk.length() == 8 && !hk.equals(todayKey)) { hit.remove(); changed = true; }
        }
        if (changed) dirty.add(player.getUniqueId());
    }

    public Collection<TaskData> getAllTasks() {
        return tasks.values();
    }

    public TaskData getTask(String id) {
        return tasks.get(id);
    }

    /** 取玩家在某周期下已分配的任务 */
    public List<TaskData> getAssigned(Player player, String cycleType) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        String key = CycleKey.of(cycleType);
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycleType, key);
        List<TaskData> result = new ArrayList<>();
        for (String taskId : entries.keySet()) {
            TaskData t = tasks.get(taskId);
            if (t != null) result.add(t);
        }
        return result;
    }

    /** 玩家进入游戏时为各周期分配任务（若尚未分配） */
    public void assignAll(Player player) {
        assignFor(player, "DAY");
        assignFor(player, "WEEK");
        assignFor(player, "MONTH");
    }

    private void assignFor(Player player, String cycleType) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        String key = CycleKey.of(cycleType);
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycleType, key);
        // 本周期曾分配过的任务 ID 集合：用于避免“已领(被移除)的任务”在同周期内被重复补回
        java.util.LinkedHashSet<String> history = pd.assignedHistory.get(key);
        if (history == null) {
            history = new java.util.LinkedHashSet<>();
            pd.assignedHistory.put(key, history);
        }
        boolean hadExisting = !entries.isEmpty();

        if (!hadExisting) {
            // 首次分配：按 random-task.amount 随机抽取若干任务
            int amount = plugin.getConfigManager().getConfig()
                    .getInt("random-task.amount." + cycleType.toLowerCase(), 0);
            if (amount <= 0) return;

            String priority = plugin.getConfigManager().getConfig()
                    .getString("random-task.priority", "normal");

            List<TaskData> pool = buildPool(player, cycleType);
            if (pool.isEmpty()) return;

            // 权限优先：先把有权限要求的排前面
            if ("permission".equalsIgnoreCase(priority)) {
                pool.sort(new java.util.Comparator<TaskData>() {
                    @Override
                    public int compare(TaskData a, TaskData b) {
                        return Boolean.compare(
                                a.permission == null || a.permission.isEmpty(),
                                b.permission == null || b.permission.isEmpty());
                    }
                });
            }

            // 按权重随机抽取（不重复）
            List<TaskData> chosen = weightedPick(pool, amount);
            for (TaskData t : chosen) {
                entries.put(t.id, new TaskProgressEntry(""));
                history.add(t.id);
            }
            dirty.add(player.getUniqueId());
        }

        // 已有分配：只补“本周期从未分配过”的新任务（如 /tz reload 后新增的全局任务）。
        // 已领(已从 entries 移除，但仍留在 history)的任务不会补回——修复“重启后已完成任务又出现”。
        if (hadExisting) {
            List<TaskData> pool = buildPool(player, cycleType);
            boolean changed = false;
            for (TaskData t : pool) {
                if (!entries.containsKey(t.id) && !history.contains(t.id)) {
                    entries.put(t.id, new TaskProgressEntry(""));
                    history.add(t.id);
                    changed = true;
                }
            }
            if (changed) dirty.add(player.getUniqueId());
        }

        // 清理非今日的旧日容器，避免每日数据无限增长（仅 DAY 周期需要）
        if ("DAY".equalsIgnoreCase(cycleType)) {
            pruneStaleDaily(player, key);
        }
    }

    /** 构建某玩家在某周期下可领的任务池（按启用/周期/权限过滤） */
    private List<TaskData> buildPool(Player player, String cycleType) {
        List<TaskData> pool = new ArrayList<>();
        for (TaskData t : tasks.values()) {
            if (!t.enable) continue;
            if (!cycleType.equalsIgnoreCase(t.cycleType)) continue;
            // 权限过滤：空权限人人可领；有权限要求则需拥有该权限
            if (t.permission != null && !t.permission.isEmpty()
                    && !player.hasPermission(t.permission)
                    && !player.hasPermission(t.permission + ".*")
                    && !player.hasPermission("freetask.task." + t.permission)) {
                continue;
            }
            pool.add(t);
        }
        return pool;
    }

    private List<TaskData> weightedPick(List<TaskData> pool, int count) {
        List<TaskData> copy = new ArrayList<>(pool);
        List<TaskData> result = new ArrayList<>();
        count = Math.min(count, copy.size());
        Random r = new Random();
        for (int i = 0; i < count; i++) {
            int total = 0;
            for (TaskData t : copy) total += Math.max(1, t.weight);
            int pick = r.nextInt(total);
            int acc = 0;
            TaskData selected = copy.get(copy.size() - 1);
            for (TaskData t : copy) {
                acc += Math.max(1, t.weight);
                if (pick < acc) {
                    selected = t;
                    break;
                }
            }
            result.add(selected);
            copy.remove(selected);
        }
        return result;
    }

    // ====== 事件进度处理 ======

    /** 击杀实体（含 MythicMobs） */
    public void onKill(Player player, String entityEnglish, String mythicName) {
        handle(player, TaskType.KILL_ENTITY, normalizeEntity(entityEnglish), 1);
        if (mythicName != null && !mythicName.isEmpty()) {
            handle(player, TaskType.KILL_MYTHICMOBS, mythicName, 1);
        }
    }

    public void onBlockBreak(Player player, String materialName, int amount) {
        handle(player, TaskType.BLOCK_BREAK, materialName.toUpperCase(), amount);
    }

    public void onDamage(Player player, String entityEnglish, double damage) {
        handle(player, TaskType.ATTACK_DAMAGE, normalizeEntity(entityEnglish), (int) Math.round(damage));
    }

    /**
     * 物品提交任务（ITEM_SUBMIT）：扫描玩家背包，按目标材质消耗物品并累加进度。
     * 与击杀/挖掘等"被动统计"不同，提交需要主动触发（命令 /tztask submit 或 GUI 左键），
     * 因此单独实现，避免无谓地消耗玩家物品。
     *
     * @return 被成功更新进度的任务数量（用于反馈）
     */
    public int onItemSubmit(Player player) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        int updatedTasks = 0;
        boolean changed = false;
        java.util.List<TaskData> candidates = new java.util.ArrayList<>();
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            String key = CycleKey.of(cycle);
            Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, key);
            for (Map.Entry<String, TaskProgressEntry> en : entries.entrySet()) {
                TaskData task = tasks.get(en.getKey());
                if (task == null || !"ITEM_SUBMIT".equalsIgnoreCase(task.taskType)) continue;
                Map<String, Integer> targets = ProgressHelper.parseTargets(task);
                Map<String, Integer> done = ProgressHelper.parseProgress(task, en.getValue().configuration);
                boolean hit = false;
                for (Map.Entry<String, Integer> t : targets.entrySet()) {
                    String rawKey = t.getKey().toUpperCase();
                    Material mat = Material.matchMaterial(rawKey);
                    if (mat == null) {
                        String enKey = plugin.getConfigManager().materialEn(t.getKey()).toUpperCase();
                        mat = Material.matchMaterial(enKey);
                    }
                    if (mat == null) continue;
                    int need = t.getValue();
                    int cur = done.getOrDefault(t.getKey(), 0);
                    int remain = need - cur;
                    if (remain <= 0) continue;
                    int available = countMaterial(player, mat);
                    if (available <= 0) continue;
                    int take = Math.min(remain, available);
                    removeMaterial(player, mat, take);
                    done.put(t.getKey(), cur + take);
                    hit = true;
                }
                if (hit) {
                    en.getValue().configuration = ProgressHelper.buildProgressText(targets, done);
                    updatedTasks++;
                    changed = true;
                    candidates.add(task);
                    if (isProgressNotifyEnabled()) notifyProgress(player, task, en.getValue());
                }
            }
        }
        if (changed) {
            dirty.add(player.getUniqueId());
            plugin.getPlayerDataManager().save(player);
        }
        // 自动领取：提交后打满的物品任务直接发奖
        for (TaskData t : candidates) {
            tryAutoClaim(player, t);
        }
        return updatedTasks;
    }

    /** 统计玩家背包中某材质物品的总数 */
    private int countMaterial(Player player, Material mat) {
        int total = 0;
        for (ItemStack is : player.getInventory().getContents()) {
            if (is != null && is.getType() == mat) total += is.getAmount();
        }
        return total;
    }

    /** 从玩家背包中移除指定数量的某材质物品 */
    private void removeMaterial(Player player, Material mat, int amount) {
        int left = amount;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack is = contents[i];
            if (is != null && is.getType() == mat) {
                int have = is.getAmount();
                if (have <= left) {
                    left -= have;
                    contents[i] = null;
                } else {
                    is.setAmount(have - left);
                    left = 0;
                }
            }
        }
        player.getInventory().setContents(contents);
    }

    /** 通用进度处理：遍历玩家所有周期中匹配类型的已分配任务 */
    private void handle(Player player, TaskType type, String eventKey, int amount) {
        if (eventKey == null) return;
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        boolean changed = false;
        // 记录本事件命中的任务（按 任务+周期 维度，避免重复提示），用于进度提示
        java.util.Map<String, TaskProgressEntry> touched = new java.util.LinkedHashMap<>();
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            String key = CycleKey.of(cycle);
            Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, key);
            for (Map.Entry<String, TaskProgressEntry> en : entries.entrySet()) {
                TaskData task = tasks.get(en.getKey());
                if (task == null || TaskType.from(task.taskType) != type) continue;
                if (applyProgress(task, en.getValue(), type, eventKey, amount)) {
                    changed = true;
                    touched.put(task.id + "@" + cycle, en.getValue());
                }
            }
        }
        if (changed) {
            dirty.add(player.getUniqueId());
            if (isProgressNotifyEnabled()) {
                for (java.util.Map.Entry<String, TaskProgressEntry> e : touched.entrySet()) {
                    // 任务 id 在 touched key 中，这里直接按 entry 重建提示（任务唯一性已保证）
                    notifyProgress(player, taskById(e.getKey()), e.getValue());
                }
            }
            // 自动领取：本事件打满的任务直接发奖（在遍历 entries 之后调用，避免并发修改）
            for (String key : touched.keySet()) {
                tryAutoClaim(player, taskById(key));
            }
        }
    }

    /** 由 touched 的 key（taskId@cycle）反查任务定义 */
    private TaskData taskById(String touchedKey) {
        String id = touchedKey.split("@")[0];
        return tasks.get(id);
    }

    /** 更新进度文本；返回是否发生变化 */
    private boolean applyProgress(TaskData task, TaskProgressEntry entry, TaskType type,
                                  String eventKey, int amount) {
        Map<String, Integer> targets = ProgressHelper.parseTargets(task);
        Map<String, Integer> done = ProgressHelper.parseProgress(task, entry.configuration);
        boolean hit = false;
        for (String targetKey : targets.keySet()) {
            if (matchTarget(type, targetKey, eventKey)) {
                int cur = done.getOrDefault(targetKey, 0);
                int need = targets.get(targetKey);
                int next = Math.min(need, cur + amount);
                if (next != cur) {
                    done.put(targetKey, next);
                    hit = true;
                }
            }
        }
        if (!hit) return false;
        entry.configuration = ProgressHelper.buildProgressText(targets, done);
        return true;
    }

    private boolean matchTarget(TaskType type, String targetKey, String eventKey) {
        switch (type) {
            case KILL_ENTITY:
            case ATTACK_DAMAGE:
                return plugin.getConfigManager().entityEn(targetKey)
                        .equalsIgnoreCase(plugin.getConfigManager().entityEn(eventKey));
            case KILL_MYTHICMOBS:
                return targetKey.equalsIgnoreCase(eventKey);
            case BLOCK_BREAK:
                return targetKey.equalsIgnoreCase(eventKey);
            default:
                return false;
        }
    }

    private String normalizeEntity(String english) {
        return english == null ? "" : english.toUpperCase();
    }

    // ====== 在线时长任务 ======

    /** 根据玩家累计在线时长更新 ONLINE_TIME 任务进度（由定时任务调用） */
    public void updateOnlineTasks(Player player) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        boolean changed = false;
        java.util.List<TaskData> onlineTasks = new java.util.ArrayList<>();
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            String key = CycleKey.of(cycle);
            Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, key);
            for (Map.Entry<String, TaskProgressEntry> en : entries.entrySet()) {
                TaskData task = tasks.get(en.getKey());
                if (task == null || !"ONLINE_TIME".equalsIgnoreCase(task.taskType)) continue;
                long ms = plugin.getPlayerDataManager().getOnlineMillis(pd, cycle)
                        + plugin.getPlayerDataManager().getSessionMillis(player);
                int minutes = (int) (ms / 60000L);
                Map<String, Integer> targets = ProgressHelper.parseTargets(task);
                Map<String, Integer> done = ProgressHelper.parseProgress(task, en.getValue().configuration);
                for (String k : targets.keySet()) {
                    done.put(k, Math.min(targets.get(k), minutes));
                }
                en.getValue().configuration = ProgressHelper.buildProgressText(targets, done);
                changed = true;
                onlineTasks.add(task);
            }
        }
        if (changed) dirty.add(player.getUniqueId());
        // 自动领取：在线时长类任务打满后直接发奖（异步上下文，内部会切回主线程发放）
        for (TaskData t : onlineTasks) {
            tryAutoClaim(player, t);
        }
    }

    // ====== 完成判定 & 奖励 ======

    /** 检查某任务是否完成；若完成且 auto 奖励，则自动领取 */
    public boolean isComplete(TaskData task, TaskProgressEntry entry) {
        return ProgressHelper.isComplete(
                ProgressHelper.parseTargets(task),
                ProgressHelper.parseProgress(task, entry.configuration));
    }

    /** 尝试领取任务奖励（手动调用，沿用 task_reward_true 文案） */
    public boolean claim(Player player, TaskData task) {
        return claim(player, task, false);
    }

    /** 尝试领取任务奖励（手动或自动） */
    public boolean claim(Player player, TaskData task, boolean auto) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        String cycle = task.cycleType == null ? "DAY" : task.cycleType.toUpperCase();
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
        TaskProgressEntry entry = entries.get(task.id);
        if (entry == null) return false;
        if (entry.claimed) return false;            // 已领取则不再重复发放
        if (!isComplete(task, entry)) return false;
        plugin.getRewardManager().give(player, task);
        // 标记已领取：保留条目（不再移除），使 GUI 仍能展示该任务并标注「已完成」；
        // 下次周期(每日/每周/每月翻篇)时旧容器会被自动清理，不会无限堆积。
        entry.claimed = true;
        dirty.add(player.getUniqueId());
        plugin.getPlayerDataManager().save(player);
        String key = auto ? "task_auto_claim" : "task_reward_true";
        String def = auto ? "§a任务 §e{0} §a已自动完成，奖励已发放"
                          : "§7任务 §e{0} §7奖励领取成功";
        player.sendMessage(plugin.getConfigManager().getMessage(key, def).replace("{0}", task.name));
        return true;
    }

    /** 自动领取开关（config.yml: settings.auto-claim-reward，默认开启） */
    private boolean autoClaimEnabled() {
        try {
            return plugin.getConfigManager().getConfig().getBoolean("settings.auto-claim-reward", true);
        } catch (Throwable t) {
            return true;
        }
    }

    /** 玩家某任务当前是否已完成（用于自动领取判定） */
    public boolean isTaskComplete(Player player, TaskData task) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        String cycle = task.cycleType == null ? "DAY" : task.cycleType.toUpperCase();
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
        TaskProgressEntry entry = entries.get(task.id);
        return entry != null && isComplete(task, entry);
    }

    /**
     * 任务进度打满后自动领取奖励：由 handle / onItemSubmit / updateOnlineTasks 在完成判定后调用。
     * 为保证库存操作线程安全，若当前不在主线程则切回主线程执行发放。
     */
    public void tryAutoClaim(Player player, TaskData task) {
        if (!autoClaimEnabled()) return;
        if (!isTaskComplete(player, task)) return;
        if (Bukkit.isPrimaryThread()) {
            claim(player, task, true);
        } else {
            final Player p = player;
            final TaskData t = task;
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    claim(p, t, true);
                }
            });
        }
    }

    /** 重置玩家某任务（/task reset <玩家> <任务名>） */
    public boolean resetTask(Player player, String taskName) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        boolean found = false;
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            String key = CycleKey.of(cycle);
            Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, key);
            for (Map.Entry<String, TaskProgressEntry> en : entries.entrySet()) {
                TaskData t = tasks.get(en.getKey());
                if (t != null && t.name != null && t.name.equalsIgnoreCase(taskName)) {
                    en.getValue().configuration = "";
                    en.getValue().claimed = false;   // 同时清除「已完成」标记
                    found = true;
                }
            }
        }
        if (found) dirty.add(player.getUniqueId());
        return found;
    }

    /** 重置玩家某周期的全部任务进度与「已完成」标记（GUI 重置按钮 / /tztask reset 自用） */
    public void resetAllCycle(Player player, String cycleType) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        String key = CycleKey.of(cycleType);
        Map<String, TaskProgressEntry> entries = pd.getContainer(cycleType, key);
        for (TaskProgressEntry e : entries.values()) {
            e.configuration = "";
            e.claimed = false;
        }
        dirty.add(player.getUniqueId());
        plugin.getPlayerDataManager().save(player);
    }

    /** 重置玩家全部周期任务（/tztask reset <玩家>，管理员） */
    public void resetAll(Player player) {
        resetAllCycle(player, "DAY");
        resetAllCycle(player, "WEEK");
        resetAllCycle(player, "MONTH");
    }

    /** 移除某玩家的任务分配（/tztask remove） */
    public boolean removeTask(Player player, TaskData task) {
        PlayerData pd = plugin.getPlayerDataManager().load(player);
        boolean removed = false;
        for (String cycle : new String[]{"DAY", "WEEK", "MONTH"}) {
            Map<String, TaskProgressEntry> entries = pd.getContainer(cycle, CycleKey.of(cycle));
            if (entries.remove(task.id) != null) removed = true;
        }
        if (removed) {
            dirty.add(player.getUniqueId());
            plugin.getPlayerDataManager().save(player);
        }
        return removed;
    }

    /** 进度提示开关（config.yml: settings.progress-notify，默认开启） */
    private boolean isProgressNotifyEnabled() {
        try {
            return plugin.getConfigManager().getConfig().getBoolean("settings.progress-notify", true);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * 进度变动时，在屏幕中央（action bar）显示一行任务进度。
     * 单目标示例：§a[任务] §f消灭僵尸 §71/20
     * 多目标示例：§a[任务] §f捐赠物资 §7钻石 5/10  铁锭 3/16
     */
    private void notifyProgress(Player player, TaskData task, TaskProgressEntry entry) {
        if (task == null || entry == null) return;
        TaskType type = TaskType.from(task.taskType);
        Map<String, Integer> targets = ProgressHelper.parseTargets(task);
        Map<String, Integer> done = ProgressHelper.parseProgress(task, entry.configuration);

        String progress;
        if (targets.size() <= 1) {
            java.util.Map.Entry<String, Integer> only =
                    targets.isEmpty() ? null : targets.entrySet().iterator().next();
            if (only == null) {
                progress = "0/0";
            } else {
                String disp = targetDisplayName(task, type, only.getKey());
                int d = Math.min(only.getValue(), done.getOrDefault(only.getKey(), 0));
                progress = disp + " " + d + "/" + only.getValue();
            }
        } else {
            StringBuilder sb = new StringBuilder();
            boolean first = true;
            for (java.util.Map.Entry<String, Integer> t : targets.entrySet()) {
                if (!first) sb.append("  ");
                first = false;
                String disp = targetDisplayName(task, type, t.getKey());
                int d = Math.min(t.getValue(), done.getOrDefault(t.getKey(), 0));
                sb.append(disp).append(" ").append(d).append("/").append(t.getValue());
            }
            progress = sb.toString();
        }

        String tmpl = plugin.getConfigManager().getMessage("progress_notify", "§a[任务] §f{name} §7{progress}");
        String msg = tmpl.replace("{name}", task.name == null ? "未命名任务" : task.name)
                         .replace("{progress}", progress);
        sendActionBar(player, msg);
    }

    /** 发送 action bar（屏幕中央一行字）；不支持时回退为聊天消息 */
    private void sendActionBar(Player player, String msg) {
        try {
            net.md_5.bungee.api.chat.BaseComponent[] tc =
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(msg);
            player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, tc);
        } catch (Throwable t) {
            player.sendMessage(msg);
        }
    }

    /** 根据任务类型把目标 key 转成玩家可读中文名 */
    private String targetDisplayName(TaskData task, TaskType type, String key) {
        if (type == TaskType.ITEM_SUBMIT || type == TaskType.BLOCK_BREAK) return prettyMaterial(key);
        if (type == TaskType.KILL_ENTITY || type == TaskType.KILL_MYTHICMOBS || type == TaskType.ATTACK_DAMAGE)
            return plugin.getConfigManager().entityCn(key);
        if (type == TaskType.ONLINE_TIME) return "在线时长";
        return key;
    }

    /** 将材质名转为可读名称（优先中文映射，如 DIAMOND -> 钻石），用于多目标进度展示 */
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

    /** 定时落盘脏数据 */
    public void flushDirty() {
        for (UUID id : dirty) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                plugin.getPlayerDataManager().save(p);
            }
        }
        dirty.clear();
    }
}
