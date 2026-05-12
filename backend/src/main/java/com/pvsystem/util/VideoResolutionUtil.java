package com.pvsystem.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从设备分辨率字符串（如 1920x1080）解析宽高。
 */
public final class VideoResolutionUtil {

    private static final Pattern PAT = Pattern.compile("(\\d+)\\s*[xX×]\\s*(\\d+)");

    private VideoResolutionUtil() {
    }

    /**
     * @return int[2] {width, height} 或 null
     */
    public static int[] tryParseWxH(String resolution) {
        if (resolution == null || resolution.isBlank()) {
            return null;
        }
        Matcher m = PAT.matcher(resolution.trim());
        if (!m.find()) {
            return null;
        }
        try {
            int w = Integer.parseInt(m.group(1));
            int h = Integer.parseInt(m.group(2));
            if (w > 0 && h > 0) {
                return new int[]{w, h};
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }
}
