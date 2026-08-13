package me.freetask.manager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.freetask.Main;
import me.freetask.data.PlayerData;
import me.freetask.util.CycleKey;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家数据管理器：负责玩家进度 JSON 的读写、内存缓存与在线时长统计。
 *
 * 数据目录：plugins/FreeTask/data/player/&lt;玩家名&gt;.json
 */
public class PlayerDataManager {

    private final Main plugin;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<String, PlayerData> cache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sessionStart = new ConcurrentHashMap<>();
    private File playerDir;

    public PlayerDataManager(Main plugin) {
        this.plugin = plugin;
    }

    public void init() {
        playerDir = new File(plugin.getDataFolder(), "data/player");
        playerDir.mkdirs();
    }

    private File fileFor(String name) {
        return new File(playerDir, name + ".json");
    }

    /** 从磁盘加载（或返回空数据） */
    public PlayerData load(String name) {
        PlayerData data = cache.get(name.toLowerCase());
        if (data != null) return data;
        File f = fileFor(name);
        if (f.exists()) {
            try (InputStreamReader fr = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                data = gson.fromJson(fr, PlayerData.class);
            } catch (IOException | com.google.gson.JsonSyntaxException e) {
                plugin.getLogger().warning("读取玩家数据失败: " + name + " -> " + e.getMessage());
            }
        }
        if (data == null) data = new PlayerData();
        cache.put(name.toLowerCase(), data);
        return data;
    }

    public PlayerData load(Player player) {
        return load(player.getName());
    }

    public void save(Player player) {
        PlayerData data = cache.get(player.getName().toLowerCase());
        if (data == null) return;
        File f = fileFor(player.getName());
        try (OutputStreamWriter fw = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            gson.toJson(data, fw);
        } catch (IOException e) {
            plugin.getLogger().warning("保存玩家数据失败: " + player.getName() + " -> " + e.getMessage());
        }
    }

    public void save(String name) {
        PlayerData data = cache.get(name.toLowerCase());
        if (data == null) return;
        try (OutputStreamWriter fw = new OutputStreamWriter(new FileOutputStream(fileFor(name)), StandardCharsets.UTF_8)) {
            gson.toJson(data, fw);
        } catch (IOException e) {
            plugin.getLogger().warning("保存玩家数据失败: " + name + " -> " + e.getMessage());
        }
    }

    public void unload(String name) {
        cache.remove(name.toLowerCase());
    }

    /** 记录玩家进入游戏的时刻 */
    public void markJoin(Player player) {
        sessionStart.put(player.getUniqueId(), System.currentTimeMillis());
    }

    /** 玩家退出时结算在线时长 */
    public void markQuit(Player player) {
        Long start = sessionStart.remove(player.getUniqueId());
        if (start == null) return;
        long ms = System.currentTimeMillis() - start;
        PlayerData data = load(player);
        addOnline(data, "DAY", ms);
        addOnline(data, "WEEK", ms);
        addOnline(data, "MONTH", ms);
        data.totalOnlineMillis += ms;
        save(player);
    }

    private void addOnline(PlayerData data, String cycle, long ms) {
        String key = CycleKey.onlineKey(cycle);
        data.onlineTimeData.put(key, data.onlineTimeData.getOrDefault(key, 0L) + ms);
    }

    /** 取某周期累计在线毫秒 */
    public long getOnlineMillis(PlayerData data, String cycle) {
        return data.onlineTimeData.getOrDefault(CycleKey.onlineKey(cycle), 0L);
    }

    /** 取当前会话已在线毫秒（玩家在线时实时累计） */
    public long getSessionMillis(Player player) {
        Long start = sessionStart.get(player.getUniqueId());
        return start == null ? 0 : System.currentTimeMillis() - start;
    }

    /** 今日在线分钟数（含当前会话实时累计） */
    public long getOnlineMinutesDay(Player player) {
        PlayerData data = load(player);
        long ms = getOnlineMillis(data, "DAY") + getSessionMillis(player);
        return ms / 60000L;
    }

    /** 取某周期在线分钟数（含当前会话实时累计），与计分板显示保持一致；DAY/WEEK/MONTH 通用 */
    public long getOnlineMinutes(Player player, String cycle) {
        PlayerData data = load(player);
        long ms = getOnlineMillis(data, cycle) + getSessionMillis(player);
        return ms / 60000L;
    }

    /** 总在线分钟数（含当前会话实时累计） */
    public long getTotalOnlineMinutes(Player player) {
        PlayerData data = load(player);
        long ms = data.totalOnlineMillis + getSessionMillis(player);
        return ms / 60000L;
    }

    public void clearCache() {
        cache.clear();
        sessionStart.clear();
    }
}
