package com.pvsystem.util;

import com.pvsystem.entity.VideoDevice;

import java.util.Optional;

/**
 * 解析 FFmpeg 拉流地址：RTSP 拼装；GB28181 / HTTP-FLV 使用 {@link VideoDevice#getStreamUrl()}。
 */
public final class PlayUrlResolver {

    private PlayUrlResolver() {
    }

    public static String resolveFfmpegInput(VideoDevice d) {
        String proto = Optional.ofNullable(d.getProtocolType()).orElse("RTSP").trim();
        if ("RTSP".equalsIgnoreCase(proto)) {
            return RtspUrlBuilder.build(d);
        }
        if ("GB28181".equalsIgnoreCase(proto)
                || "HTTP-FLV".equalsIgnoreCase(proto)
                || "HTTP_FLV".equalsIgnoreCase(proto)) {
            String u = d.getStreamUrl();
            if (u == null || u.isBlank()) {
                throw new IllegalArgumentException(proto + " 请在「播放地址(streamUrl)」中填写平台返回的可拉流 URL（如 RTSP、HTTP-FLV）");
            }
            return u.trim();
        }
        throw new IllegalArgumentException("暂不支持的协议类型: " + proto + "（接入侧支持 RTSP、GB28181、HTTP-FLV）");
    }

    public static boolean isRtspUrl(String url) {
        return url != null && url.trim().toLowerCase().startsWith("rtsp://");
    }
}
