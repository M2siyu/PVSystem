package com.pvsystem.util;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 等待本机 FFmpeg 写出首份 HLS 主列表，避免前端立刻请求 {@code /media/hls/.../index.m3u8} 时得到 404。
 */
public final class HlsPlaylistAwait {

    private HlsPlaylistAwait() {
    }

    /**
     * 阻塞直到 {@code playlist} 为非空常规文件、或 {@code process} 已结束、或超时。
     *
     * @throws IllegalStateException 进程已退出仍未生成清单，或超时，或等待被中断
     */
    public static void awaitFirstPlaylist(Path playlist, Process process, long maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        long napMs = 120;
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive()) {
                int code;
                try {
                    code = process.exitValue();
                } catch (IllegalThreadStateException e) {
                    code = -1;
                }
                throw new IllegalStateException(
                        "FFmpeg 已退出（退出码 " + code + "），未能生成 HLS 清单。请检查摄像机 RTSP 地址、用户名密码、路径及网络是否可达。");
            }
            try {
                if (Files.isRegularFile(playlist) && Files.size(playlist) > 0) {
                    return;
                }
            } catch (Exception ignored) {
                // 清单尚未创建或正在被写入
            }
            try {
                Thread.sleep(napMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("等待 HLS 清单被中断");
            }
        }
        throw new IllegalStateException(
                "在 " + maxWaitMs + " ms 内未生成 HLS 清单。请检查 RTSP 是否可达、FFmpeg 是否可用，或适当增大 pv.video.rtsp-timeout-ms。");
    }
}
