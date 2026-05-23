package com.pvsystem.util;

import com.pvsystem.config.PvVideoProperties;

import java.net.URI;

/**
 * ZLMediaKit 侧播放地址拼装：与 {@code pv.video.media-server} 中 app、流名、HTTP/RTSP 根一致。
 * <p>遵循官方播放 URL：HLS 为 {@code /{app}/{stream}/hls.m3u8}，HTTP-FLV 为 {@code /{app}/{stream}.live.flv}。
 */
public final class ZlmPlaybackUrls {

    private ZlmPlaybackUrls() {
    }

    /** 与本地 HLS 目录名一致，便于分发与全景别名解析 */
    public static String fusionStreamKey(long planId) {
        return "fusion-plan-" + planId;
    }

    public static String rtmpPublishForStream(PvVideoProperties props, String streamName) {
        String base = props.getMediaServer().getRtmpPublishUrl().trim().replaceAll("/+$", "");
        return base + "/" + streamName;
    }

    public static String resolveRtspBase(PvVideoProperties props) {
        PvVideoProperties.MediaServer ms = props.getMediaServer();
        String cfg = ms.getRtspPlayBaseUrl();
        if (cfg != null && !cfg.trim().isEmpty()) {
            return cfg.trim().replaceAll("/+$", "");
        }
        String host = hostFromHttpPlayBase(ms.getHttpPlayBaseUrl());
        if (isLoopbackStyleHost(host) && ms.isAutoResolveLanPlayHost()) {
            host = LanIpv4Resolver.firstPrivateIpv4Host().orElse(host);
        }
        if (host == null || host.isEmpty()) {
            host = "127.0.0.1";
        }
        return "rtsp://" + host + ":554";
    }

    public static String resolveWebrtcHost(PvVideoProperties props) {
        PvVideoProperties.MediaServer ms = props.getMediaServer();
        String wh = ms.getWebrtcHost();
        if (wh != null && !wh.isBlank()) {
            return wh.trim();
        }
        String host = hostFromHttpPlayBase(ms.getHttpPlayBaseUrl());
        if (isLoopbackStyleHost(host) && ms.isAutoResolveLanPlayHost()) {
            host = LanIpv4Resolver.firstPrivateIpv4Host().orElse(host);
        }
        if (host != null && !host.isEmpty()) {
            return host;
        }
        return "127.0.0.1";
    }

    /**
     * 供本机 JVM 拉取 ZLM 的 m3u8（就绪检测）；在 Docker 中可与 {@link #buildZlmPlayback} 使用不同的根地址。
     */
    public static String buildZlmHlsPollUrl(PvVideoProperties props, String streamName) {
        PvVideoProperties.MediaServer ms = props.getMediaServer();
        String poll = ms.getHttpPlayPollBaseUrl();
        String httpBase = (poll != null && !poll.isBlank())
                ? poll.trim().replaceAll("/+$", "")
                : ms.getHttpPlayBaseUrl().trim().replaceAll("/+$", "");
        String app = ms.getAppName().trim().replaceAll("^/+|/+$", "");
        return httpBase + "/" + app + "/" + streamName + "/hls.m3u8";
    }

    public static PreviewUrls buildZlmPlayback(PvVideoProperties props, String streamName) {
        PvVideoProperties.MediaServer ms = props.getMediaServer();
        String httpBaseRaw = ms.getHttpPlayBaseUrl().trim().replaceAll("/+$", "");
        String hostConfigured = hostFromHttpPlayBase(httpBaseRaw);
        String httpBase = httpBaseRaw;
        if (isLoopbackStyleHost(hostConfigured) && ms.isAutoResolveLanPlayHost()) {
            String lan = LanIpv4Resolver.firstPrivateIpv4Host().orElse(null);
            if (lan != null) {
                httpBase = replaceHttpLikeUrlHost(httpBaseRaw, lan);
            }
        }
        String app = ms.getAppName().trim().replaceAll("^/+|/+$", "");
        String hls = httpBase + "/" + app + "/" + streamName + "/hls.m3u8";
        String flv = httpBase + "/" + app + "/" + streamName + ".live.flv";
        String webrtc = "webrtc://" + resolveWebrtcHost(props) + "/" + app + "/" + streamName;
        String rtsp = resolveRtspBase(props) + "/" + app + "/" + streamName;
        return new PreviewUrls(hls, flv, webrtc, rtsp);
    }

    static String hostFromHttpPlayBase(String httpBase) {
        String raw = httpBase == null ? "" : httpBase.trim();
        try {
            URI u = URI.create(raw.contains("://") ? raw : "http://" + raw);
            String host = u.getHost();
            return host == null ? "" : host;
        } catch (Exception e) {
            return "";
        }
    }

    static boolean isLoopbackStyleHost(String host) {
        if (host == null || host.isEmpty()) {
            return true;
        }
        String h = host.trim().toLowerCase();
        return "localhost".equals(h)
                || "127.0.0.1".equals(h)
                || "::1".equals(h)
                || "0:0:0:0:0:0:0:1".equals(h);
    }

    static String replaceHttpLikeUrlHost(String url, String newHost) {
        String raw = url == null ? "" : url.trim();
        try {
            URI u = URI.create(raw.contains("://") ? raw : "http://" + raw);
            String scheme = u.getScheme() != null ? u.getScheme() : "http";
            int port = u.getPort();
            String path = u.getPath() != null ? u.getPath() : "";
            String q = u.getQuery();
            String frag = u.getFragment();
            String userInfo = u.getUserInfo();
            if (port < 0) {
                URI built = new URI(scheme, userInfo, newHost, -1, path, q, frag);
                return built.toString().replaceAll("/+$", "");
            }
            URI built = new URI(scheme, userInfo, newHost, port, path, q, frag);
            return built.toString().replaceAll("/+$", "");
        } catch (Exception e) {
            return raw.replaceAll("/+$", "");
        }
    }

    public static final class PreviewUrls {
        private final String hlsUrl;
        private final String httpFlvUrl;
        private final String webrtcPlayUrl;
        private final String rtspUrl;

        public PreviewUrls(String hlsUrl, String httpFlvUrl, String webrtcPlayUrl, String rtspUrl) {
            this.hlsUrl = hlsUrl;
            this.httpFlvUrl = httpFlvUrl;
            this.webrtcPlayUrl = webrtcPlayUrl;
            this.rtspUrl = rtspUrl;
        }

        public String hlsUrl() {
            return hlsUrl;
        }

        public String httpFlvUrl() {
            return httpFlvUrl;
        }

        public String webrtcPlayUrl() {
            return webrtcPlayUrl;
        }

        public String rtspUrl() {
            return rtspUrl;
        }
    }
}
