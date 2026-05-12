package com.pvsystem.service.impl;

import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoProbeResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.service.DistortionGpuCapability;
import com.pvsystem.service.DistortionRemapSupport;
import com.pvsystem.service.FusionStitchPreviewService;
import com.pvsystem.service.RtspPreviewService;
import com.pvsystem.util.HlsPlaylistAwait;
import com.pvsystem.util.PlayUrlResolver;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 按融合方案 fusionType 与路数 N≥2 构建 FFmpeg 滤镜：同层（多路横拼、双路羽化）、跨层（竖拼）、多区域（四路 2×2 宫格，其余路数横拼近似）。
 * HLS 首包就绪后若 FFmpeg 进程异常退出，会向 {@link AnnotationAlarmService} 推送「融合拼接运行故障」告警（管理员可见）。
 */
@Service
public class FusionStitchPreviewServiceImpl implements FusionStitchPreviewService {

    private static final Logger log = LoggerFactory.getLogger(FusionStitchPreviewServiceImpl.class);

    private final PvVideoProperties props;
    private final PvDemoProperties demoProperties;
    private final RtspPreviewService rtspPreviewService;
    private final DistortionRemapSupport distortionRemapSupport;
    private final DistortionGpuCapability distortionGpuCapability;
    private final AnnotationAlarmService annotationAlarmService;

