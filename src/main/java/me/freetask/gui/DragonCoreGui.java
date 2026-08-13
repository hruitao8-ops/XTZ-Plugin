package me.freetask.gui;

import me.freetask.Main;
import me.freetask.data.TaskData;
import me.freetask.data.TaskProgressEntry;
import me.freetask.data.TaskReward;
import me.freetask.task.TaskType;
import me.freetask.util.CycleKey;
import me.freetask.util.ProgressHelper;

import eos.moe.dragoncore.api.easygui.EasyScreen;
import eos.moe.dragoncore.api.easygui.component.EasyButton;
import eos.moe.dragoncore.api.easygui.component.EasyComponent;
import eos.moe.dragoncore.api.easygui.component.EasyLabel;
import eos.moe.dragoncore.api.easygui.component.listener.ClickListener;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 龙核(DragonCore) 任务界面集成。
 *
 * 当服务器安装了龙核时，任务面板改用龙核的 EasyGUI（编程式 UI）渲染，支持自定义贴图/动画。
 * 按钮点击通过重写 EasyButton.onClick 在服务端直接处理（领取 / 关闭），无需写 yml。
 *
 * 本类仅在龙核存在时由 Main 实例化，因此即便龙核缺失，XTZ 仍可正常加载（软依赖）。
 * 注意：龙核类（eos.moe.dragoncore.*）只在本类的实例方法体中被引用，类加载阶段不会触碰龙核，
 * 从而保证“龙核缺失”时 XTZ 也能正常启动。
 */
public class DragonCoreGui {

    /**
     * 记录每个玩家最近一次打开的龙核界面实例。
     * 用于在 dragoncore.enabled 从 true 切到 false（或龙核被卸载）后，
     * 主动关掉客户端可能残留的龙核自定义界面，避免它盖在原生箱子界面之上。
     */
    private static final Map<UUID, EasyScreen> OPEN_SCREENS = new ConcurrentHashMap<>();

    private final Main plugin;
    private int labelSeq = 0;

    public DragonCoreGui(Main plugin) {
        this.plugin = plugin;
    }

    /** 为玩家打开龙核任务面板 */
    public void open(Player player) {
        String background = plugin.getConfigManager().getDragonCoreBackground();
        // 匿名子类：持有 currentCycle 状态，并重写 build 动态生成界面（支持周期切换刷新）
        EasyScreen screen = new EasyScreen(background, 760, 460) {
            private String currentCycle = "DAY";

            @Override
            public Map<String, Map<String, Object>> build(Player p, Map<String, String> functions) {
                LinkedHashMap<String, Map<String, Object>> map = new LinkedHashMap<>();
                // 关闭界面的客户端方法（龙核内置事件 EasyScreenCloseEvent）
                functions.put("close", String.format("方法.发包('EasyScreenCloseEvent','%s');", getId()));

                // 背景贴图（可空）
                String bg = getUrl();
                if (bg != null && !bg.isEmpty()) {
                    LinkedHashMap<String, Object> bgMap = new LinkedHashMap<>();
                    map.put("background", bgMap);
                    bgMap.put("type", "texture");
                    bgMap.put("x", String.format("(w-%d)/2", getW()));
                    bgMap.put("y", String.format("(h-%d)/2", getH()));
                    bgMap.put("height", getH());
                    bgMap.put("width", getW());
                    bgMap.put("texture", bg);
                }

                // 标题
                putLabel(map, p, 285, 18, 1, "§6§lXTZ 任务面板", false);

                // 周期切换按钮（每日 / 每周 / 每月）
                String[] cycles = {"DAY", "WEEK", "MONTH"};
                int bx = 235;
                for (String cyc : cycles) {
                    final String c = cyc;
                    boolean active = c.equals(currentCycle);
                    EasyButton cb = new EasyButton(bx, 46, 90, 28, "", "", (active ? "§6" : "§7") + cycleCn(c)) {
                        @Override
                        public void onClick(Player pp, ClickListener.Type t) {
                            currentCycle = c;
                            updateGui(pp);
                        }
                    };
                    putComp(map, p, cb, "cycle_" + c);
                    bx += 100;
                }

                // 关闭按钮
                EasyButton close = new EasyButton(615, 46, 90, 28, "", "", "§c关闭") {
                    @Override
                    public void onClick(Player pp, ClickListener.Type t) {
                        closeGui(pp);
                    }
                };
                putComp(map, p, close, "close_btn");

                // 当前周期的任务列表
                List<TaskData> tasks = plugin.getTaskManager().getAssigned(p, currentCycle);
                int y = 86;
                if (tasks.isEmpty()) {
                    putLabel(map, p, 285, y, 1, "§7当前周期暂无已分配的任务", false);
                }
                for (TaskData task : tasks) {
                    TaskProgressEntry entry = entryFor(p, task);
                    boolean complete = plugin.getTaskManager().isComplete(task, entry);
                    boolean claimed = entry != null && entry.claimed;

                    putLabel(map, p, 40, y, 1, (claimed ? "§a§l" : (complete ? "§a§l" : "§e§l")) + task.name, false);
                    putLabel(map, p, 40, y + 20, 1, "§7" + progressText(task, entry), false);
                    putLabel(map, p, 40, y + 40, 1, "§b" + rewardText(task, p), false);

                    final TaskData ft = task;
                    String claimLabel = claimed ? "§a§l已完成"
                            : (complete ? "§a§l领取奖励" : "§8未完成");
                    EasyButton claim = new EasyButton(580, y + 6, 130, 34, "", "", claimLabel) {
                        @Override
                        public void onClick(Player pp, ClickListener.Type t) {
                            if (claimed) {
                                pp.sendMessage(prefix() + "§a该任务已完成");
                                return;
                            }
                            if (plugin.getTaskManager().claim(pp, ft)) {
                                pp.sendMessage(prefix() + "§a已领取 §e" + ft.name + " §a的奖励");
                                updateGui(pp);
                            } else {
                                pp.sendMessage(prefix() + "§7任务尚未完成或已领取");
                            }
                        }
                    };
                    putComp(map, p, claim, "claim_" + task.id);

                    y += 62;
                }
                return map;
            }
        };
        screen.openGui(player);
        OPEN_SCREENS.put(player.getUniqueId(), screen);
    }

