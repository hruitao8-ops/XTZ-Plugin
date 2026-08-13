package me.freetask;

import me.freetask.command.XTZCommand;
import me.freetask.gui.DragonCoreGui;
import me.freetask.gui.TaskGui;
import me.freetask.listener.GuiListener;
import me.freetask.listener.TaskListener;
import me.freetask.manager.ConfigManager;
import me.freetask.manager.PlayerDataManager;
import me.freetask.manager.RewardManager;
import me.freetask.manager.TaskManager;
import me.freetask.scoreboard.ScoreboardManager;
import me.freetask.updater.UpdateChecker;
import me.freetask.util.ErrorReporter;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * XTZ —— 免费开源的循环任务插件（日/周/月任务）。
 *
 * 本插件为独立实现，不隶属于任何第三方任务插件，
 * 配置与数据模型为自主设计（config.yml / template.yml / entity-type.yml /
 * message.yml / gui/task.yml，以及 data/task、data/player 的 JSON）。
 * 无任何授权码、云端加载或收费机制，无任何外部闭源依赖。
 */
public class Main extends JavaPlugin {

    private ConfigManager configManager;
    private PlayerDataManager playerDataManager;
    private TaskManager taskManager;
    private RewardManager rewardManager;
    private TaskGui taskGui;
    private ScoreboardManager scoreboardManager;
    private DragonCoreGui dragonCoreGui;
    private UpdateChecker updateChecker;

