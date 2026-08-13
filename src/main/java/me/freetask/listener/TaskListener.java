package me.freetask.listener;

import me.freetask.Main;
import me.freetask.util.CycleKey;
import me.freetask.util.ErrorReporter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 游戏事件监听器：将玩家行为转化为任务进度统计。
 *
 * 覆盖类型：击杀实体 / MythicMobs、挖掘方块、造成伤害、在线时长。
 * 不含任何授权或云端检测。
 */
public class TaskListener implements Listener {

    private final Main plugin;

    public TaskListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        try {
            Player p = e.getPlayer();
            plugin.getPlayerDataManager().markJoin(p);
            plugin.getTaskManager().assignAll(p);
            // 立即按当前在线时长刷新一次在线任务
            plugin.getTaskManager().updateOnlineTasks(p);
        } catch (Throwable t) {
            ErrorReporter.report("事件-onJoin(" + e.getPlayer().getName() + ")", t);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        try {
            plugin.getPlayerDataManager().markQuit(e.getPlayer());
        } catch (Throwable t) {
            ErrorReporter.report("事件-onQuit(" + e.getPlayer().getName() + ")", t);
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        try {
            Player killer = e.getEntity().getKiller();
            if (killer == null) return;
            Entity ent = e.getEntity();
            String english = ent.getType().name();
            String mythic = getMythicName(ent);
            plugin.getTaskManager().onKill(killer, english, mythic);
            // 死亡即伤害收尾，已通过击杀统计，无需再计伤害
        } catch (Throwable t) {
            ErrorReporter.report("事件-onKill", t);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        try {
            Player p = e.getPlayer();
            plugin.getTaskManager().onBlockBreak(p, e.getBlock().getType().name(), 1);
        } catch (Throwable t) {
            ErrorReporter.report("事件-onBlockBreak", t);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        try {
            if (!(e.getDamager() instanceof Player)) return;
            if (!(e.getEntity() instanceof LivingEntity)) return;
            Player p = (Player) e.getDamager();
            String english = e.getEntity().getType().name();
            plugin.getTaskManager().onDamage(p, english, e.getDamage());
        } catch (Throwable t) {
            ErrorReporter.report("事件-onDamage", t);
        }
    }

    /**
     * 通过反射获取 MythicMobs 生物的内部名（无依赖时返回 null）。
     * 兼容 4.x（包名 io.lumine.xikage.mythicmobs，getActiveMob 返回 Optional）与
     * 5.x（包名 io.lumine.mythic.bukkit，getActiveMob 直接返回 ActiveMob）两套 API。
     */
    private String getMythicName(Entity entity) {
        try {
            org.bukkit.plugin.Plugin mm =
                    org.bukkit.Bukkit.getPluginManager().getPlugin("MythicMobs");
            if (mm == null || !mm.isEnabled()) return null;
            // 4.x / 5.x 主类都暴露 getMobManager()
            Object mobManager = mm.getClass().getMethod("getMobManager").invoke(mm);
            if (mobManager == null) return null;
            Object activeMob = mobManager.getClass().getMethod("getActiveMob", UUID.class)
                    .invoke(mobManager, entity.getUniqueId());
            activeMob = unwrapOptional(activeMob); // 4.x 返回 Optional，5.x 直接返回
            if (activeMob == null) return null;
            Object mobType = activeMob.getClass().getMethod("getType").invoke(activeMob);
            if (mobType == null) return null;
            Object internal = mobType.getClass().getMethod("getInternalName").invoke(mobType);
            return internal == null ? null : internal.toString();
        } catch (Throwable ignored) {
            return null; // 未安装 MythicMobs 或版本不兼容
        }
    }

    /** 若对象是 java.util.Optional 则解包，否则原样返回 */
    private Object unwrapOptional(Object obj) {
        if (obj == null) return null;
        try {
            Method isPresent = obj.getClass().getMethod("isPresent");
            if (isPresent.getReturnType() == boolean.class) {
                if (Boolean.FALSE.equals(isPresent.invoke(obj))) return null;
                return obj.getClass().getMethod("get").invoke(obj);
            }
        } catch (Throwable ignored) {
            // 不是 Optional，原样返回
        }
        return obj;
    }
}
