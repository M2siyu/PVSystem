package com.pvsystem.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 根据 ffprobe/ffmpeg 输出归类连接失败原因（演示环境友好中文提示）。
 */
public final class RtspProbeFailureClassifier {

    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$");

    private RtspProbeFailureClassifier() {
    }

    public static boolean looksLikeIpv4(String host) {
        return host != null && IPV4.matcher(host.trim()).matches();
    }

    /**
     * @return 结构化类别：AUTH_FAILED、NETWORK_UNREACHABLE、TIMEOUT、IP_INVALID、DEVICE_REFUSED、OTHER
     */
    public static String classify(String rawOutput) {
        if (rawOutput == null || rawOutput.isBlank()) {
            return "OTHER";
        }
        String o = rawOutput.toLowerCase(Locale.ROOT);

        if (o.contains("401") || o.contains("unauthorized") || o.contains("authentication failed")
                || o.contains("wrong password") || o.contains("bad password")) {
            return "AUTH_FAILED";
        }
        if (o.contains("could not resolve host") || o.contains("name or service not known")) {
            return "IP_INVALID";
        }
        if (o.contains("no route to host") || o.contains("network is unreachable")) {
            return "NETWORK_UNREACHABLE";
        }
        if (o.contains("connection refused")) {
            return "DEVICE_REFUSED";
        }
        if (o.contains("timed out") || o.contains("timeout") || o.contains("time out")) {
            return "TIMEOUT";
        }
        return "OTHER";
    }

    public static String toDisplayMessage(String category, String originalDetail) {
        String detail = originalDetail == null ? "" : originalDetail.trim();
        switch (category) {
            case "AUTH_FAILED":
                return "用户名或密码错误（RTSP 认证失败）";
            case "IP_INVALID":
                return "IP地址或域名无法解析，请检查是否填写正确";
            case "NETWORK_UNREACHABLE":
                return "网络无法访问（路由不可达或无网络）";
            case "DEVICE_REFUSED":
                return "目标端口拒绝连接（设备可能离线、端口错误或流媒体服务未开启）";
            case "TIMEOUT":
                return "连接超时，请检查网络或设备是否在线";
            default:
                if (detail.isEmpty()) {
                    return "连接失败，请检查参数与网络";
                }
                return detail.length() > 280 ? detail.substring(0, 280) + "…" : detail;
        }
    }
}
