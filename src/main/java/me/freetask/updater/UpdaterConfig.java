package me.freetask.updater;

import me.freetask.Main;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * 自动更新器配置（读取 config.yml 的 updater.* 段）。
 */
public class UpdaterConfig {

    public boolean enabled;
    public String checkUrl;
    public int checkIntervalMinutes;
    public boolean autoDownload;
    public boolean notifyOpsOnJoin;
    public boolean debug;

    public UpdaterConfig(Main plugin) {
        FileConfiguration cfg = plugin.getConfigManager().getConfig();
        this.enabled = cfg.getBoolean("updater.enabled", true);
        this.checkUrl = cfg.getString("updater.check-url", "");
        if (this.checkUrl == null) this.checkUrl = "";
        this.checkIntervalMinutes = cfg.getInt("updater.check-interval-minutes", 60);
        this.autoDownload = cfg.getBoolean("updater.auto-download", true);
        this.notifyOpsOnJoin = cfg.getBoolean("updater.notify-ops-on-join", true);
        this.debug = cfg.getBoolean("updater.debug", false);
    }
}
