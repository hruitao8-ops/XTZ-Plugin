package me.freetask.scoreboard;

import me.freetask.Main;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * 侧边栏计分板：在玩家界面右侧展示金币、点券等实时信息。
 *
 * 直接读取 Vault（金币）与 PlayerPoints（点券）余额，无需任何额外插件或 PlaceholderAPI。
 * 配置位于 config.yml 的 scoreboard 节点：enabled / title / lines（支持占位符）。
 *
 * 1.12.2 的计分板单行最多 16 个"长度单位"（颜色代码 §x 算 2 个），因此本类借助 Team 的
 * prefix(≤16) + suffix(≤16) 拼出更长的行，entry 名使用纯颜色码（不可见）避免遮挡文字。
 */
public class ScoreboardManager {

    private static final char[] COLOR = {
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    };
    private static final int MAX_UNITS = 16;

    private final Main plugin;
    private boolean enabled;
    private String title;
    private List<String> lines = new ArrayList<>();

    public ScoreboardManager(Main plugin) {
        this.plugin = plugin;
    }

    public void load() {
        org.bukkit.configuration.ConfigurationSection sec =
                plugin.getConfigManager().getConfig().getConfigurationSection("scoreboard");
        if (sec == null) {
            enabled = false;
            title = "§bXTZ";
            lines = defaultLines();
            return;
        }
        enabled = sec.getBoolean("enabled", false);
        title = sec.getString("title", "§bXTZ");
        List<String> l = sec.getStringList("lines");
        lines = (l == null || l.isEmpty()) ? defaultLines() : l;
    }

    /** 默认计分板（未配置 scoreboard 节点时使用，开箱即用） */
    private List<String> defaultLines() {
        return Arrays.asList(
                "§6==== XTZ ====",
                " §f玩家 §7» §e{player}",
                " §f金币 §7» §a{money}",
                " §f点券 §7» §d{points}",
                " §f时间 §7» §7{time}",
                "§6================"
        );
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** 启动每秒刷新任务 */
    public void start() {
        if (!enabled) return;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : new ArrayList<>(Bukkit.getOnlinePlayers())) {
                update(p);
            }
        }, 20L, 20L);
    }

    /** 为单个玩家刷新计分板 */
    public void update(Player player) {
        if (!enabled || player == null) return;
        Scoreboard sb = player.getScoreboard();
        if (sb == null || sb.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            player.setScoreboard(sb);
        }
        Objective obj = sb.getObjective("tzsb");
        if (obj == null) {
            // 1.12.2 真实运行时的 Scoreboard 仅提供单参 registerNewObjective(String)，
            // 但 Maven 缓存的 spigot-api 工件只暴露了双参版本且无 setCriteria。
            // 因此用反射调用单参版本，保证既能编译（缓存 API）又能运行（真实 API）。
            try {
                obj = (Objective) Scoreboard.class.getMethod("registerNewObjective", String.class)
                        .invoke(sb, "tzsb");
            } catch (Throwable t) {
                // 回退到双参 API 构建（兼容某些高版本编译环境）
            try {
                obj = (Objective) Scoreboard.class
                        .getMethod("registerNewObjective", String.class, String.class)
                        .invoke(sb, "tzsb", "dummy");
            } catch (Throwable ignored) {
                // 若连反射都失败（极少见），放弃注册，避免崩溃
                plugin.getLogger().warning("计分板目标创建失败，侧边栏已跳过。");
            }
            }
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            // 为每个行位预建一个 Team + 不可见 entry
            int n = Math.min(lines.size(), 15);
            for (int k = 0; k < n; k++) {
                Team t = sb.registerNewTeam("tzsb_" + k);
                t.addEntry("§" + COLOR[k % 16]);
            }
        }
        obj.setDisplayName(color(title));

        int n = Math.min(lines.size(), 15);
        for (int k = 0; k < n; k++) {
            Team t = sb.getTeam("tzsb_" + k);
            if (t == null) continue;
            String text = color(resolve(player, lines.get(k)));
            String[] parts = splitUnits(text);
            t.setPrefix(parts[0]);
            t.setSuffix(parts[1]);
            obj.getScore("§" + COLOR[k % 16]).setScore(n - k); // 第一行分最高，显示在顶部
        }
    }

    /** 替换占位符 */
    private String resolve(Player p, String line) {
        if (line == null) return "";
        String s = line;
        s = s.replace("{player}", p.getName());
        double money = plugin.getRewardManager().getMoneyBalance(p);
        s = s.replace("{money}", money < 0 ? "未安装" : formatMoney(money));
        int points = plugin.getRewardManager().getPointsBalance(p);
        s = s.replace("{points}", points < 0 ? "未安装" : String.valueOf(points));
        s = s.replace("{date}", new SimpleDateFormat("MM-dd").format(new Date()));
        s = s.replace("{time}", new SimpleDateFormat("HH:mm").format(new Date()));
        // 在线时长变量（支持 PAPI 风格的 %onlinereward_day% / %onlinereward_all%）
        s = s.replace("%onlinereward_day%", String.valueOf(plugin.getPlayerDataManager().getOnlineMinutesDay(p)));
        s = s.replace("%onlinereward_all%", String.valueOf(plugin.getPlayerDataManager().getTotalOnlineMinutes(p)));
        // 同时支持 {} 风格占位符
        s = s.replace("{onlinereward_day}", String.valueOf(plugin.getPlayerDataManager().getOnlineMinutesDay(p)));
        s = s.replace("{onlinereward_all}", String.valueOf(plugin.getPlayerDataManager().getTotalOnlineMinutes(p)));
        return s;
    }

    /** 金币金额格式化（整数不带小数） */
    private String formatMoney(double m) {
        if (m == (long) m) {
            return String.valueOf((long) m);
        }
        return String.format("%.1f", m);
    }

    /** 将 & / § 颜色码统一为 §，并把 & 转义 */
    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    /**
     * 按"长度单位"拆分文本为 prefix(≤16) + suffix(≤16)。
     * 可见字符算 1 单位；颜色代码（§ + 一个字符）算 2 单位。
     */
    private String[] splitUnits(String s) {
        if (s == null) s = "";
        StringBuilder prefix = new StringBuilder();
        StringBuilder suffix = new StringBuilder();
        int units = 0;
        boolean color = false;
        boolean toSuffix = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (color) {
                appendChar(c, prefix, suffix, toSuffix);
                units += 2;
                color = false;
                continue;
            }
            if (c == '§') {
                appendChar(c, prefix, suffix, toSuffix);
                color = true;
                continue;
            }
            appendChar(c, prefix, suffix, toSuffix);
            units += 1;
            if (!toSuffix && units >= MAX_UNITS) {
                toSuffix = true;
            }
        }
        return new String[]{ prefix.toString(), suffix.toString() };
    }

    private void appendChar(char c, StringBuilder prefix, StringBuilder suffix, boolean toSuffix) {
        if (toSuffix) suffix.append(c);
        else prefix.append(c);
    }
}
