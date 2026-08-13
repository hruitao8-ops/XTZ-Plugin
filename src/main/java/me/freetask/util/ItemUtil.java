package me.freetask.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 物品编解码。
 *
 * 存储格式：Base64( GZIP( Bukkit 序列化 ItemStack 的 YAML 文本 ) )
 */
public final class ItemUtil {

    private ItemUtil() {
    }

    /** 解码为 ItemStack；失败返回 null */
    public static ItemStack decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        try {
            byte[] gzip = Base64.getDecoder().decode(encoded);
            ByteArrayInputStream bais = new ByteArrayInputStream(gzip);
            GZIPInputStream gzis = new GZIPInputStream(bais);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int len;
            while ((len = gzis.read(buf)) != -1) {
                baos.write(buf, 0, len);
            }
            gzis.close();
            String yaml = new String(baos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.loadFromString(yaml);
            return ItemStack.deserialize(cfg.getValues(false));
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            return null;
        }
    }

    /** 编码 ItemStack 为存储字符串 */
    public static String encode(ItemStack item) {
        if (item == null) return "";
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("item", item.serialize());
        String yaml = cfg.saveToString();
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            GZIPOutputStream gzos = new GZIPOutputStream(baos);
            gzos.write(yaml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            gzos.finish();
            gzos.close();
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            return "";
        }
    }
}
