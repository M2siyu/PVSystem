package com.pvsystem.util;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 等待本机 FFmpeg 写出 HLS 主列表及（可选）首段 TS，避免前端立刻拉流时清单为空、首段未写完导致解码花屏与反复缓冲。
 */
public final class HlsPlaylistAwait {

    private static final long NAP_MS = 120;
    /** 首段 TS 至少达到该字节数再放行，降低读到半截切片导致花屏的概率 */
    private static final long MIN_FIRST_TS_BYTES = 16_384L;

    private HlsPlaylistAwait() {
    }

    /**
     * 阻塞直到 {@code playlist} 为非空常规文件、或 {@code process} 已结束、或超出 {@code maxWaitMs}。
     *
     * @throws IllegalStateException 进程已退出仍未生成清单，或超时，或等待被中断
     */
    public static void awaitFirstPlaylist(Path playlist, Process process, long maxWaitMs) {
        awaitPlaylistUntilDeadline(playlist, process, System.currentTimeMillis() + maxWaitMs);
    }

    /**
     * 与 {@link #awaitFirstPlaylist(Path, Process, long)} 相同判定，但使用绝对截止时间，便于与
     * {@link #awaitTransportStreamUntilDeadline(Path, Process, long)} 共享同一总等待窗口。
     */
    public static void awaitPlaylistUntilDeadline(Path playlist, Process process, long deadlineEpochMs) {
        while (System.currentTimeMillis() < deadlineEpochMs) {
            throwIfProcessDead(process, true);
            try {
                if (Files.isRegularFile(playlist) && Files.size(playlist) > 0) {
                    return;
                }
            } catch (Exception ignored) {
                // 清单尚未创建或正在被写入
            }
            sleepStep(deadlineEpochMs);
        }
        throw new IllegalStateException(
                "在限定时间内未生成 HLS 清单。请检查 RTSP 是否可达、FFmpeg 是否可用，或适当增大 pv.video.rtsp-timeout-ms。");
    }

    /**
     * 在截止时间前等待输出目录内出现至少一个体积足够的 {@code .ts} 切片文件。
     *
     * @param segmentDir 一般为 {@code index.m3u8} 所在目录
     */
    public static void awaitTransportStreamUntilDeadline(Path segmentDir, Process process, long deadlineEpochMs) {
        while (System.currentTimeMillis() < deadlineEpochMs) {
            throwIfProcessDead(process, false);
            if (hasReadyTransportStream(segmentDir)) {
                return;
            }
            sleepStep(deadlineEpochMs);
        }
        throw new IllegalStateException(
                "在限定时间内未检测到可用的首段 HLS 切片（.ts）。源流或编码可能过慢，请稍后重试或检查摄像机与网络。");
    }

    private static boolean hasReadyTransportStream(Path segmentDir) {
        if (segmentDir == null || !Files.isDirectory(segmentDir)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(segmentDir, "*.ts")) {
            for (Path p : stream) {
                try {
                    if (Files.isRegularFile(p) && Files.size(p) >= MIN_FIRST_TS_BYTES) {
                        return true;
                    }
                } catch (IOException ignored) {
                    // 文件可能正在被写入
                }
            }
        } catch (IOException ignored) {
            return false;
        }
        return false;
    }

    private static void throwIfProcessDead(Process process, boolean playlistPhase) {
        if (process.isAlive()) {
            return;
        }
        int code;
        try {
            code = process.exitValue();
        } catch (IllegalThreadStateException e) {
            code = -1;
        }
        String hint = playlistPhase
                ? "FFmpeg 已退出（退出码 " + code + "），未能生成 HLS 清单。请检查摄像机 RTSP 地址、用户名密码、路径及网络是否可达。"
                : "FFmpeg 已退出（退出码 " + code + "），未能写出可用的 HLS 切片。请检查摄像机 RTSP 与编码输出。";
        throw new IllegalStateException(hint);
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
            throw new IllegalStateException("等待 HLS 输出被中断");
        }
    }
}
