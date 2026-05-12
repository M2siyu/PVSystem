package com.pvsystem.util;

import com.pvsystem.entity.VideoDevice;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

public final class RtspUrlBuilder {

    private RtspUrlBuilder() {
    }

    public static String build(VideoDevice d) {
        if (!"RTSP".equalsIgnoreCase(Optional.ofNullable(d.getProtocolType()).orElse(""))) {
            throw new IllegalArgumentException("当前仅支持 RTSP 直连测试");
        }
        String path = Optional.ofNullable(d.getRtspPath()).filter(p -> !p.isBlank()).orElse("/");
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        try {
            String userInfo = null;
            if (d.getUsername() != null && !d.getUsername().isBlank()) {
                userInfo = d.getUsername() + ":" + Optional.ofNullable(d.getPassword()).orElse("");
            }
            URI uri = new URI("rtsp", userInfo, d.getDeviceIp(), d.getDevicePort(), path, null, null);
            return uri.toASCIIString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("RTSP 地址无效，请检查 IP、端口、路径与账号信息", e);
        }
    }
}
