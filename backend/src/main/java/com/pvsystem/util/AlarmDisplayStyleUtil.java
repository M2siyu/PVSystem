package com.pvsystem.util;

import com.pvsystem.entity.AlarmEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 告警级别与类型驱动的全景展示样式（4A：高优先级闪烁、气泡持续提醒等）。
 */
public final class AlarmDisplayStyleUtil {

    private AlarmDisplayStyleUtil() {
    }

    public enum SeverityBand {
        HIGH,
        MEDIUM,
        LOW
    }

    public static SeverityBand resolveBand(String alarmLevel, String alarmType) {
        String lv = alarmLevel != null ? alarmLevel.trim().toUpperCase(Locale.ROOT) : "";
        String tp = alarmType != null ? alarmType.trim() : "";
        if (lv.contains("严重") || lv.contains("CRITICAL") || lv.contains("一级") || "HIGH".equals(lv)) {
            return SeverityBand.HIGH;
        }
        if (lv.contains("警告") || lv.contains("WARN") || lv.contains("二级") || "MEDIUM".equals(lv)) {
            return SeverityBand.MEDIUM;
        }
        if (lv.contains("提示") || lv.contains("INFO") || lv.contains("三级") || "LOW".equals(lv)) {
            return SeverityBand.LOW;
        }
        if (tp.contains("消防") || tp.contains("火警")) {
            return SeverityBand.HIGH;
        }
        return SeverityBand.MEDIUM;
    }

    public static Map<String, Object> buildStyle(AlarmEvent alarm) {
        SeverityBand band = resolveBand(alarm.getAlarmLevel(), alarm.getAlarmType());
        Map<String, Object> m = new HashMap<>();
        String color = alarm.getDisplayColor();
        String icon = alarm.getIconHint() != null ? alarm.getIconHint() : "warning";

        switch (band) {
            case HIGH:
                if (color == null || color.isBlank()) {
                    color = "#f56c6c";
                }
                m.put("priorityBand", "HIGH");
                m.put("blink", true);
                m.put("bubblePersistent", true);
                m.put("pulseAnimation", "alarm-blink-fast");
                break;
            case MEDIUM:
                if (color == null || color.isBlank()) {
                    color = "#e6a23c";
                }
                m.put("priorityBand", "MEDIUM");
                m.put("blink", false);
                m.put("bubblePersistent", false);
                m.put("pulseAnimation", "alarm-pulse-soft");
                break;
            default:
                if (color == null || color.isBlank()) {
                    color = "#909399";
                }
                m.put("priorityBand", "LOW");
                m.put("blink", false);
                m.put("bubblePersistent", false);
                m.put("pulseAnimation", "none");
                break;
        }
        m.put("color", color);
        m.put("icon", icon);
        return m;
    }
}