    /**
     * 主动关闭该玩家可能残留的龙核界面（切换 dragoncore.enabled=false 或卸载龙核后，
     * 客户端仍可能显示旧的龙核自定义界面）。通过龙核内置 closeGui 触发服务端下发关闭包，
     * 客户端据此收掉自定义界面，避免它盖在原生箱子界面之上导致“看起来打不开”。
     */
    public static void closeOpen(Player player) {
        EasyScreen s = OPEN_SCREENS.remove(player.getUniqueId());
        if (s != null) {
            try { s.closeGui(player); } catch (Throwable ignore) { /* 龙核缺失时忽略 */ }
        }
    }

    // ===== 组件辅助 =====

    private void putLabel(Map<String, Map<String, Object>> map, Player p, int x, int y, int scale, String text, boolean center) {
        EasyLabel lbl = new EasyLabel(x, y, scale, Collections.singletonList(text), "", center);
        putComp(map, p, lbl, "lbl_" + (labelSeq++));
    }

    private void putComp(Map<String, Map<String, Object>> map, Player p, EasyComponent comp, String id) {
        Map<String, Map<String, Object>> built = comp.build(p, new LinkedHashMap<String, String>());
        for (Map.Entry<String, Map<String, Object>> e : built.entrySet()) {
            Map<String, Object> v = e.getValue();
            if (!v.containsKey("position")) v.put("position", "1_background");
            map.put(id + "_" + e.getKey(), v);
        }
    }

    // ===== 文本辅助 =====

    private String cycleCn(String c) {
        if ("WEEK".equals(c)) return "每周任务";
        if ("MONTH".equals(c)) return "每月任务";
        return "每日任务";
    }

    private TaskProgressEntry entryFor(Player p, TaskData t) {
        String cycle = t.cycleType == null ? "DAY" : t.cycleType.toUpperCase();
        return plugin.getPlayerDataManager().load(p).getContainer(cycle, CycleKey.of(cycle)).get(t.id);
    }

    private String prefix() {
        return plugin.getConfigManager().getMessage("gui_prefix", "§8[§c每日任务§8] ");
    }

    private String progressText(TaskData task, TaskProgressEntry entry) {
        Map<String, Integer> targets = ProgressHelper.parseTargets(task);
        Map<String, Integer> done = ProgressHelper.parseProgress(task, entry == null ? "" : entry.configuration);
        TaskType type = TaskType.from(task.taskType);
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Integer> e : targets.entrySet()) {
            String name = e.getKey();
            if (type == TaskType.ITEM_SUBMIT || type == TaskType.BLOCK_BREAK) name = plugin.getConfigManager().materialCn(name);
            else if (type == TaskType.KILL_ENTITY || type == TaskType.KILL_MYTHICMOBS || type == TaskType.ATTACK_DAMAGE)
                name = plugin.getConfigManager().entityCn(name);
            else if (type == TaskType.ONLINE_TIME) name = "在线时长";
            int d = done.getOrDefault(e.getKey(), 0);
            if (!first) sb.append("   ");
            first = false;
            sb.append(name).append(" ").append(d).append("/").append(e.getValue());
        }
        return sb.toString();
    }

    private String rewardText(TaskData task, Player p) {
        TaskReward r = plugin.getRewardManager().resolveReward(p, task);
        StringBuilder sb = new StringBuilder("奖励: ");
        boolean any = false;
        if (r.playerpoints > 0) { sb.append(r.playerpoints).append(" 点券"); any = true; }
        if (r.money > 0) { if (any) sb.append("  /  "); sb.append(r.money).append(" 金币"); any = true; }
        if (r.exp > 0) { if (any) sb.append("  /  "); sb.append((int) r.exp).append(" 经验"); any = true; }
        if (!any) sb.append("—");
        return sb.toString();
    }

}
