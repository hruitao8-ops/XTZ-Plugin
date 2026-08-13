package me.freetask.util;

import me.freetask.Main;
import org.bukkit.Bukkit;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 集中式报错上报器 —— 让 XTZ 的任何异常在后台（控制台）一眼可辨。
 *
 * 设计目标：
 *  1) 醒目：用 severe（服务器日志红色）+ 方框横幅 + [XTZ 报错 #序号] 专属标识，
 *     在海量日志中一眼就能抓到本插件的错误，而不会淹没在普通 INFO 里。
 *  2) 完整：控制台只贴关键头信息与前几行堆栈，完整堆栈追加写入
 *     plugins/TzTask/logs/tztask-errors.log，方便事后排查。
 *  3) 安全：本上报器自身绝不向外抛异常（写文件失败也静默），不影响主流程。
 *
 * 用法：在事件监听、命令、发奖、异步定时等容易出错的位置 try/catch，
 * 然后调用 ErrorReporter.report("位置描述", e)。
 */
public class ErrorReporter {

    private static Main plugin;
    private static final AtomicLong errorCount = new AtomicLong(0);
    private static final int CONSOLE_STACK_LIMIT = 8; // 控制台最多贴的堆栈行数

    /** 在 Main.onEnable 最前面调用一次，注入插件实例 */
    public static void init(Main p) {
        plugin = p;
    }

    /** 上报一个异常：打印醒目方框错误并写入错误日志文件 */
    public static void report(String where, Throwable t) {
        long n = errorCount.incrementAndGet();
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        String whereStr = (where == null || where.isEmpty()) ? "未知位置" : where;
        String label = "[XTZ 报错 #" + n + "]";

        // ---- 控制台醒目输出（红色 severe）----
        java.util.logging.Logger log = plugin != null ? plugin.getLogger() : Bukkit.getLogger();
        log.severe("");
        log.severe("############# " + label + " #############");
        log.severe("# 时间 : " + time);
        log.severe("# 位置 : " + whereStr);
        if (t != null) {
            log.severe("# 异常 : " + t.getClass().getName()
                    + (t.getMessage() != null ? " : " + t.getMessage() : ""));
            String[] lines = stackToLines(t);
            int max = Math.min(lines.length, CONSOLE_STACK_LIMIT);
            for (int i = 0; i < max; i++) log.severe("#    " + lines[i].trim());
            if (lines.length > max) {
                log.severe("#    ... 其余 " + (lines.length - max)
                        + " 行已写入 logs/xtz-errors.log");
            }
        } else {
            log.severe("# 异常 : (手动触发，无堆栈)");
        }
        log.severe("#######################################");
        log.severe("");

        writeToFile(time, whereStr, t);
    }

    /** 非异常类的醒目提示（例如配置明显异常） */
    public static void alert(String msg) {
        java.util.logging.Logger log = plugin != null ? plugin.getLogger() : Bukkit.getLogger();
        log.severe("[XTZ 警告] " + (msg == null ? "" : msg));
    }

    /** 把异常堆栈展开成字符串数组 */
    private static String[] stackToLines(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString().split("\\r?\\n");
    }

    /** 将完整错误写入插件目录下的日志文件 */
    private static void writeToFile(String time, String where, Throwable t) {
        if (plugin == null) return;
        try {
            File dir = new File(plugin.getDataFolder(), "logs");
            dir.mkdirs();
            File f = new File(dir, "xtz-errors.log");
            try (FileWriter fw = new FileWriter(f, true)) {
                fw.write("===== " + time + " | 位置: " + where + " =====\n");
                if (t != null) {
                    StringWriter sw = new StringWriter();
                    t.printStackTrace(new PrintWriter(sw));
                    fw.write(sw.toString());
                } else {
                    fw.write("(手动触发)\n");
                }
                fw.write("\n");
            }
        } catch (Throwable ignored) {
            // 写日志失败也不能影响主流程
        }
    }

    /** 累计报错次数（可用于 /tz 自检或排障提示） */
    public static long getErrorCount() {
        return errorCount.get();
    }
}
