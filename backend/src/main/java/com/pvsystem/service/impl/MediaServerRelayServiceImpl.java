package com.pvsystem.service.impl;

import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.service.DistortionGpuCapability;
import com.pvsystem.service.DistortionRemapSupport;
import com.pvsystem.service.MediaServerRelayService;
import com.pvsystem.util.PlayUrlResolver;
import com.pvsystem.util.RemoteHlsPlaylistAwait;
import com.pvsystem.util.ZlmPlaybackUrls;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class MediaServerRelayServiceImpl implements MediaServerRelayService {

    private static final Logger log = LoggerFactory.getLogger(MediaServerRelayServiceImpl.class);

    private final PvVideoProperties props;
    private final PvDemoProperties demoProperties;
    private final DistortionGpuCapability distortionGpuCapability;
    private final ConcurrentHashMap<Long, RelayProcess> relays = new ConcurrentHashMap<>();
    private final ExecutorService logDrainPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ffmpeg-relay-log-drain");
        t.setDaemon(true);
        return t;
    });

    public MediaServerRelayServiceImpl(PvVideoProperties props,
                                       PvDemoProperties demoProperties,
                                       DistortionGpuCapability distortionGpuCapability) {
        this.props = props;
        this.demoProperties = demoProperties;
        this.distortionGpuCapability = distortionGpuCapability;
    }

    private String streamName(long deviceId) {
        return props.getMediaServer().getStreamNamePrefix().trim() + deviceId;
    }

    private String rtmpPublishTarget(long deviceId) {
        String base = props.getMediaServer().getRtmpPublishUrl().trim().replaceAll("/+$", "");
        return base + "/" + streamName(deviceId);
    }

    private PreviewSessionDTO buildPlaybackDto(long deviceId, boolean running, String pid) {
        String name = streamName(deviceId);
        ZlmPlaybackUrls.PreviewUrls u = ZlmPlaybackUrls.buildZlmPlayback(props, name);
        PreviewSessionDTO.PreviewSessionDTOBuilder b = PreviewSessionDTO.builder()
                .running(running)
                .streamKey(name)
                .hlsUrl(u.hlsUrl());
        if (pid != null) {
            b.pid(pid);
        }
        return b.build();
    }

    /**
     * RTSP/HTTP 等输入读超时（微秒），与 {@link RtspPreviewServiceImpl} 长会话 HLS 预览一致：
     * 默认仅按 {@code pv.video.rtsp-timeout-ms} 换算时 ZLM 转发链路过短，易误判为拉流失败。
     */
    private long inputReadTimeoutMicros() {
        return Math.max(60_000_000L, (long) props.getRtspTimeoutMs() * 4000L);
    }

    @Override
    public synchronized PreviewSessionDTO startRelay(VideoDevice device, String ffmpegInputUrl,
                                                     Optional<DistortionRemapArtifacts> remapArtifacts) {
        if (!props.getMediaServer().isEnabled()) {
            throw new IllegalStateException("未启用媒体服务器转发（pv.video.media-server.enabled=false）");
        }
        long deviceId = device.getId();
        stopRelay(deviceId);

        String rtmpOut = rtmpPublishTarget(deviceId);
        List<String> cmd = new ArrayList<>();
        cmd.add(props.getFfmpegPath());
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("warning");
        // 与单路 HLS 预览一致：坏包/时间戳抖动时减轻花屏；读超时见 {@link #inputReadTimeoutMicros()}
        cmd.add("-fflags");
        cmd.add("+genpts+discardcorrupt");
        // HEVC 等源流偶发丢包 / 非关键帧起播时解码器会报 POC、RPS；忽略可恢复错误避免刷屏并尽量续推
        cmd.add("-err_detect");
        cmd.add("ignore_err");

        boolean hasRemap = remapArtifacts.isPresent();
        int fps = 25;
        if (hasRemap) {
            DistortionRemapArtifacts a = remapArtifacts.get();
            if (demoProperties.isDistortionFfmpegHwaccel() && distortionGpuCapability.isAccelerationAvailable()) {
                cmd.add("-hwaccel");
                cmd.add("cuda");
            }
            if (PlayUrlResolver.isRtspUrl(ffmpegInputUrl)) {
                cmd.add("-rtsp_transport");
                cmd.add("tcp");
                cmd.add("-timeout");
                cmd.add(String.valueOf(inputReadTimeoutMicros()));
            } else {
                cmd.add("-rw_timeout");
                cmd.add(String.valueOf(inputReadTimeoutMicros()));
            }
            cmd.add("-i");
            cmd.add(ffmpegInputUrl);
            DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapX(), a.width(), a.height(), fps);
            DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapY(), a.width(), a.height(), fps);
            String fc = DistortionRemapSupport.remapFilterThreeInputs(0, 1, 2, "udr")
                    + ";[udr]format=yuv420p[vrelay]";
            cmd.add("-filter_complex");
            cmd.add(fc);
            cmd.add("-map");
            cmd.add("[vrelay]");
            cmd.add("-an");
            cmd.add("-c:v");
            cmd.add("libx264");
            cmd.add("-preset");
            cmd.add("veryfast");
            cmd.add("-pix_fmt");
            cmd.add("yuv420p");
            cmd.add("-f");
            cmd.add("flv");
            cmd.add(rtmpOut);
        } else {
            if (PlayUrlResolver.isRtspUrl(ffmpegInputUrl)) {
                cmd.add("-rtsp_transport");
                cmd.add("tcp");
                cmd.add("-timeout");
                cmd.add(String.valueOf(inputReadTimeoutMicros()));
            } else {
                cmd.add("-rw_timeout");
                cmd.add(String.valueOf(inputReadTimeoutMicros()));
            }
            cmd.add("-i");
            cmd.add(ffmpegInputUrl);
            // 统一为 TV-range yuv420p，避免 yuvj420p 等触发 swscaler deprecated 警告
            cmd.add("-vf");
            cmd.add("format=yuv420p");
            cmd.add("-map");
            cmd.add("0:v:0");
            cmd.add("-an");
            cmd.add("-c:v");
            cmd.add("libx264");
            cmd.add("-preset");
            cmd.add("veryfast");
            cmd.add("-pix_fmt");
            cmd.add("yuv420p");
            cmd.add("-f");
            cmd.add("flv");
            cmd.add(rtmpOut);
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        try {
            Process process = pb.start();
            RelayProcess rp = new RelayProcess(process, deviceId, remapArtifacts.orElse(null));
            RelayProcess prev = relays.put(deviceId, rp);
            if (prev != null) {
                prev.destroy();
            }
            drainLines(process, rp);
            watchExit(process, rp);
            String hls = ZlmPlaybackUrls.buildZlmHlsPollUrl(props, streamName(deviceId));
            long playlistWaitMs = Math.max(30_000L, (long) props.getRtspTimeoutMs() + 15_000L);
            try {
                RemoteHlsPlaylistAwait.awaitFirstPlaylist(hls, process, playlistWaitMs);
            } catch (RuntimeException ex) {
                String tail = rp.recentFfmpegLogText();
                relays.computeIfPresent(deviceId, (k, v) -> {
                    if (v.process == process) {
                        v.destroy();
                        return null;
                    }
                    return v;
                });
                if (tail != null && !tail.isBlank()) {
                    throw new IllegalStateException(ex.getMessage() + "\nFFmpeg 近期输出：\n" + tail, ex);
                }
                throw ex;
            }
            return buildPlaybackDto(deviceId, true, String.valueOf(process.pid()));
        } catch (IllegalStateException e) {
            remapArtifacts.ifPresent(DistortionRemapArtifacts::deleteSilently);
            throw e;
        } catch (Exception e) {
            remapArtifacts.ifPresent(DistortionRemapArtifacts::deleteSilently);
            throw new IllegalStateException("启动 RTMP 转发失败（请确认流媒体服务器已开启 RTMP 入站且地址正确）: " + e.getMessage(), e);
        }
    }

    private void drainLines(Process process, RelayProcess rp) {
        long deviceId = rp.deviceId;
        logDrainPool.execute(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    rp.noteFfmpegLine(line);
                    log.debug("[ffmpeg relay device-{}] {}", deviceId, line);
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void watchExit(Process process, RelayProcess rp) {
        long deviceId = rp.deviceId;
        logDrainPool.execute(() -> {
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                relays.computeIfPresent(deviceId, (k, v) -> {
                    if (v.process == process) {
                        v.destroy();
                        return null;
                    }
                    return v;
                });
            }
        });
    }

    @Override
    public void stopRelay(long deviceId) {
        RelayProcess rp = relays.remove(deviceId);
        if (rp != null) {
            rp.destroy();
        }
    }

    @Override
    public void stopAllRelays() {
        relays.forEach((id, rp) -> rp.destroy());
        relays.clear();
    }

    @Override
    public PreviewSessionDTO getRelayStatus(long deviceId) {
        RelayProcess rp = relays.get(deviceId);
        boolean running = rp != null && rp.process.isAlive();
        return buildPlaybackDto(deviceId, running, running ? String.valueOf(rp.process.pid()) : null);
    }

    @Override
    public boolean isRelaying(long deviceId) {
        RelayProcess rp = relays.get(deviceId);
        return rp != null && rp.process.isAlive();
    }

    @Override
    public Optional<Long> findAnyRunningRelayDeviceId() {
        return relays.entrySet().stream()
                .filter(e -> e.getValue().process.isAlive())
                .map(java.util.Map.Entry::getKey)
                .findFirst();
    }

    @PreDestroy
    public void shutdown() {
        stopAllRelays();
        logDrainPool.shutdown();
        try {
            logDrainPool.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class RelayProcess {
        private static final int FFMPEG_LOG_MAX_LINES = 40;

        final Process process;
        final long deviceId;
        final DistortionRemapArtifacts remapArtifacts;
        private final ArrayDeque<String> ffmpegRecentLines = new ArrayDeque<>();

        RelayProcess(Process process, long deviceId, DistortionRemapArtifacts remapArtifacts) {
            this.process = process;
            this.deviceId = deviceId;
            this.remapArtifacts = remapArtifacts;
        }

        synchronized void noteFfmpegLine(String line) {
            if (line == null) {
                return;
            }
            while (ffmpegRecentLines.size() >= FFMPEG_LOG_MAX_LINES) {
                ffmpegRecentLines.removeFirst();
            }
            ffmpegRecentLines.addLast(line);
        }

        synchronized String recentFfmpegLogText() {
            if (ffmpegRecentLines.isEmpty()) {
                return "";
            }
            return String.join("\n", ffmpegRecentLines);
        }

        void destroy() {
            if (process.isAlive()) {
                process.destroy();
                try {
                    if (!process.waitFor(3, TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    process.destroyForcibly();
                }
            }
            if (remapArtifacts != null) {
                remapArtifacts.deleteSilently();
            }
        }
    }
}