    private final ExecutorService logDrainPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ffmpeg-fusion-log-drain");
        t.setDaemon(true);
        return t;
    });

    /** 每路融合方案独立 FFmpeg 输出，目录名 fusion-plan-{planId} */
    private final Map<Long, PreviewProcess> sessionsByPlanId = new ConcurrentHashMap<>();

    public FusionStitchPreviewServiceImpl(PvVideoProperties props,
                                          PvDemoProperties demoProperties,
                                          RtspPreviewService rtspPreviewService,
                                          DistortionRemapSupport distortionRemapSupport,
                                          DistortionGpuCapability distortionGpuCapability,
                                          AnnotationAlarmService annotationAlarmService) {
        this.props = props;
        this.demoProperties = demoProperties;
        this.rtspPreviewService = rtspPreviewService;
        this.distortionRemapSupport = distortionRemapSupport;
        this.distortionGpuCapability = distortionGpuCapability;
        this.annotationAlarmService = annotationAlarmService;
    }

    @Override
    public synchronized PreviewSessionDTO startFusionStitch(FusionPlan plan, List<VideoDevice> devicesInOrder) {
        Objects.requireNonNull(devicesInOrder, "devicesInOrder");
        if (devicesInOrder.size() < 2) {
            throw new IllegalArgumentException("融合拼接至少需要 2 路摄像机");
        }
        HashSet<Long> uniq = new HashSet<>();
        for (VideoDevice d : devicesInOrder) {
            Objects.requireNonNull(d, "device");
            if (d.getId() == null) {
                throw new IllegalArgumentException("设备须已持久化并具有 ID");
            }
            if (!uniq.add(d.getId())) {
                throw new IllegalArgumentException("须选择不同的摄像机");
            }
        }

        if (plan == null || plan.getId() == null) {
            throw new IllegalArgumentException("融合方案须已保存并具有 ID，才能生成独立全景输出目录");
        }
        final Long planId = plan.getId();
        stopFusionStitch(planId);
        for (VideoDevice d : devicesInOrder) {
            rtspPreviewService.stopHlsPreview(d.getId());
        }

        final int n = devicesInOrder.size();
        final String fusionType = plan != null && plan.getFusionType() != null ? plan.getFusionType().trim() : "";
        final FusionStitchLayout layout = FusionStitchLayout.resolve(fusionType, n);

        List<VideoProbeResult> probes = new ArrayList<>();
        List<Optional<DistortionRemapArtifacts>> remaps = new ArrayList<>();
        List<String> urls = new ArrayList<>();
        List<Integer> fpsBranches = new ArrayList<>();

        for (VideoDevice d : devicesInOrder) {
            VideoProbeResult p = rtspPreviewService.probe(d);
            probes.add(p);
            int w = p.isSuccess() && p.getWidth() != null && p.getWidth() > 0 ? p.getWidth() : 0;
            int h = p.isSuccess() && p.getHeight() != null && p.getHeight() > 0 ? p.getHeight() : 0;
            int[] wh = DistortionRemapSupport.resolvePreferredVideoSize(d, w, h);
            remaps.add(distortionRemapSupport.tryPrepareUndistortMaps(d, wh[0], wh[1]));
            urls.add(PlayUrlResolver.resolveFfmpegInput(d));
            int f = p.isSuccess() && p.getFrameRate() > 0.5 ? (int) Math.round(p.getFrameRate()) : 25;
            fpsBranches.add(f);
        }

        int fpsAll = fpsBranches.stream().mapToInt(Integer::intValue).max().orElse(25);
        int outFps = Math.min(30, Math.max(15, fpsAll));
        String outFpsStr = String.valueOf(outFps);

        int horizontalTileH = toEven(layout.horizontalTargetHeight(n));
        int verticalTileW = toEven(layout.verticalTargetWidth(n));

        List<DistortionRemapArtifacts> remapCleanup = new ArrayList<>();
        for (Optional<DistortionRemapArtifacts> ro : remaps) {
            ro.ifPresent(remapCleanup::add);
        }

        String key = "fusion-plan-" + planId;
        Path root = Paths.get(props.getHlsOutputDir()).toAbsolutePath().normalize();
        Path outDir = root.resolve(key);
        try {
            Files.createDirectories(outDir);
            cleanOldSegments(outDir);
        } catch (Exception e) {
            remapCleanup.forEach(DistortionRemapArtifacts::deleteSilently);
            throw new IllegalStateException("无法创建 HLS 输出目录: " + outDir, e);
        }

        Path playlist = outDir.resolve("index.m3u8");

        List<String> cmd = new ArrayList<>();
        cmd.add(props.getFfmpegPath());
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("warning");
        cmd.add("-fflags");
        cmd.add("+genpts");
        boolean anyRemap = remaps.stream().anyMatch(Optional::isPresent);
        if (anyRemap && demoProperties.isDistortionFfmpegHwaccel()
                && distortionGpuCapability.isAccelerationAvailable()) {
            cmd.add("-hwaccel");
            cmd.add("cuda");
        }

        StringBuilder fc = new StringBuilder();
        int nextInput = 0;

        for (int i = 0; i < n; i++) {
            Optional<DistortionRemapArtifacts> ri = remaps.get(i);
            addFfmpegInput(cmd, urls.get(i));
            int vid = nextInput++;
            if (ri.isPresent()) {
                DistortionRemapArtifacts a = ri.get();
                DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapX(), a.width(), a.height(), fpsAll);
                int mx = nextInput++;
                DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapY(), a.width(), a.height(), fpsAll);
                int my = nextInput++;
                String ud = "ud" + i;
                fc.append(DistortionRemapSupport.remapFilterThreeInputs(vid, mx, my, ud))
                        .append(";[").append(ud).append("]");
            } else {
                fc.append("[").append(vid).append(":v]");
            }
            fc.append(buildScaleToneFps(layout, horizontalTileH, verticalTileW, outFpsStr))
                    .append("[sf").append(i).append("];");
        }

        switch (layout) {
            case HORIZONTAL_FEATHER: {
                VideoProbeResult p0 = probes.get(0);
                VideoProbeResult p1 = probes.get(1);
                int w0 = p0.isSuccess() && p0.getWidth() != null ? p0.getWidth() : 0;
                int h0 = p0.isSuccess() && p0.getHeight() != null ? p0.getHeight() : 0;
                int w1 = p1.isSuccess() && p1.getWidth() != null ? p1.getWidth() : 0;
                int h1 = p1.isSuccess() && p1.getHeight() != null ? p1.getHeight() : 0;
                int sw0 = fusionScaledWidthHintForHeight(w0, h0, 720);
                int sw1 = fusionScaledWidthHintForHeight(w1, h1, 720);
                appendFeatherHorizontalStitch(fc, fusionOverlapPixels(sw0, sw1));
                break;
            }
            case HORIZONTAL:
                appendHstack(fc, n);
                break;
            case VERTICAL:
                appendVstack(fc, n);
                break;
            case GRID_2X2:
                appendGrid2x2FromSf(fc);
                break;
            default:
                throw new IllegalStateException("未知拼接布局");
        }

        cmd.add("-filter_complex");
        cmd.add(fc.toString());
        cmd.add("-map");
        cmd.add("[outv]");
        cmd.add("-an");
        cmd.add("-c:v");
        cmd.add("libx264");
        cmd.add("-preset");
        cmd.add("fast");
        cmd.add("-tune");
        cmd.add("zerolatency");
        cmd.add("-crf");
        cmd.add("20");
        cmd.add("-pix_fmt");
        cmd.add("yuv420p");
        int segSec = Math.max(1, props.getHlsTimeSeconds());
        int gop = outFps * segSec;
        cmd.add("-g");
        cmd.add(String.valueOf(gop));
        cmd.add("-keyint_min");
        cmd.add(String.valueOf(gop));
        cmd.add("-sc_threshold");
        cmd.add("0");
        cmd.add("-bf");
        cmd.add("0");
        cmd.add("-avoid_negative_ts");
        cmd.add("make_zero");
        cmd.add("-f");
        cmd.add("hls");
        cmd.add("-hls_time");
        cmd.add(String.valueOf(segSec));
        cmd.add("-hls_list_size");
        cmd.add(String.valueOf(props.getHlsListSize()));
        cmd.add("-hls_flags");
        cmd.add("delete_segments+append_list+omit_endlist+program_date_time");
        cmd.add("-hls_segment_filename");
        cmd.add(outDir.resolve("segment_%03d.ts").toString());
        cmd.add(playlist.toString());

        String fusionPlanName = plan.getPlanName();
        String fusionTypeLabel = plan.getFusionType() != null ? plan.getFusionType().trim() : "—";
        String deviceSummary = buildDeviceSummary(devicesInOrder);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        try {
            Process process = pb.start();
            PreviewProcess pp = new PreviewProcess(process, outDir, key, remapCleanup,
                    planId, fusionPlanName, fusionTypeLabel, deviceSummary);
            sessionsByPlanId.put(planId, pp);
            drainLines(process, pp);
            watchExit(process, pp);
            long playlistWaitMs = Math.max(35_000L, (long) props.getRtspTimeoutMs() * 2L + 15_000L);
            try {
                HlsPlaylistAwait.awaitFirstPlaylist(playlist, process, playlistWaitMs);
            } catch (RuntimeException ex) {
                sessionsByPlanId.remove(planId, pp);
                pp.destroy();
                throw ex;
            }
            pp.markPlaylistPublished();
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
            remapCleanup.forEach(DistortionRemapArtifacts::deleteSilently);
            throw e;
        } catch (Exception e) {
            remapCleanup.forEach(DistortionRemapArtifacts::deleteSilently);
            throw new IllegalStateException("启动 FFmpeg 融合拼接失败，请确认已安装 FFmpeg 且各路源流可达: " + e.getMessage(), e);
        }
    }

    private enum FusionStitchLayout {
        HORIZONTAL_FEATHER,
        HORIZONTAL,
        VERTICAL,
        GRID_2X2;

        static FusionStitchLayout resolve(String fusionType, int n) {
            String ft = fusionType == null ? "" : fusionType;
            if (ft.contains("跨层")) {
                return VERTICAL;
            }
            if (ft.contains("多区域")) {
                if (n == 4) {
                    return GRID_2X2;
                }
                return HORIZONTAL;
            }
            if (n == 2) {
                return HORIZONTAL_FEATHER;
            }
            return HORIZONTAL;
        }

        int horizontalTargetHeight(int n) {
            if (this == HORIZONTAL_FEATHER) {
                return 720;
            }
            if (this == GRID_2X2) {
                return 540;
            }
            return Math.max(180, Math.min(720, 1440 / Math.max(2, n)));
        }

        int verticalTargetWidth(int n) {
            return Math.max(480, Math.min(1280, 1920 / Math.max(2, n)));
        }
    }

    private static int toEven(int x) {
        return Math.max(2, (x / 2) * 2);
    }

    private static String buildScaleToneFps(FusionStitchLayout layout, int horizontalTileH, int verticalTileW, String outFpsStr) {
        String core = "setpts=PTS-STARTPTS,format=yuv420p,setsar=1,histeq=strength=0.08,fps=fps="
                + outFpsStr + ":round=near";
        if (layout == FusionStitchLayout.VERTICAL) {
            return "scale=" + verticalTileW + ":-2:flags=lanczos+accurate_rnd," + core;
        }
        if (layout == FusionStitchLayout.GRID_2X2) {
            return "scale=-2:540:flags=lanczos+accurate_rnd," + core;
        }
        return "scale=-2:" + horizontalTileH + ":flags=lanczos+accurate_rnd," + core;
    }

    private static void appendHstack(StringBuilder fc, int n) {
        for (int i = 0; i < n; i++) {
            fc.append("[sf").append(i).append("]");
        }
        fc.append("hstack=inputs=").append(n).append("[outv]");
    }

    private static void appendVstack(StringBuilder fc, int n) {
        for (int i = 0; i < n; i++) {
            fc.append("[sf").append(i).append("]");
        }
        fc.append("vstack=inputs=").append(n).append("[outv]");
    }

    private static void appendGrid2x2FromSf(StringBuilder fc) {
        for (int i = 0; i < 4; i++) {
            fc.append("[sf").append(i)
                    .append("]scale=960:540:force_original_aspect_ratio=decrease,pad=960:540:(ow-iw)/2:(oh-ih)/2[c")
                    .append(i).append("];");
        }
        fc.append("[c0][c1][c2][c3]xstack=inputs=4:layout=0_0|w0_0|0_h0|w0_h0[outv]");
    }

    private static int fusionScaledWidthHintForHeight(int srcW, int srcH, int outH) {
        if (srcW > 0 && srcH > 0 && outH > 0) {
            return (int) Math.round((double) outH * (double) srcW / (double) srcH);
        }
        return 1280;
    }

    private static int fusionOverlapPixels(int scaledW1, int scaledW2) {
        int m = Math.min(scaledW1, scaledW2);
        int o = Math.min(120, Math.max(16, m / 8));
        o = (o / 2) * 2;
        if (o >= scaledW1 - 8) {
            o = Math.max(8, ((scaledW1 / 4) / 2) * 2);
        }
        if (o >= scaledW2 - 8) {
            o = Math.min(o, Math.max(8, ((scaledW2 / 4) / 2) * 2));
        }
        return Math.max(8, o);
    }

    private static void appendFeatherHorizontalStitch(StringBuilder fc, int overlapO) {
        int o = Math.max(8, overlapO);
        fc.append("[sf0]split=2[f0a][f0b];");
        fc.append("[f0a]crop=w=iw-").append(o).append(":h=ih:x=0:y=0[fs_left];");
        fc.append("[f0b]crop=w=").append(o).append(":h=ih:x=iw-").append(o).append(":y=0[fs_lo];");
        fc.append("[sf1]split=2[f1a][f1b];");
        fc.append("[f1a]crop=w=").append(o).append(":h=ih:x=0:y=0[fs_ro];");
        fc.append("[f1b]crop=w=iw-").append(o).append(":h=ih:x=").append(o).append(":y=0[fs_right];");
        fc.append("[fs_lo][fs_ro]blend=all_expr='A*(1-X/W)+B*(X/W)'[fs_mid];");
        fc.append("[fs_left][fs_mid][fs_right]hstack=inputs=3[outv]");
    }

    private void addFfmpegInput(List<String> cmd, String mediaUrl) {
        String ioTimeoutUs = String.valueOf(props.getRtspTimeoutMs() * 1000L);
        if (PlayUrlResolver.isRtspUrl(mediaUrl)) {
            cmd.add("-rtsp_transport");
            cmd.add("tcp");
            cmd.add("-timeout");
            cmd.add(ioTimeoutUs);
        } else {
            cmd.add("-rw_timeout");
            cmd.add(ioTimeoutUs);
        }
        cmd.add("-i");
        cmd.add(mediaUrl);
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

    private void drainLines(Process process, PreviewProcess pp) {
        logDrainPool.execute(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (pp != null) {
                        pp.appendLogLine(line);
                    }
                    log.debug("[ffmpeg fusion-stitch] {}", line);
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void watchExit(Process process, PreviewProcess pp) {
        logDrainPool.execute(() -> {
            int exitCode = -999;
            try {
                exitCode = process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            try {
                if (!pp.isShutdownInitiated() && pp.isPlaylistPublished()) {
                    pushFusionRuntimeFaultAlarm(pp, exitCode);
                }
            } catch (Exception ex) {
                log.warn("推送融合拼接运行期告警失败", ex);
            } finally {
                synchronized (FusionStitchPreviewServiceImpl.this) {
                    Long fid = pp.getFusionPlanId();
                    if (fid != null) {
                        PreviewProcess inMap = sessionsByPlanId.get(fid);
                        if (inMap != null && inMap.process == process) {
                            sessionsByPlanId.remove(fid, inMap);
                        }
                    }
                    pp.destroy();
                }
            }
        });
    }

    @Override
    public synchronized void stopFusionStitch() {
        for (PreviewProcess p : new ArrayList<>(sessionsByPlanId.values())) {
            p.destroy();
        }
        sessionsByPlanId.clear();
    }

    @Override
    public synchronized void stopFusionStitch(Long fusionPlanId) {
        if (fusionPlanId == null) {
            return;
        }
        PreviewProcess pp = sessionsByPlanId.remove(fusionPlanId);
        if (pp != null) {
            pp.destroy();
        }
    }

    @Override
    public synchronized PreviewSessionDTO getFusionStitchStatus(Long fusionPlanId) {
        if (fusionPlanId == null) {
            return PreviewSessionDTO.builder().running(false).build();
        }
        PreviewProcess pp = sessionsByPlanId.get(fusionPlanId);
        if (pp == null || pp.isShutdownInitiated()) {
            return PreviewSessionDTO.builder().running(false).build();
        }
        try {
            if (!pp.process.isAlive()) {
                return PreviewSessionDTO.builder().running(false).build();
            }
        } catch (Exception e) {
            return PreviewSessionDTO.builder().running(false).build();
        }
        if (!pp.isPlaylistPublished()) {
            return PreviewSessionDTO.builder().running(false).build();
        }
        String base = props.getPublicBaseUrl().replaceAll("/$", "");
        String key = pp.getStreamKey();
        String path = "/media/hls/" + key + "/index.m3u8";
        return PreviewSessionDTO.builder()
                .running(true)
                .streamKey(key)
                .hlsPath(path)
                .hlsUrl(base + path)
                .pid(String.valueOf(pp.process.pid()))
                .build();
    }

    @Override
    public synchronized List<FusionPanoramaSessionDTO> listRunningFusionPanoramas() {
        List<FusionPanoramaSessionDTO> list = new ArrayList<>();
        String base = props.getPublicBaseUrl().replaceAll("/$", "");
        for (Map.Entry<Long, PreviewProcess> e : sessionsByPlanId.entrySet()) {
            PreviewProcess pp = e.getValue();
            if (pp == null || pp.isShutdownInitiated()) {
                continue;
            }
            try {
                if (!pp.process.isAlive() || !pp.isPlaylistPublished()) {
                    continue;
                }
            } catch (Exception ignored) {
                continue;
            }
            String key = pp.getStreamKey();
            String path = "/media/hls/" + key + "/index.m3u8";
            list.add(FusionPanoramaSessionDTO.builder()
                    .fusionPlanId(e.getKey())
                    .planName(pp.getFusionPlanName())
                    .streamKey(key)
                    .hlsUrl(base + path)
                    .running(true)
                    .build());
        }
        return list;
    }

    @PreDestroy
    public void shutdown() {
        stopFusionStitch();
        logDrainPool.shutdown();
        try {
            logDrainPool.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String buildDeviceSummary(List<VideoDevice> devices) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < devices.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            VideoDevice d = devices.get(i);
            String n = d.getDeviceName() != null ? d.getDeviceName() : "摄像机";
            sb.append(n).append("(ID=").append(d.getId()).append(")");
        }
        return sb.toString();
    }

    private void pushFusionRuntimeFaultAlarm(PreviewProcess pp, int exitCode) {
        AlarmEvent alarm = new AlarmEvent();
        alarm.setAlarmType("融合拼接运行故障");
        alarm.setAlarmLevel("ERROR");
        alarm.setAlarmSource("视频融合拼接");
        alarm.setAssociatedDeviceId(pp.getStreamKey());
        alarm.setAlarmTime(LocalDateTime.now());
        alarm.setStatus("未确认");
        alarm.setSpaceLabel("融合输出 HLS");
        alarm.setNormX(0.5);
        alarm.setNormY(0.5);
        String planPart = pp.getFusionPlanName() != null ? pp.getFusionPlanName() : "—";
        Long pid = null;
        try {
            pid = pp.process.pid();
        } catch (Exception ignored) {
            /* */
        }
        String tail = pp.getLogTail();
        String tailBlock = "";
        if (tail != null && !tail.isBlank()) {
            String t = tail.length() > 1800 ? tail.substring(tail.length() - 1800) : tail;
            tailBlock = "\nFFmpeg 近期输出（截断）：\n" + t;
        }
        String idPart = pp.getFusionPlanId() != null ? String.valueOf(pp.getFusionPlanId()) : "—";
        String head = String.format(Locale.SIMPLIFIED_CHINESE,
                "融合拼接 FFmpeg 进程在运行中异常结束，HLS 输出可能中断。"
                        + " 方案「%s」(方案ID=%s)，融合类型：%s；参与摄像机：%s；流标识=%s；退出码=%d；进程号=%s。",
                planPart, idPart,
                pp.getFusionTypeLabel() != null ? pp.getFusionTypeLabel() : "—",
                pp.getDeviceSummary() != null ? pp.getDeviceSummary() : "—",
                pp.getStreamKey(),
                exitCode,
                pid != null ? String.valueOf(pid) : "—");
        alarm.setAlarmContent(head + tailBlock);
        annotationAlarmService.receiveExternalAlarm(alarm);
    }

    private static final class PreviewProcess {
        private static final int LOG_TAIL_MAX_CHARS = 4000;

        final Process process;
        final Path outputDir;
        final String streamKey;
        final List<DistortionRemapArtifacts> remapArtifacts;
        final Long fusionPlanId;
        final String fusionPlanName;
        final String fusionTypeLabel;
        final String deviceSummary;
        private final StringBuilder logTail = new StringBuilder();
        private volatile boolean shutdownInitiated;
        private volatile boolean playlistPublished;

        PreviewProcess(Process process, Path outputDir, String streamKey,
                       List<DistortionRemapArtifacts> remapArtifacts,
                       Long fusionPlanId, String fusionPlanName, String fusionTypeLabel, String deviceSummary) {
            this.process = process;
            this.outputDir = outputDir;
            this.streamKey = streamKey;
            this.remapArtifacts = remapArtifacts != null ? remapArtifacts : List.of();
            this.fusionPlanId = fusionPlanId;
            this.fusionPlanName = fusionPlanName;
            this.fusionTypeLabel = fusionTypeLabel;
            this.deviceSummary = deviceSummary;
        }

        boolean isShutdownInitiated() {
            return shutdownInitiated;
        }

        void markPlaylistPublished() {
            playlistPublished = true;
        }

        boolean isPlaylistPublished() {
            return playlistPublished;
        }

        String getStreamKey() {
            return streamKey;
        }

        Long getFusionPlanId() {
            return fusionPlanId;
        }

        String getFusionPlanName() {
            return fusionPlanName;
        }

        String getFusionTypeLabel() {
            return fusionTypeLabel;
        }

        String getDeviceSummary() {
            return deviceSummary;
        }

        void appendLogLine(String line) {
            if (line == null || line.isEmpty()) {
                return;
            }
            synchronized (logTail) {
                if (logTail.length() > 0) {
                    logTail.append('\n');
                }
                logTail.append(line);
                if (logTail.length() > LOG_TAIL_MAX_CHARS) {
                    logTail.delete(0, logTail.length() - LOG_TAIL_MAX_CHARS);
                }
            }
        }

        String getLogTail() {
            synchronized (logTail) {
                return logTail.length() == 0 ? "" : logTail.toString();
            }
        }

        void destroy() {
            shutdownInitiated = true;
            try {
                process.destroy();
                if (process.isAlive()) {
                    Thread.sleep(300);
                }
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            } catch (Exception ignored) {
            }
            for (DistortionRemapArtifacts a : remapArtifacts) {
                a.deleteSilently();
            }
        }
    }
}
