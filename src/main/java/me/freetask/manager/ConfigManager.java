package me.freetask.manager;

import me.freetask.Main;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 配置管理器：加载并缓存全部 YML 配置文件。
 *
 * 文件布局：
 *   config.yml / template.yml / entity-type.yml / message.yml / gui/task.yml
 * 首次运行自动从 jar 内资源写出到插件数据目录，方便管理员修改。
 */
public class ConfigManager {

    private final Main plugin;
    private YamlConfiguration config;
    private YamlConfiguration template;
    private YamlConfiguration entityType;
    private YamlConfiguration itemType;
    private YamlConfiguration message;
    private YamlConfiguration gui;

    private final Map<String, String> entityNameMap = new HashMap<>();
    private final Map<String, String> itemNameMap = new HashMap<>();
    private final Map<String, String> itemNameReverseMap = new HashMap<>();

    public ConfigManager(Main plugin) {
        this.plugin = plugin;
    }

    /** 确保配置文件存在于数据目录，缺失则从 jar 资源写出 */
    private void ensureResource(String resource, String target) {
        File file = new File(plugin.getDataFolder(), target);
        if (file.exists()) return;
        file.getParentFile().mkdirs();
        try (InputStream in = plugin.getResource(resource)) {
            if (in != null) {
                java.nio.file.Files.copy(in, file.toPath());
            }
        } catch (IOException e) {
            plugin.getLogger().warning("写出配置文件失败: " + target + " -> " + e.getMessage());
        }
    }

    public void load() {
        ensureResource("config.yml", "config.yml");
        ensureResource("template.yml", "template.yml");
        ensureResource("entity-type.yml", "entity-type.yml");
        ensureResource("item-type.yml", "item-type.yml");
        ensureResource("message.yml", "message.yml");
        ensureResource("gui-task.yml", "gui/task.yml");

        config = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "config.yml"));
        template = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "template.yml"));
        entityType = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "entity-type.yml"));
        itemType = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "item-type.yml"));
        message = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "message.yml"));
        gui = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "gui/task.yml"));

        entityNameMap.clear();
        if (entityType != null) {
            for (String key : entityType.getKeys(false)) {
                String cn = entityType.getString(key, key);
                entityNameMap.put(key, cn);
                // 同时支持中文名反查英文名
                entityNameMap.put(cn, key);
            }
        }
        itemNameMap.clear();
        itemNameReverseMap.clear();
        if (itemType != null) {
            for (String key : itemType.getKeys(false)) {
                String cn = itemType.getString(key, key);
                itemNameMap.put(key, cn);
                itemNameReverseMap.put(cn, key);
            }
        }
        plugin.getLogger().info("配置已加载：实体映射 " + entityNameMap.size() + " 条，物品映射 " + itemNameMap.size() + " 条");
    }

    public YamlConfiguration getConfig() {
        return config;
    }

    public YamlConfiguration getTemplate() {
        return template;
    }

    public YamlConfiguration getMessage() {
        return message;
    }

    public YamlConfiguration getGui() {
        return gui;
    }

    /** 取消息文本（message.yml 顶层或嵌套 key 均可） */
    public String getMessage(String key, String def) {
        if (message == null) return def;
        String v = message.getString(key);
        return v != null ? v : def;
    }

    /** 英文实体枚举名 -> 中文名 */
    public String entityCn(String englishName) {
        return entityNameMap.getOrDefault(englishName, englishName);
    }

    /** 任意名 -> 英文实体枚举名（用于匹配击杀目标） */
    public String entityEn(String anyName) {
        String en = entityNameMap.get(anyName);
        return en != null ? en : anyName;
    }

    /** 英文物品枚举名 -> 中文名 */
    public String materialCn(String englishName) {
        return itemNameMap.getOrDefault(englishName, englishName);
    }

    /** 任意名 -> 英文物品枚举名（用于匹配物品提交目标） */
    public String materialEn(String anyName) {
        String en = itemNameReverseMap.get(anyName);
        return en != null ? en : anyName;
    }

    /** 取模板文本 */
    public String getTemplate(String path, String def) {
        if (template == null) return def;
        String v = template.getString(path);
        return v != null ? v : def;
    }

    /** 读取 gui 配置节（如 materials.task） */
    public ConfigurationSection getGuiSection(String path) {
        return gui == null ? null : gui.getConfigurationSection(path);
    }

    /** 龙核界面背景贴图路径（dragoncore.background），默认空 */
    public String getDragonCoreBackground() {
        return config == null ? "" : config.getString("dragoncore.background", "");
    }

    /** 龙核界面总开关（dragoncore.enabled），默认 false。
     *  设为 false 可强制使用原生 GUI（即使装了龙核插件、客户端却没装 mod 时很有用）。 */
    public boolean isDragonCoreEnabled() {
        return config != null && config.getBoolean("dragoncore.enabled", false);
    }
}