    @Override
    public void onEnable() {
        // 0. 最先初始化集中式报错上报器，保证后续任何初始化异常都能被醒目记录
        ErrorReporter.init(this);

        // 1. 配置（内部会写出缺失的配置文件到数据目录）
        configManager = new ConfigManager(this);
        configManager.load();

        // 2. 数据与管理器
        playerDataManager = new PlayerDataManager(this);
        playerDataManager.init();
        rewardManager = new RewardManager(this);
        // 延迟 1 秒（20 tick）再检测挂钩状态，确保 Vault / PlayerPoints 已完成 onEnable 注册，
        // 避免插件加载顺序导致的“假阴性”。真正发奖在运行时（玩家击杀等）调用，不受此影响。
        Bukkit.getScheduler().runTaskLater(this, rewardManager::logHookStatus, 20L);
        taskManager = new TaskManager(this);
        taskManager.init();
        taskGui = new TaskGui(this);

        // 龙核(DragonCore)界面：软依赖，存在且开关开启则启用龙核 UI（否则保持原生 GUI）
        initDragonCoreGui();

        // 3. 事件与命令
        Bukkit.getPluginManager().registerEvents(new TaskListener(this), this);
        Bukkit.getPluginManager().registerEvents(new GuiListener(this), this);
        if (getCommand("tztask") != null) {
            getCommand("tztask").setExecutor(new XTZCommand(this));
        }

        // 4. 定时任务
        // 脏数据落盘（每 5 秒）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            try {
                taskManager.flushDirty();
            } catch (Throwable t) {
                ErrorReporter.report("定时任务-脏数据落盘", t);
            }
        }, 100L, 100L);
        // 在线时长任务刷新（每 60 秒）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            try {
                for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
                    taskManager.updateOnlineTasks(p);
                }
            } catch (Throwable t) {
                ErrorReporter.report("定时任务-在线时长刷新", t);
            }
        }, 1200L, 1200L);
        // 每日0点翻篇检测（每 60 秒，主线程）：本地日期跨天时，为在线玩家重新分配每日任务
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            try {
                taskManager.checkDailyRollover();
            } catch (Throwable t) {
                ErrorReporter.report("定时任务-每日翻篇检测", t);
            }
        }, 1200L, 1200L);
        // 自动备份
        scheduleBackup();

        printBanner();

        // 6. 自动更新器（云端更新）：定时检查发布点的新版本，下载到 update/ 待重启生效
        try {
            updateChecker = new UpdateChecker(this);
            updateChecker.start();
        } catch (Throwable t) {
            ErrorReporter.report("启动-自动更新器", t);
        }

        // 5. 侧边栏计分板（金币/点券等实时展示）
        try {
            scoreboardManager = new ScoreboardManager(this);
            scoreboardManager.load();
            scoreboardManager.start();
        } catch (Throwable t) {
            ErrorReporter.report("启动-计分板初始化", t);
        }
    }

    /** 控制台大字横幅 + 启动特性/状态注释清单 */
    private void printBanner() {
        String[] banner = {
                "###############################################################",
                "#                                                             #",
                "#     XXXXXXXX  XX     XX  ZZZZZZZZZZ                         #",
                "#        XX      XX   XX        ZZ                            #",
                "#        XX       XX XX        ZZ                             #",
                "#        XX        XXX        ZZ                              #",
                "#        XX       XX XX      ZZ                               #",
                "#        XX      XX   XX    ZZ                                #",
                "#        XX     XX     XX  ZZZZZZZZZZ                         #",
                "#                                                             #",
                "#            免费开源循环任务插件（日/周/月任务）                #",
                "###############################################################"
        };
        for (String line : banner) {
            getLogger().info(line);
        }
        // 启动后的精简特性/状态注释：让服主一眼掌握本版本能力（无需翻文档）
        getLogger().info("[XTZ] ==========================================");
        getLogger().info("[XTZ] 版本 " + getDescription().getVersion() + "  | 免费开源循环任务(日/周/月)");
        getLogger().info("[XTZ] 命令: /tztask (简写 /tz /task)，子命令支持短别名");
        getLogger().info("[XTZ]   例: /tz r 重载  /tz h 帮助  /tz l 任务列表  /tz rs 重置");
        getLogger().info("[XTZ] 任务文件: plugins/XTZ/data/task/*.yml (YAML，支持注释)");
        getLogger().info("[XTZ] 中文映射: item-type.yml(物品) / entity-type.yml(实体)");
        boolean dc = Bukkit.getPluginManager().getPlugin("DragonCore") != null;
        String dcState = configManager.isDragonCoreEnabled()
                ? (dc ? "开启(已挂载 DragonCore)" : "开启(未检测到 DragonCore,回退原生GUI)")
                : "关闭(使用原生 GUI)";
        getLogger().info("[XTZ] 龙核界面: " + dcState);
        String url = configManager.getConfig().getString("updater.check-url", "");
        getLogger().info("[XTZ] 自动更新: " + (url != null && !url.isEmpty() ? "已启用(check-url 已配置)" : "未配置,不启用"));
        getLogger().info("[XTZ] 权限组奖励: 依赖 Vault / PlayerPoints (挂钩状态见后续日志)");
        getLogger().info("[XTZ] 启动成功");
        getLogger().info("[XTZ] ==========================================");
    }

    @Override
    public void onDisable() {
        // 退服时保存所有在线玩家与脏数据
        for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
            playerDataManager.markQuit(p);
        }
        taskManager.flushDirty();
        getLogger().info("XTZ 已禁用。");
    }

    // ===== 自动备份（依据 config.backup） =====
    private void scheduleBackup() {
        String period = configManager.getConfig().getString("backup.period", "30m");
        int ticks = parsePeriod(period);
        if (ticks <= 0) return;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::doBackup, ticks, ticks);
    }

    private void doBackup() {
        int reserve = configManager.getConfig().getInt("backup.reserve", 100);
        String ts = new java.text.SimpleDateFormat("yyyy-MM-dd-HHmmss").format(new java.util.Date());
        File base = new File(getDataFolder(), "data");
        for (String type : new String[]{"player", "task"}) {
            File src = new File(base, type);
            if (!src.exists()) continue;
            File dst = new File(getDataFolder(), "backup/" + type + "/" + ts);
            try {
                copyDir(src.toPath(), dst.toPath());
            } catch (IOException e) {
                getLogger().warning("备份失败: " + type + " -> " + e.getMessage());
            }
            cleanOldBackups(new File(getDataFolder(), "backup/" + type), reserve);
        }
    }

    private void copyDir(Path src, Path dst) throws IOException {
        try (Stream<Path> stream = Files.walk(src)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                Path rel = src.relativize(path);
                Path target = dst.resolve(rel.toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private void cleanOldBackups(File dir, int reserve) {
        File[] subs = dir.listFiles(File::isDirectory);
        if (subs == null || subs.length <= reserve) return;
        Stream.of(subs)
                .sorted(Comparator.comparing(File::getName))
                .limit(subs.length - reserve)
                .forEach(d -> {
                    try (Stream<Path> s = Files.walk(d.toPath())) {
                        s.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
                    } catch (IOException ignored) {
                    }
                });
    }

    private int parsePeriod(String period) {
        if (period == null || period.isEmpty()) return 0;
        String unit = period.substring(period.length() - 1).toLowerCase();
        try {
            int num = Integer.parseInt(period.substring(0, period.length() - 1));
            int mult;
            switch (unit) {
                case "d": mult = 20 * 60 * 60 * 24; break;
                case "h": mult = 20 * 60 * 60; break;
                case "m": mult = 20 * 60; break;
                case "s": mult = 20; break;
                default: return 0;
            }
            return num * mult;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ===== Getters =====
    public ConfigManager getConfigManager() { return configManager; }
    public PlayerDataManager getPlayerDataManager() { return playerDataManager; }
    public TaskManager getTaskManager() { return taskManager; }
    public RewardManager getRewardManager() { return rewardManager; }
    public TaskGui getTaskGui() { return taskGui; }
    public ScoreboardManager getScoreboardManager() { return scoreboardManager; }
    public DragonCoreGui getDragonCoreGui() { return dragonCoreGui; }

    /**
     * 根据当前配置与龙核插件加载状态，决定任务面板走龙核 UI 还是原生 GUI。
     * 在 onEnable 与 /tz reload 时都会调用，因此改完 dragoncore.enabled 后无需重启服务器。
     */
    public void reevaluateDragonCoreGui() { initDragonCoreGui(); }

    private void initDragonCoreGui() {
        dragonCoreGui = null;
        try {
            Class.forName("eos.moe.dragoncore.api.easygui.EasyScreen");
            if (Bukkit.getPluginManager().getPlugin("DragonCore") != null
                    && configManager.isDragonCoreEnabled()) {
                dragonCoreGui = new DragonCoreGui(this);
                getLogger().info("[XTZ] 已检测到龙核(DragonCore)，任务面板将使用龙核 UI");
            } else if (Bukkit.getPluginManager().getPlugin("DragonCore") != null
                    && !configManager.isDragonCoreEnabled()) {
                getLogger().info("[XTZ] 龙核(DragonCore)已安装，但 dragoncore.enabled=false，任务面板使用原生 GUI");
            } else {
                getLogger().info("[XTZ] 未检测到龙核(DragonCore)，任务面板使用原生 GUI");
            }
        } catch (Throwable t) {
            getLogger().info("[XTZ] 未检测到龙核(DragonCore)，任务面板使用原生 GUI");
        }
    }
}
