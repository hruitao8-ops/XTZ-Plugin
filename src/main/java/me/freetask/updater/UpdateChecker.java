package me.freetask.updater;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.freetask.Main;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * XTZ 云端自动更新器。
 *
 * 机制：插件启动后定时向 updater.check-url 指向的 version.json 发起请求，
 * 比对版本号；若发布点版本更新，则将新 jar 下载到 plugins/XTZ/update/ 目录，
 * 并写入 version.txt 标记。服务器重启时由启动脚本(start.bat)把 update/ 里的
 * jar 覆盖到 plugins/，从而实现“开发者发布、所有在用服务器重启即更新”。
 *
 * 说明：运行中插件无法覆盖自身正在使用的 jar（文件被锁），因此采用
 * “下载到临时目录 + 重启时由启动脚本替换”的稳妥方案，避免热重载残留问题。
 */
public class UpdateChecker implements Listener {

    private final Main plugin;
    private final UpdaterConfig cfg;
    private String latestVersion = null;
    private String latestChangelog = "";
    private boolean pending = false; // 是否已下载、待重启生效

    public UpdateChecker(Main plugin) {
        this.plugin = plugin;
        this.cfg = new UpdaterConfig(plugin);
    }

    /** 在 onEnable 中调用，启动定时检查。 */
    public void start() {
        if (!cfg.enabled) {
            plugin.getLogger().info("[XTZ] 自动更新器已禁用(updater.enabled=false)");
            return;
        }
        if (cfg.checkUrl.trim().isEmpty()) {
            plugin.getLogger().info("[XTZ] 未配置 updater.check-url，自动更新器不启用。请在 config.yml 填入发布点的 version.json 地址。");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        long intervalTicks = Math.max(1, cfg.checkIntervalMinutes) * 20L * 60L;
        // 首次延迟 20 秒（400 tick），之后按间隔
        new BukkitRunnable() {
            @Override
            public void run() {
                check();
            }
        }.runTaskTimerAsynchronously(plugin, 400L, intervalTicks);
        plugin.getLogger().info("[XTZ] 自动更新器已启用，检查地址: " + cfg.checkUrl);
    }

    /** 主动检查一次（供 /tz reload 或手动调用）。 */
    public void check() {
        try {
            String body = httpGet(cfg.checkUrl, 10000);
            if (body == null || body.trim().isEmpty()) return;
            JsonObject json = new JsonParser().parse(body).getAsJsonObject();
            latestVersion = json.has("version") ? json.get("version").getAsString() : null;
            latestChangelog = json.has("changelog") ? json.get("changelog").getAsString() : "";
            if (latestVersion == null || latestVersion.trim().isEmpty()) return;

            String local = plugin.getDescription().getVersion();
            if (compareVersion(latestVersion, local) > 0) {
                plugin.getLogger().info("[XTZ] 发现新版本 v" + latestVersion + "（当前 v" + local + "）"
                        + (latestChangelog.isEmpty() ? "" : " 更新说明: " + latestChangelog));
                if (cfg.autoDownload) {
                    String dl = json.has("downloadUrl") ? json.get("downloadUrl").getAsString() : null;
                    if (dl != null && !dl.trim().isEmpty()) {
                        File updateDir = new File(plugin.getDataFolder(), "update");
                        updateDir.mkdirs();
                        File jar = new File(updateDir, "XTZ-update.jar");
                        File mark = new File(updateDir, "version.txt");
                        if (download(dl, jar, 60000)) {
                            try (FileWriter w = new FileWriter(mark, StandardCharsets.UTF_8)) {
                                w.write(latestVersion);
                            }
                            pending = true;
                            plugin.getLogger().info("[XTZ] 已下载新版本到 update/ 目录，重启服务器后将自动生效。");
                        }
                    } else {
                        plugin.getLogger().warning("[XTZ] 新版本存在，但 version.json 未提供 downloadUrl，跳过自动下载。");
                    }
                } else {
                    plugin.getLogger().info("[XTZ] 自动下载已关闭(updater.auto-download=false)，请手动前往发布点下载。");
                }
            }
        } catch (Throwable t) {
            // 更新检查失败不应影响插件运行；默认静默
            if (cfg.debug) {
                plugin.getLogger().warning("[XTZ] 更新检查失败: " + t.getMessage());
            }
        }
    }

    /** OP 上线时提示有待生效更新。 */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!cfg.notifyOpsOnJoin || !pending) return;
        Player p = e.getPlayer();
        if (!p.isOp()) return;
        p.sendMessage("§6[XTZ] §e发现新版本 v" + latestVersion + "，已下载到 update/ 目录，重启服务器即可生效。");
        if (!latestChangelog.isEmpty()) {
            p.sendMessage("§7更新说明: " + latestChangelog);
        }
    }

    // ===== 网络工具 =====

    private String httpGet(String url, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod("GET");
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); return null; }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        c.disconnect();
        return sb.toString();
    }

    private boolean download(String url, File out, int timeout) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(true);
            int code = c.getResponseCode();
            if (code != 200) { c.disconnect(); return false; }
            File tmp = new File(out.getParentFile(), out.getName() + ".part");
            try (InputStream in = c.getInputStream();
                 FileOutputStream os = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            c.disconnect();
            Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("[XTZ] 下载更新失败: " + t.getMessage());
            return false;
        }
    }

    /** 版本比较：a>b 返回 1，a==b 返回 0，a<b 返回 -1。支持 "1.0.0" 形式。 */
    public static int compareVersion(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int x = i < pa.length ? parse(pa[i]) : 0;
            int y = i < pb.length ? parse(pb[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (Exception e) {
            return 0;
        }
    }
}
