package com.pvsystem.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoProbeResult;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.service.DistortionGpuCapability;
import com.pvsystem.service.DistortionRemapSupport;
import com.pvsystem.service.MediaServerRelayService;
import com.pvsystem.service.RtspPreviewService;
import com.pvsystem.util.HlsPlaylistAwait;
import com.pvsystem.util.PlayUrlResolver;
import com.pvsystem.util.RtspProbeFailureClassifier;
import com.pvsystem.util.RtspUrlBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;

@Service
public class RtspPreviewServiceImpl implements RtspPreviewService {

    private static final Logger log = LoggerFactory.getLogger(RtspPreviewServiceImpl.class);

    private final PvVideoProperties props;
    private final PvDemoProperties demoProperties;
    private final MediaServerRelayService mediaServerRelayService;
    private final DistortionRemapSupport distortionRemapSupport;
    private final DistortionGpuCapability distortionGpuCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ConcurrentHashMap<Long, PreviewProcess> sessions = new ConcurrentHashMap<>();
    private final ExecutorService logDrainPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ffmpeg-log-drain");
        t.setDaemon(true);
        return t;
    });

    public RtspPreviewServiceImpl(PvVideoProperties props,
                                  PvDemoProperties demoProperties,
                                  MediaServerRelayService mediaServerRelayService,
                                  DistortionRemapSupport distortionRemapSupport,
                                  DistortionGpuCapability distortionGpuCapability) {
        this.props = props;
        this.demoProperties = demoProperties;
        this.mediaServerRelayService = mediaServerRelayService;
        this.distortionRemapSupport = distortionRemapSupport;
        this.distortionGpuCapability = distortionGpuCapability;
    }

    private static String streamKey(long deviceId) {
        return "device-" + deviceId;
    }

    @Override
    public VideoProbeResult probe(VideoDevice device) {
        String proto = Optional.ofNullable(device.getProtocolType()).orElse("RTSP").trim();
        if ("RTSP".equalsIgnoreCase(proto)) {
            String host = Optional.ofNullable(device.getDeviceIp()).orElse("").trim();
            if (host.isEmpty()) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("IP_INVALID")
                        .message("IP地址不能为空")
                        .build();
            }
            if (requiresIpv4Shape(host) && !RtspProbeFailureClassifier.looksLikeIpv4(host)) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("IP_INVALID")
                        .message("IP地址格式不正确")
                        .build();
            }
            String rtspUrl;
            try {
                rtspUrl = RtspUrlBuilder.build(device);
            } catch (IllegalArgumentException e) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("IP_INVALID")
                        .message(e.getMessage() != null ? e.getMessage() : "RTSP 地址无效")
                        .build();
            }
            return probeMediaUrl(rtspUrl);
        }
        if ("GB28181".equalsIgnoreCase(proto)
                || "HTTP-FLV".equalsIgnoreCase(proto)
                || "HTTP_FLV".equalsIgnoreCase(proto)) {
            try {
                return probeMediaUrl(PlayUrlResolver.resolveFfmpegInput(device));
            } catch (IllegalArgumentException e) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("IP_INVALID")
                        .message(e.getMessage() != null ? e.getMessage() : "参数无效")
                        .build();
            }
        }
        return VideoProbeResult.builder()
                .success(false)
                .failureCategory("PROTOCOL_UNSUPPORTED")
                .message("暂不支持的协议类型: " + proto)
                .build();
    }

    private VideoProbeResult probeMediaUrl(String mediaUrl) {
        List<String> cmd = new ArrayList<>();
        cmd.add(props.getFfprobePath());
        cmd.add("-v");
        cmd.add("error");
        cmd.add("-print_format");
        cmd.add("json");
        cmd.add("-show_streams");
        cmd.add("-select_streams");
        cmd.add("v:0");
        if (PlayUrlResolver.isRtspUrl(mediaUrl)) {
            cmd.add("-rtsp_transport");
            cmd.add("tcp");
            // FFmpeg 8+：RTSP 使用 -timeout（微秒），-stimeout 已移除
            cmd.add("-timeout");
            cmd.add(String.valueOf(props.getRtspTimeoutMs() * 1000L));
        } else {
            cmd.add("-rw_timeout");
            cmd.add(String.valueOf(props.getRtspTimeoutMs() * 1000L));
        }
        cmd.add("-i");
        cmd.add(mediaUrl);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        try {
            Process p = pb.start();
            Future<byte[]> stdout = logDrainPool.submit(() -> p.getInputStream().readAllBytes());
            long waitMs = props.getRtspTimeoutMs() + 8000L;
            boolean finished = p.waitFor(waitMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                p.destroyForcibly();
                stdout.cancel(true);
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("TIMEOUT")
                        .message(RtspProbeFailureClassifier.toDisplayMessage("TIMEOUT", "ffprobe 超时（>" + waitMs + "ms）"))
                        .build();
            }
            byte[] bytes;
            try {
                bytes = stdout.get(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return VideoProbeResult.builder().success(false).failureCategory("OTHER").message("探测被中断").build();
            } catch (ExecutionException | TimeoutException e) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("OTHER")
                        .message("读取 ffprobe 输出失败: " + e.getMessage())
                        .build();
            }
            String output = new String(bytes, StandardCharsets.UTF_8);
            if (output.isBlank()) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("OTHER")
                        .message("ffprobe 无输出，请确认 FFmpeg/ffprobe 已安装且 RTSP 可达")
                        .build();
            }
            int code = p.exitValue();
            if (code != 0) {
                String cat = RtspProbeFailureClassifier.classify(output);
                String friendly = RtspProbeFailureClassifier.toDisplayMessage(cat,
                        trimMessage("ffprobe 退出码 " + code + "，输出: " + abbreviate(output)));
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory(cat)
                        .message(friendly)
                        .build();
            }
            JsonNode root = objectMapper.readTree(output);
            JsonNode streams = root.path("streams");
            if (!streams.isArray() || streams.size() == 0) {
                return VideoProbeResult.builder()
                        .success(false)
                        .failureCategory("OTHER")
                        .message("未探测到视频轨")
                        .build();
            }
            JsonNode v = streams.get(0);
            int w = v.path("width").asInt(0);
            int h = v.path("height").asInt(0);
            String codec = v.path("codec_name").asText("");
            double fps = mergeProbeFrameRates(
                    parseFrameRate(v.path("r_frame_rate").asText("0/0")),
                    parseFrameRate(v.path("avg_frame_rate").asText("0/0")));
            return VideoProbeResult.builder()
                    .success(true)
                    .message("连接成功")
                    .width(w)
                    .height(h)
                    .frameRate(fps)
                    .videoCodec(codec)
                    .build();
        } catch (Exception e) {
            log.warn("ffprobe failed: {}", e.toString());
            String cat = RtspProbeFailureClassifier.classify(e.getMessage());
            return VideoProbeResult.builder()
                    .success(false)
                    .failureCategory(cat)
                    .message(RtspProbeFailureClassifier.toDisplayMessage(cat, "探测失败: " + e.getMessage()))
                    .build();
        }
    }

    private static boolean requiresIpv4Shape(String host) {
        return host.chars().allMatch(c -> Character.isDigit(c) || c == '.');
    }

    private static double parseFrameRate(String frac) {
        if (frac == null || !frac.contains("/")) {
            return 0;
        }
        String[] p = frac.split("/");
        try {
            double a = Double.parseDouble(p[0]);
            double b = Double.parseDouble(p[1]);
            return b == 0 ? 0 : a / b;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 融合/预览用：取 r_frame_rate 与 avg_frame_rate 中较保守的值，避免元数据宣称高帧率而实际送帧慢，
     * 进而在 FFmpeg fps 滤镜中大量重复帧、某一格长时间不变。
     */
    static double mergeProbeFrameRates(double rFps, double avgFps) {
        boolean rOk = rFps > 0.5 && rFps < 120.0;
        boolean aOk = avgFps > 0.5 && avgFps < 120.0;
        double chosen;
        if (rOk && aOk) {
            chosen = Math.min(rFps, avgFps);
        } else if (rOk) {
            chosen = rFps;
        } else if (aOk) {
            chosen = avgFps;
        } else {
            return 0;
        }
        return Math.min(60.0, Math.max(1.0, chosen));
    }

    @Override
    public PreviewSessionDTO startHlsPreview(VideoDevice device, boolean disableDistortionRemap) {
        Long id = device.getId();
        stopHlsPreview(id);

        String input;
        try {
            input = PlayUrlResolver.resolveFfmpegInput(device);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(e.getMessage());
        }

        VideoProbeResult probe = probe(device);
        int pw = probe.isSuccess() && probe.getWidth() != null && probe.getWidth() > 0 ? probe.getWidth() : 0;
        int ph = probe.isSuccess() && probe.getHeight() != null && probe.getHeight() > 0 ? probe.getHeight() : 0;
        int[] wh = DistortionRemapSupport.resolvePreferredVideoSize(device, pw, ph);
        Optional<DistortionRemapArtifacts> remapOpt = disableDistortionRemap
                ? Optional.empty()
                : distortionRemapSupport.tryPrepareUndistortMaps(device, wh[0], wh[1]);
        int fps = probe.isSuccess() && probe.getFrameRate() > 0.5 ? (int) Math.round(probe.getFrameRate()) : 25;

        if (props.getMediaServer().isEnabled()) {
            return mediaServerRelayService.startRelay(device, input, remapOpt);
        }

        String key = streamKey(id);
        Path root = Paths.get(props.getHlsOutputDir()).toAbsolutePath().normalize();
        Path outDir = root.resolve(key);
        try {
            Files.createDirectories(outDir);
            cleanOldSegments(outDir);
        } catch (Exception e) {
            remapOpt.ifPresent(DistortionRemapArtifacts::deleteSilently);
            throw new IllegalStateException("无法创建 HLS 输出目录: " + outDir, e);
        }

        Path playlist = outDir.resolve("index.m3u8");

        boolean hasRemap = remapOpt.isPresent();
        List<String> cmd = new ArrayList<>();
        cmd.add(props.getFfmpegPath());
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("warning");
        // 预览为长会话：读超时过短易在偶发抖动时退出进程；与 ffprobe 的 rtsp-timeout-ms 解耦，至少 60s、且为探测超时的 4 倍
        final long previewInputReadTimeoutUs = Math.max(60_000_000L, (long) props.getRtspTimeoutMs() * 4000L);
        cmd.add("-fflags");
        cmd.add("+genpts+discardcorrupt");
        if (hasRemap) {
            DistortionRemapArtifacts a = remapOpt.get();
            if (demoProperties.isDistortionFfmpegHwaccel() && distortionGpuCapability.isAccelerationAvailable()) {
                cmd.add("-hwaccel");
                cmd.add("cuda");
            }
            if (PlayUrlResolver.isRtspUrl(input)) {
                cmd.add("-rtsp_transport");
                cmd.add("tcp");
                cmd.add("-timeout");
                cmd.add(String.valueOf(previewInputReadTimeoutUs));
            } else {
                cmd.add("-rw_timeout");
                cmd.add(String.valueOf(previewInputReadTimeoutUs));
            }
            cmd.add("-i");
            cmd.add(input);
            DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapX(), a.width(), a.height(), fps);
            DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapY(), a.width(), a.height(), fps);
            String fc = DistortionRemapSupport.remapFilterThreeInputs(0, 1, 2, "udh")
                    + ";[udh]format=yuv420p[vund]";
            cmd.add("-filter_complex");
            cmd.add(fc);
            cmd.add("-map");
            cmd.add("[vund]");
            cmd.add("-an");
            cmd.add("-c:v");
            cmd.add("libx264");
            cmd.add("-preset");
            cmd.add("veryfast");
            cmd.add("-pix_fmt");
            cmd.add("yuv420p");
        } else {
            if (PlayUrlResolver.isRtspUrl(input)) {
                cmd.add("-rtsp_transport");
                cmd.add("tcp");
                cmd.add("-timeout");
                cmd.add(String.valueOf(previewInputReadTimeoutUs));
            } else {
                cmd.add("-rw_timeout");
                cmd.add(String.valueOf(previewInputReadTimeoutUs));
            }
            cmd.add("-i");
            cmd.add(input);
            cmd.add("-map");
            cmd.add("0:v:0");
            cmd.add("-an");
            if (props.isTranscodeToH264()) {
                cmd.add("-c:v");
                cmd.add("libx264");
                cmd.add("-preset");
                cmd.add("veryfast");
                cmd.add("-pix_fmt");
                cmd.add("yuv420p");
            } else {
                cmd.add("-c:v");
                cmd.add("copy");
            }
        }
        cmd.add("-f");
        cmd.add("hls");
        cmd.add("-hls_time");
        cmd.add(String.valueOf(props.getHlsTimeSeconds()));
        cmd.add("-hls_list_size");
        cmd.add(String.valueOf(props.getHlsListSize()));
        cmd.add("-hls_flags");
        // program_date_time：生成 EXT-X-PROGRAM-DATE-TIME，前端 hls.js playingDate 可与摄像机时间轴对齐
        cmd.add("delete_segments+append_list+omit_endlist+program_date_time");
        cmd.add("-hls_segment_filename");
        // %03d 约 33 分钟回绕，复用文件名会与 delete_segments / 浏览器缓存竞态，表现为长时间后停画
        cmd.add(outDir.resolve("segment_%09d.ts").toString());
        cmd.add(playlist.toString());

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        try {
            Process process = pb.start();
            PreviewProcess pp = new PreviewProcess(process, outDir, key, remapOpt.orElse(null));
            PreviewProcess prev = sessions.put(id, pp);
            if (prev != null) {
                prev.destroy();
            }
            drainLines(process, id);
            watchExit(process, id);
            long playlistWaitMs = Math.max(25_000L, (long) props.getRtspTimeoutMs() + 12_000L);
            try {
                HlsPlaylistAwait.awaitFirstPlaylist(playlist, process, playlistWaitMs);
            } catch (RuntimeException ex) {
                sessions.remove(id, pp);
                pp.destroy();
                throw ex;
            }
            String base = props.getPublicBaseUrl().replaceAll("/$", "");
            String path = "/media/hls/" + key + "/index.m3u8";
            return PreviewSessionDTO.builder()
                    .running(true)
                    .streamKey(key)
                    .hlsPath(path)
                    .hlsUrl(base + path)
                    .pid(String.valueOf(process.pid()))
                    .build();
        } catch (IllegalStateException e) {
            remapOpt.ifPresent(DistortionRemapArtifacts::deleteSilently);
            throw e;
        } catch (Exception e) {
            remapOpt.ifPresent(DistortionRemapArtifacts::deleteSilently);
            throw new IllegalStateException("启动 FFmpeg 失败，请确认已安装 FFmpeg 并在 PATH 中可用: " + e.getMessage(), e);
        }
    }

    private void cleanOldSegments(Path outDir) throws java.io.IOException {
        try (java.util.stream.Stream<Path> s = Files.list(outDir)) {
            s.filter(p -> {
                String n = p.getFileName().toString();
                return n.endsWith(".ts") || n.endsWith(".m3u8");
            }).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (java.io.IOException ignored) {
                }
            });
        }
    }

    private void drainLines(Process process, Long deviceId) {
        logDrainPool.execute(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    log.debug("[ffmpeg device-{}] {}", deviceId, line);
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void watchExit(Process process, Long deviceId) {
        logDrainPool.execute(() -> {
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                sessions.computeIfPresent(deviceId, (k, v) -> {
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
    public void stopHlsPreview(Long deviceId) {
        mediaServerRelayService.stopRelay(deviceId);
        PreviewProcess pp = sessions.remove(deviceId);
        if (pp != null) {
            pp.destroy();
        }
    }

    @Override
    public PreviewSessionDTO getPreviewStatus(Long deviceId) {
        if (props.getMediaServer().isEnabled()) {
            PreviewSessionDTO relay = mediaServerRelayService.getRelayStatus(deviceId);
            if (relay.isRunning()) {
                return relay;
            }
        }
        PreviewProcess pp = sessions.get(deviceId);
        String base = props.getPublicBaseUrl().replaceAll("/$", "");
        String key = streamKey(deviceId);
        String path = "/media/hls/" + key + "/index.m3u8";
        if (pp == null || !pp.process.isAlive()) {
            return PreviewSessionDTO.builder()
                    .running(false)
                    .streamKey(key)
                    .hlsPath(path)
                    .hlsUrl(base + path)
                    .build();
        }
        return PreviewSessionDTO.builder()
                .running(true)
                .streamKey(key)
                .hlsPath(path)
                .hlsUrl(base + path)
                .pid(String.valueOf(pp.process.pid()))
                .build();
    }

    @Override
    public Optional<Long> findAnyRunningDeviceId() {
        if (props.getMediaServer().isEnabled()) {
            Optional<Long> relay = mediaServerRelayService.findAnyRunningRelayDeviceId();
            if (relay.isPresent()) {
                return relay;
            }
        }
        return sessions.entrySet().stream()
                .filter(e -> e.getValue().process.isAlive())
                .map(java.util.Map.Entry::getKey)
                .findFirst();
    }

    @PreDestroy
    public void shutdown() {
        mediaServerRelayService.stopAllRelays();
        sessions.forEach((id, pp) -> pp.destroy());
        sessions.clear();
        logDrainPool.shutdown();
        try {
            logDrainPool.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim().replace("\n", " ");
        return t.length() > 400 ? t.substring(0, 400) + "..." : t;
    }

    private static String trimMessage(String m) {
        return m.length() > 500 ? m.substring(0, 500) + "..." : m;
    }

    private static final class PreviewProcess {
        final Process process;
        final Path outputDir;
        final String streamKey;
        final DistortionRemapArtifacts remapArtifacts;

        PreviewProcess(Process process, Path outputDir, String streamKey, DistortionRemapArtifacts remapArtifacts) {
            this.process = process;
            this.outputDir = outputDir;
            this.streamKey = streamKey;
            this.remapArtifacts = remapArtifacts;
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
