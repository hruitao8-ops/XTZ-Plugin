package me.freetask.util;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.WeekFields;
import java.util.Locale;

/**
 * 周期标识工具：把当前时间换算成任务的周期 key。
 *   DAY   -> yyyyMMdd
 *   WEEK  -> yyyyWW
 *   MONTH -> yyyyMM
 * 同时提供在线时长聚合用的周期 key（与玩家数据 onlineTimeData 对应）。
 */
public final class CycleKey {

    private CycleKey() {
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.systemDefault());
    }

    public static String of(String cycleType) {
        LocalDate d = today();
        switch (cycleType == null ? "" : cycleType.toUpperCase()) {
            case "WEEK":
                int week = d.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear());
                return d.getYear() + String.format("%02d", week);
            case "MONTH":
                return d.getYear() + String.format("%02d", d.getMonthValue());
            default:
                return String.format("%04d%02d%02d", d.getYear(), d.getMonthValue(), d.getDayOfMonth());
        }
    }

    /** 在线时长聚合 key（与周期一致） */
    public static String onlineKey(String cycleType) {
        return "online-" + of(cycleType);
    }
}
