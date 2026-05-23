package com.pvsystem.util;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 等待 ZLM 等 HTTP 上的 HLS 主列表可拉取，避免 FFmpeg 刚推 RTMP 时播放器立刻请求返回 404。
 */
public final class RemoteHlsPlaylistAwait {

    private static final long NAP_MS = 150;

    private RemoteHlsPlaylistAwait() {
    }

    /**
     * 轮询 {@code playlistUrl}，直到返回 200 且正文含 HLS 头、或子进程已退出、或超出 {@code maxWaitMs}。
     *
     * @throws IllegalStateException 超时、进程已退出仍未就绪、或等待被中断
     */
    public static void awaitFirstPlaylist(String playlistUrl, Process process, long maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        while (System.currentTimeMillis() < deadline) {
            throwIfProcessDead(process);
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(playlistUrl.trim()))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();
                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() == 200) {
                    String body = resp.body();
                    if (body != null && body.contains("#EXTM3U")) {
                        return;
                    }
                }
            } catch (Exception ignored) {
                // 流尚未注册或瞬时网络错误，继续轮询
            }
            sleepStep(deadline);
        }
        throw new IllegalStateException(
                "在限定时间内流媒体服务器未返回可播放的 HLS（仍为 404 或清单无效）。请确认 ZLM 已启动、"
                        + "RTMP 入站可达，并检查摄像机 RTSP 与 pv.video.media-server 配置（HLS 路径须为 /{app}/{流名}/hls.m3u8）。"
                        + " 轮询地址: " + playlistUrl.trim());
    }

    private static void throwIfProcessDead(Process process) {
        if (process.isAlive()) {
            return;
        }
        int code;
        try {
            code = process.exitValue();
        } catch (IllegalThreadStateException e) {
            code = -1;
        }
        throw new IllegalStateException(
                "FFmpeg 转发已退出（退出码 " + code + "），未能从流媒体服务器拉到 HLS。"
                        + " 请检查摄像机地址、协议与网络，以及 rtmp-publish-url 是否与 ZLM 一致。");
    }

    private static void sleepStep(long deadlineEpochMs) {
        long remaining = deadlineEpochMs - System.currentTimeMillis();
        if (remaining <= 0) {
            return;
        }
        try {
            Thread.sleep(Math.min(NAP_MS, Math.max(1L, remaining)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待流媒体 HLS 就绪被中断");
        }
    }
}
