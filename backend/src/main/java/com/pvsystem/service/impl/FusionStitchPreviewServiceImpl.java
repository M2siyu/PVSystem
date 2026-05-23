package com.pvsystem.service.impl;

import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.FusionStitchHorizonTuning;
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
import com.pvsystem.util.RemoteHlsPlaylistAwait;
import com.pvsystem.util.ZlmPlaybackUrls;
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
 * 横/竖/宫格在 hstack/vstack/xstack 前对各路做 fps 锁帧（可配置），与双路羽化一致，减轻「某一路停住、交替掉队」。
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
    public synchronized PreviewSessionDTO startFusionStitch(FusionPlan plan, List<VideoDevice> devicesInOrder,
                                                              FusionStitchHorizonTuning horizonTuning) {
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
        FusionStitchHorizonTuning stitchTuning = horizonTuning != null
                ? horizonTuning
                : FusionStitchHorizonTuning.merge(null, props);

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
            int f = p.isSuccess() && p.getFrameRate() > 0.5 ? (int) Math.floor(p.getFrameRate()) : 25;
            fpsBranches.add(f);
        }

        // 统一输出帧率：以各路探测下限为基准，减安全余量并受 max-fusion-output-fps 约束（仍绝不抬到 maxF）。
        int minF = fpsBranches.stream().mapToInt(Integer::intValue).min().orElse(25);
        PvVideoProperties.FusionStitch fsCfg = props.getFusionStitch();
        int margin = Math.max(0, Math.min(15, fsCfg.getOutputFpsSafetyMargin()));
        int minAdj = Math.max(1, minF - margin);
        int hardCap = fsCfg.getMaxFusionOutputFps();
        if (hardCap < 8) {
            hardCap = 30;
        }
        hardCap = Math.min(30, hardCap);
        int outFps = Math.min(hardCap, Math.max(8, minAdj));
        // 多路拼接时压低 CFR，减轻算力与「元数据帧率高于实际送帧」时的 fps 重复帧、单路似停住
        if (n >= 4) {
            outFps = Math.min(outFps, 16);
        } else if (n >= 2) {
            outFps = Math.min(outFps, 18);
        }
        final boolean perBranchFps = fsCfg.isPerBranchFpsBeforeStack();
        int mapHead = Math.max(0, Math.min(15, fsCfg.getRemapMapFpsHeadroom()));
        String outFpsStr = String.valueOf(outFps);

        int horizontalTileH = toEven(layout.horizontalTargetHeight(n));
        int verticalTileW = toEven(layout.verticalTargetWidth(n));

        List<DistortionRemapArtifacts> remapCleanup = new ArrayList<>();
        for (Optional<DistortionRemapArtifacts> ro : remaps) {
            ro.ifPresent(remapCleanup::add);
        }

        String key = ZlmPlaybackUrls.fusionStreamKey(planId);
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
        cmd.add("-nostdin");
        cmd.add("-loglevel");
        cmd.add("warning");
        cmd.add("-err_detect");
        cmd.add("ignore_err");
        cmd.add("-fflags");
        cmd.add("+genpts+discardcorrupt+igndts+nobuffer");
        // 多路输入交错上限，避免某一路 demux 积压过久导致 hstack 侧长期复用旧帧
        cmd.add("-max_interleave_delta");
        cmd.add("0");
        boolean anyRemap = remaps.stream().anyMatch(Optional::isPresent);
        if (anyRemap && demoProperties.isDistortionFfmpegHwaccel()
                && distortionGpuCapability.isAccelerationAvailable()) {
            cmd.add("-hwaccel");
            cmd.add("cuda");
        }
        int fctRaw = props.getFusionStitch().getFilterComplexThreads();
        int fctFloor = Math.min(4, Math.max(2, n));
        int fct = fctRaw <= 0
                ? Math.min(16, Math.max(fctFloor, Runtime.getRuntime().availableProcessors()))
                : Math.max(fctFloor, Math.min(16, fctRaw));
        cmd.add("-filter_complex_threads");
        cmd.add(String.valueOf(fct));

        StringBuilder fc = new StringBuilder();
        int nextInput = 0;

        for (int i = 0; i < n; i++) {
            Optional<DistortionRemapArtifacts> ri = remaps.get(i);
            addFfmpegInput(cmd, urls.get(i));
            int vid = nextInput++;
            if (ri.isPresent()) {
                DistortionRemapArtifacts a = ri.get();
                int mapHz = Math.max(fpsBranches.get(i), outFps + mapHead);
                DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapX(), a.width(), a.height(), mapHz);
                int mx = nextInput++;
                DistortionRemapSupport.appendLoopingRawMapInputs(cmd, a.mapY(), a.width(), a.height(), mapHz);
                int my = nextInput++;
                String ud = "ud" + i;
                fc.append(DistortionRemapSupport.remapFilterThreeInputs(vid, mx, my, ud))
                        .append(";[").append(ud).append("]");
            } else {
                fc.append("[").append(vid).append(":v]");
            }
            fc.append(buildPrestackScaleTone(layout, horizontalTileH, verticalTileW, fpsBranches.get(i)))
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
                int tileW0 = toEven(fusionScaledWidthHintForHeight(w0, h0, horizontalTileH));
                int tileW1 = toEven(fusionScaledWidthHintForHeight(w1, h1, horizontalTileH));
                int lt = stitchTuning.getLeftTrimPixels();
                int rt = stitchTuning.getRightTrimPixels();
                lt = Math.min(lt, Math.max(0, tileW0 - 64));
                rt = Math.min(rt, Math.max(0, tileW1 - 64));
                lt = (lt / 2) * 2;
                rt = (rt / 2) * 2;
                int eff0 = Math.max(32, tileW0 - lt);
                int eff1 = Math.max(32, tileW1 - rt);
                int overlapAuto = fusionOverlapPixels(eff0, eff1, fsCfg);
                Integer userOv = stitchTuning.getOverlapPixels();
                int o = userOv != null ? clampFeatherOverlap(userOv, eff0, eff1) : overlapAuto;
                log.info("fusion stitch feather: tuning={}, effWxH=({},{}), overlap={} (auto would be {})",
                        stitchTuning, eff0, eff1, o, overlapAuto);
                appendFeatherHorizontalInputs(fc, lt, rt, stitchTuning.getLeftRotateDegrees(),
                        stitchTuning.getRightRotateDegrees(), horizontalTileH, tileW0, tileW1);
                String inLeft = resolveFeatherLeftInputLabel(lt, stitchTuning.getLeftRotateDegrees());
                String inRight = resolveFeatherRightInputLabel(rt, stitchTuning.getRightRotateDegrees());
                // 左右路实际帧率或 rotate 后时间基不一致时，羽化链会长期复用较「慢」一侧的帧，观感为「有一路停住」；
                // 在羽化前对两侧对称锁同一 fps，再交给末端 appendStitchedCfrNormalize 统一时间基。
                fc.append("[").append(inLeft).append("]fps=fps=").append(outFpsStr)
                        .append(":round=near[fthL];");
                fc.append("[").append(inRight).append("]fps=fps=").append(outFpsStr)
                        .append(":round=near[fthR];");
                appendFeatherHorizontalStitch(fc, o, "fthL", "fthR",
                        fsCfg.getFeatherBlendPlateauLow(), fsCfg.getFeatherBlendPlateauHigh());
                break;
            }
            case HORIZONTAL:
                if (perBranchFps) {
                    appendPerBranchFpsBeforeStack(fc, n, outFpsStr);
                }
                appendHstack(fc, n, perBranchFps);
                break;
            case VERTICAL:
                if (perBranchFps) {
                    appendPerBranchFpsBeforeStack(fc, n, outFpsStr);
                }
                appendVstack(fc, n, perBranchFps);
                break;
            case GRID_2X2:
                if (perBranchFps) {
                    appendPerBranchFpsBeforeStack(fc, n, outFpsStr);
                }
                appendGrid2x2FromSf(fc, perBranchFps);
                break;
            default:
                throw new IllegalStateException("未知拼接布局");
        }

        // 横/竖/宫格在拼接前已做分路 fps（可配置）；羽化在 fthL/fthR 已锁帧。末端再 CFR 统一时间基与 x264。
        appendStitchedCfrNormalize(fc, outFpsStr);

        cmd.add("-filter_complex");
        cmd.add(fc.toString());
        cmd.add("-map");
        cmd.add("[foutv]");
        cmd.add("-an");
        cmd.add("-flush_packets");
        cmd.add("1");
        cmd.add("-threads");
        cmd.add(String.valueOf(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))));
        cmd.add("-max_muxing_queue_size");
        cmd.add("4096");
        cmd.add("-c:v");
        cmd.add("libx264");
        // 多路拼接 + 滤镜较重：veryfast 较 fast 更不易掉帧；zerolatency 在实时高负载下易码控不稳导致花屏/卡顿
        cmd.add("-preset");
        cmd.add("veryfast");
        cmd.add("-crf");
        cmd.add("22");
        cmd.add("-pix_fmt");
        cmd.add("yuv420p");
        int segSec = Math.max(1, props.getHlsTimeSeconds());
        // 三路及以上时略增片长，降低 m3u8 刷新与追 live 边缘时的卡顿概率（GOP 同步拉长）
        if (n >= 3) {
            segSec = Math.max(segSec, 3);
        }
        int gop = outFps * segSec;
        cmd.add("-g");
        cmd.add(String.valueOf(gop));
        cmd.add("-keyint_min");
        cmd.add(String.valueOf(gop));
        cmd.add("-sc_threshold");
        cmd.add("0");
        cmd.add("-bf");
        cmd.add("0");
        cmd.add("-x264-params");
        // rc-lookahead=0 / sliced-threads 降低实时多路滤镜+x264 的 CPU 与帧排队，减轻「整幅停顿、块效应花屏」
        cmd.add("repeat-headers=1:rc-lookahead=0:sliced-threads=1");
        cmd.add("-avoid_negative_ts");
        cmd.add("make_zero");

        int fusionListSize = Math.max(props.getHlsListSize(), 18);
        int deleteHold = Math.max(8, Math.min(24, fusionListSize / 2));
        boolean zlmTee = props.getMediaServer().isEnabled();

        if (zlmTee) {
            String rtmpTarget = ZlmPlaybackUrls.rtmpPublishForStream(props, key);
            String hlsBranch = String.format(Locale.ROOT,
                    "[f=hls:hls_time=%d:hls_list_size=%d:hls_delete_threshold=%d:"
                            + "hls_flags=delete_segments+append_list+omit_endlist+program_date_time+independent_segments:"
                            + "hls_segment_filename=segment_%%09d.ts]index.m3u8",
                    segSec, fusionListSize, deleteHold);
            String teeSpec = hlsBranch + "|[f=flv]" + rtmpTarget;
            cmd.add("-f");
            cmd.add("tee");
            // RTMP 侧短暂阻塞时，无 fifo 的 tee 会反压整条图，本地 HLS 与浏览器预览一起卡死；fifo 加大队列作软隔离（FFmpeg 4.4+）
            cmd.add("-use_fifo");
            cmd.add("1");
            // 勿加 overflow_action：Windows 自带/部分 4.x 构建的 fifo 不支持，会导致 tee 写头失败（Option not found）
            cmd.add("-fifo_options");
            cmd.add("queue_size=512");
            cmd.add(teeSpec);
        } else {
            cmd.add("-f");
            cmd.add("hls");
            cmd.add("-hls_time");
            cmd.add(String.valueOf(segSec));
            cmd.add("-hls_list_size");
            cmd.add(String.valueOf(fusionListSize));
            cmd.add("-hls_delete_threshold");
            cmd.add(String.valueOf(deleteHold));
            cmd.add("-hls_flags");
            cmd.add("delete_segments+append_list+omit_endlist+program_date_time+independent_segments");
            cmd.add("-hls_segment_filename");
            cmd.add(outDir.resolve("segment_%09d.ts").toString());
            cmd.add(playlist.toString());
        }

        String fusionPlanName = plan.getPlanName();
        String fusionTypeLabel = plan.getFusionType() != null ? plan.getFusionType().trim() : "—";
        String deviceSummary = buildDeviceSummary(devicesInOrder);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        if (zlmTee) {
            pb.directory(outDir.toFile());
        }
        try {
            Process process = pb.start();
            PreviewProcess pp = new PreviewProcess(process, outDir, key, remapCleanup,
                    planId, fusionPlanName, fusionTypeLabel, deviceSummary,
                    cmd, zlmTee ? outDir : null);
            sessionsByPlanId.put(planId, pp);
            drainLines(process, pp);
            watchExit(process, pp);
            long playlistWaitMs = Math.max(35_000L, (long) props.getRtspTimeoutMs() * 2L + 15_000L);
            ZlmPlaybackUrls.PreviewUrls zlmUrls = zlmTee ? ZlmPlaybackUrls.buildZlmPlayback(props, key) : null;
            try {
                long deadline = System.currentTimeMillis() + playlistWaitMs;
                HlsPlaylistAwait.awaitPlaylistUntilDeadline(playlist, process, deadline);
                HlsPlaylistAwait.awaitTransportStreamUntilDeadline(outDir, process, deadline);
                if (zlmTee && zlmUrls != null) {
                    RemoteHlsPlaylistAwait.awaitFirstPlaylist(ZlmPlaybackUrls.buildZlmHlsPollUrl(props, key), process, playlistWaitMs);
                }
            } catch (RuntimeException ex) {
                sessionsByPlanId.remove(planId, pp);
                pp.destroy();
                throw ex;
            }
            pp.markPlaylistPublished();
            startSegmentWatchdog(pp, segSec);
            String base = props.getPublicBaseUrl().replaceAll("/$", "");
            String path = "/media/hls/" + key + "/index.m3u8";
            List<Long> remapDeviceIds = new ArrayList<>();
            List<Long> passthroughDeviceIds = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Long did = devicesInOrder.get(i).getId();
                if (remaps.get(i).isPresent()) {
                    remapDeviceIds.add(did);
                } else {
                    passthroughDeviceIds.add(did);
                }
            }
            PreviewSessionDTO.PreviewSessionDTOBuilder sessionBuilder = PreviewSessionDTO.builder()
                    .running(true)
                    .streamKey(key)
                    .hlsPath(path)
                    .pid(String.valueOf(process.pid()))
                    .distortionRemapDeviceIds(remapDeviceIds)
                    .distortionPassthroughDeviceIds(passthroughDeviceIds)
                    .distortionRemapSummary(buildDistortionRemapSummary(remapDeviceIds, passthroughDeviceIds));
            if (zlmTee && zlmUrls != null) {
                sessionBuilder.hlsUrl(zlmUrls.hlsUrl());
            } else {
                sessionBuilder.hlsUrl(base + path);
            }
            return sessionBuilder.build();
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

    /**
     * 拼接前 scale + 像素格式归一 + 合成确定性 PTS。
     * 用 settb=1/probedFps + setpts=N 将每帧 PTS 覆写为 0, 1/fps, 2/fps, ...，
     * 完全脱离网络到达时刻，使下游 fps 滤镜的帧选择变为纯确定性，
     * 消除「一路网络抖动稍大 → fps 重复选同帧 → 固定单侧卡顿」。
     */
    private static String buildPrestackScaleTone(FusionStitchLayout layout, int horizontalTileH, int verticalTileW,
                                                 int branchFps) {
        String scaleFlags = layout == FusionStitchLayout.HORIZONTAL_FEATHER ? "bilinear" : "fast_bilinear";
        int synthFps = Math.max(10, branchFps);
        String core = "format=yuv420p,setsar=1,settb=1/" + synthFps + ",setpts=N";
        if (layout == FusionStitchLayout.VERTICAL) {
            return "scale=" + verticalTileW + ":-2:flags=" + scaleFlags + "," + core;
        }
        if (layout == FusionStitchLayout.GRID_2X2) {
            return "scale=-2:540:flags=" + scaleFlags + "," + core;
        }
        return "scale=-2:" + horizontalTileH + ":flags=" + scaleFlags + "," + core;
    }

    /**
     * hstack / vstack / 羽化链末端：重建时间戳为干净的 CFR 序列供 x264 编码。
     * 各路已在分路 fps 锁帧，此处不再重复 fps（双重 fps 在并行线程下会因微抖动额外复制/丢帧），
     * 仅做 settb + setpts=N 将 PTS 写为 0, 1, 2, ... （1/outFps 时基）。
     */
    private static void appendStitchedCfrNormalize(StringBuilder fc, String outFpsStr) {
        fc.append(";[outv]format=yuv420p,setsar=1,")
                .append("settb=1/").append(outFpsStr)
                .append(",setpts=N/").append(outFpsStr).append("/TB[foutv]");
    }

    /**
     * 横/竖/宫格拼接前：各路锁到同一 CFR，避免 hstack/vstack/xstack 因慢一路长期停格。
     */
    private static void appendPerBranchFpsBeforeStack(StringBuilder fc, int n, String outFpsStr) {
        for (int i = 0; i < n; i++) {
            fc.append("[sf").append(i).append("]fps=fps=").append(outFpsStr)
                    .append(":round=near[sf").append(i).append("f];");
        }
    }

    private static String stackBranchLabel(int index, boolean perBranchFps) {
        return perBranchFps ? "sf" + index + "f" : "sf" + index;
    }

    private static void appendHstack(StringBuilder fc, int n, boolean perBranchFps) {
        for (int i = 0; i < n; i++) {
            fc.append("[").append(stackBranchLabel(i, perBranchFps)).append("]");
        }
        fc.append("hstack=inputs=").append(n).append("[outv]");
    }

    private static void appendVstack(StringBuilder fc, int n, boolean perBranchFps) {
        for (int i = 0; i < n; i++) {
            fc.append("[").append(stackBranchLabel(i, perBranchFps)).append("]");
        }
        fc.append("vstack=inputs=").append(n).append("[outv]");
    }

    private static void appendGrid2x2FromSf(StringBuilder fc, boolean perBranchFps) {
        for (int i = 0; i < 4; i++) {
            fc.append("[").append(stackBranchLabel(i, perBranchFps))
                    .append("]scale=960:540:force_original_aspect_ratio=decrease:flags=fast_bilinear,pad=960:540:(ow-iw)/2:(oh-ih)/2[c")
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

    private static int fusionOverlapPixels(int scaledW1, int scaledW2, PvVideoProperties.FusionStitch fs) {
        PvVideoProperties.FusionStitch cfg = fs != null ? fs : new PvVideoProperties.FusionStitch();
        int div = Math.max(6, cfg.getAutoOverlapWidthDivisor());
        int oMin = Math.max(8, toEven(cfg.getAutoOverlapMinPixels()));
        int oMax = Math.max(oMin, toEven(cfg.getAutoOverlapMaxPixels()));
        int m = Math.min(scaledW1, scaledW2);
        int o = Math.min(oMax, Math.max(oMin, m / div));
        o = (o / 2) * 2;
        if (o >= scaledW1 - 8) {
            o = Math.max(8, ((scaledW1 / 4) / 2) * 2);
        }
        if (o >= scaledW2 - 8) {
            o = Math.min(o, Math.max(8, ((scaledW2 / 4) / 2) * 2));
        }
        return Math.max(8, o);
    }

    private static String resolveFeatherLeftInputLabel(int leftTrim, double leftRotateDeg) {
        boolean rot = Math.abs(leftRotateDeg) > 1e-6;
        if (rot && leftTrim > 0) {
            return "fs0pre";
        }
        if (rot) {
            return "fs0sc";
        }
        if (leftTrim > 0) {
            return "fs0pre";
        }
        return "sf0";
    }

    private static String resolveFeatherRightInputLabel(int rightTrim, double rightRotateDeg) {
        boolean rot = Math.abs(rightRotateDeg) > 1e-6;
        if (rot && rightTrim > 0) {
            return "fs1pre";
        }
        if (rot) {
            return "fs1sc";
        }
        if (rightTrim > 0) {
            return "fs1pre";
        }
        return "sf1";
    }

    /**
     * 同分辨率 rotate 后，四角黑边内可保留的最大轴对齐矩形（中心裁切）的偶数像素参数；
     * 若无法安全裁切则返回 null，由调用方退回仅 rotate+scale。
     */
    private static int[] innerRectCropAfterRotateEven(int frameW, int frameH, double rotateDeg) {
        double a = Math.abs(Math.toRadians(rotateDeg));
        if (a < 1e-6) {
            return null;
        }
        double c = Math.cos(a);
        double s = Math.sin(a);
        int cropW = (int) Math.floor(frameW * c - frameH * s);
        int cropH = (int) Math.floor(frameH * c - frameW * s);
        cropW = toEven(Math.max(2, cropW));
        cropH = toEven(Math.max(2, cropH));
        if (cropW < 32 || cropH < 32 || cropW >= frameW || cropH >= frameH) {
            return null;
        }
        int x = ((frameW - cropW) / 2 / 2) * 2;
        int y = ((frameH - cropH) / 2 / 2) * 2;
        x = Math.max(0, Math.min(x, frameW - cropW));
        y = Math.max(0, Math.min(y, frameH - cropH));
        x = (x / 2) * 2;
        y = (y / 2) * 2;
        if (x + cropW > frameW || y + cropH > frameH) {
            return null;
        }
        return new int[]{cropW, cropH, x, y};
    }

    /**
     * 在羽化拼接前对缩放后的 sf0/sf1 做左路旋转与右裁、右路旋转与左裁。
     * 旋转使用 ow=iw、oh=ih 与输入同分辨率，避免 hypot 扩画布再 scale 导致单路宽度变化、进而改变全景输出尺寸；
     * 旋转后先裁掉四角黑边（最大内接轴对齐矩形），再 scale 回与旋转前一致的 tile 宽高，使画面铺满并与羽化宽度预估一致。
     */
    private static void appendFeatherHorizontalInputs(StringBuilder fc, int leftTrim, int rightTrim,
                                                      double leftRotateDeg, double rightRotateDeg,
                                                      int horizontalTileH, int leftTileW, int rightTileW) {
        String leftBase = "sf0";
        if (Math.abs(leftRotateDeg) > 1e-6) {
            double rad = Math.toRadians(leftRotateDeg);
            fc.append(String.format(Locale.ROOT,
                    "[%s]rotate=%f:fillcolor=black:ow=iw:oh=ih[fs0rot];",
                    leftBase, rad));
            int[] inner = innerRectCropAfterRotateEven(leftTileW, horizontalTileH, leftRotateDeg);
            if (inner != null) {
                fc.append(String.format(Locale.ROOT,
                        "[fs0rot]crop=w=%d:h=%d:x=%d:y=%d[fs0crop];",
                        inner[0], inner[1], inner[2], inner[3]));
                fc.append(String.format(Locale.ROOT,
                        "[fs0crop]scale=%d:%d:flags=bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[fs0sc];",
                        leftTileW, horizontalTileH));
            } else {
                fc.append("[fs0rot]scale=-2:").append(horizontalTileH)
                        .append(":flags=bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[fs0sc];");
            }
            leftBase = "fs0sc";
        }
        if (leftTrim > 0) {
            fc.append("[").append(leftBase).append("]crop=w=iw-").append(leftTrim)
                    .append(":h=ih:x=0:y=0[fs0pre];");
        }
        String rightBase = "sf1";
        if (Math.abs(rightRotateDeg) > 1e-6) {
            double rad = Math.toRadians(rightRotateDeg);
            fc.append(String.format(Locale.ROOT,
                    "[%s]rotate=%f:fillcolor=black:ow=iw:oh=ih[fs1rot];",
                    rightBase, rad));
            int[] inner = innerRectCropAfterRotateEven(rightTileW, horizontalTileH, rightRotateDeg);
            if (inner != null) {
                fc.append(String.format(Locale.ROOT,
                        "[fs1rot]crop=w=%d:h=%d:x=%d:y=%d[fs1crop];",
                        inner[0], inner[1], inner[2], inner[3]));
                fc.append(String.format(Locale.ROOT,
                        "[fs1crop]scale=%d:%d:flags=bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[fs1sc];",
                        rightTileW, horizontalTileH));
            } else {
                fc.append("[fs1rot]scale=-2:").append(horizontalTileH)
                        .append(":flags=bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[fs1sc];");
            }
            rightBase = "fs1sc";
        }
        if (rightTrim > 0) {
            fc.append("[").append(rightBase).append("]crop=w=iw-").append(rightTrim)
                    .append(":h=ih:x=").append(rightTrim).append(":y=0[fs1pre];");
        }
    }

    private static int clampFeatherOverlap(int want, int effW0, int effW1) {
        int o = (Math.max(8, want) / 2) * 2;
        int cap = Math.min(effW0, effW1) - 16;
        if (cap < 8) {
            cap = 8;
        }
        return Math.min(o, cap);
    }

    private static void appendFeatherHorizontalStitch(StringBuilder fc, int overlapO, String in0, String in1,
                                                      double plateauLow, double plateauHigh) {
        int o = Math.max(8, overlapO);
        fc.append("[").append(in0).append("]split=2[f0a][f0b];");
        fc.append("[f0a]crop=w=iw-").append(o).append(":h=ih:x=0:y=0[fs_left];");
        fc.append("[f0b]crop=w=").append(o).append(":h=ih:x=iw-").append(o).append(":y=0[fs_lo];");
        fc.append("[").append(in1).append("]split=2[f1a][f1b];");
        fc.append("[f1a]crop=w=").append(o).append(":h=ih:x=0:y=0[fs_ro];");
        fc.append("[f1b]crop=w=iw-").append(o).append(":h=ih:x=").append(o).append(":y=0[fs_right];");
        fc.append("[fs_lo][fs_ro]blend=all_expr='").append(featherPlateauBlendExpr(plateauLow, plateauHigh))
                .append("'[fs_mid];");
        fc.append("[fs_left][fs_mid][fs_right]hstack=inputs=3[outv]");
    }

    /**
     * 羽化重叠区：外侧各保留单路画面，仅中间窄带线性过渡，减轻几何略偏时的「双影」。
     */
    private static String featherPlateauBlendExpr(double plateauLow, double plateauHigh) {
        double lo = plateauLow;
        double hi = plateauHigh;
        if (Double.isNaN(lo) || Double.isInfinite(lo)) {
            lo = 0.35;
        }
        if (Double.isNaN(hi) || Double.isInfinite(hi)) {
            hi = 0.65;
        }
        lo = Math.max(0.05, Math.min(0.45, lo));
        hi = Math.max(lo + 0.08, Math.min(0.95, hi));
        double span = hi - lo;
        String loS = String.format(Locale.ROOT, "%.4f", lo);
        String hiS = String.format(Locale.ROOT, "%.4f", hi);
        String spanS = String.format(Locale.ROOT, "%.4f", span);
        String w = String.format(Locale.ROOT,
                "if(lt(X,%s*W),0,if(gt(X,%s*W),1,(X-%s*W)/(%s*W)))", loS, hiS, loS, spanS);
        return "A*(1-" + w + ")+B*" + w;
    }

    private void addFfmpegInput(List<String> cmd, String mediaUrl) {
        PvVideoProperties.FusionStitch fs = props.getFusionStitch();
        final long baseTimeoutUs = (long) props.getRtspTimeoutMs() * 1000L;
        final long previewInputReadTimeoutUs = Math.max(5_000_000L, Math.min(baseTimeoutUs, 10_000_000L));
        String ioTimeoutUs = String.valueOf(previewInputReadTimeoutUs);
        // 只拉视频轨，减轻 NVR/IPC 多轨 demux 在 CPU 紧张时「某路像停住」
        cmd.add("-allowed_media_types");
        cmd.add("video");
        if (PlayUrlResolver.isRtspUrl(mediaUrl)) {
            // 用系统墙钟覆写每帧 PTS，让多路 RTSP 共享同一时基，
            // 消除「两路摄像机内部时钟漂移 → fps 滤镜一侧掉队 → 画面冻结」。
            cmd.add("-use_wallclock_as_timestamps");
            cmd.add("1");
            cmd.add("-rtsp_transport");
            cmd.add("tcp");
            cmd.add("-timeout");
            cmd.add(ioTimeoutUs);
            int maxDelay = fs.getRtspMaxDelayUs();
            if (maxDelay > 0) {
                cmd.add("-max_delay");
                cmd.add(String.valueOf(maxDelay));
            }
            long probesize = fs.getInputProbesize();
            long analyzeduration = fs.getInputAnalyzedurationUs();
            if (probesize > 0) {
                cmd.add("-probesize");
                cmd.add(String.valueOf(probesize));
            }
            if (analyzeduration > 0) {
                cmd.add("-analyzeduration");
                cmd.add(String.valueOf(analyzeduration));
            }
        } else {
            cmd.add("-use_wallclock_as_timestamps");
            cmd.add("1");
            cmd.add("-rw_timeout");
            cmd.add(ioTimeoutUs);
        }
        int tqs = Math.max(512, Math.min(65536, fs.getInputThreadQueueSize()));
        cmd.add("-thread_queue_size");
        cmd.add(String.valueOf(tqs));
        cmd.add("-i");
        cmd.add(mediaUrl);
    }

    private static String buildDistortionRemapSummary(List<Long> remapIds, List<Long> passthroughIds) {
        int r = remapIds != null ? remapIds.size() : 0;
        int p = passthroughIds != null ? passthroughIds.size() : 0;
        if (r == 0 && p == 0) {
            return "无参与拼接的摄像机";
        }
        if (p == 0) {
            return "全部 " + r + " 路已应用 RX-FR1.2 畸变校正";
        }
        if (r == 0) {
            return "全部 " + p + " 路使用原始画面（无有效标定）";
        }
        return r + " 路已畸变校正，" + p + " 路使用原图（设备 ID：" + passthroughIds + "）";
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

    /**
     * 输出片段健康看门狗：持续检查 index.m3u8 的最后修改时间，
     * 若长时间无更新（说明 FFmpeg 已停止产出），主动杀掉进程以触发前端自动重连。
     */
    private void startSegmentWatchdog(PreviewProcess pp, int segSec) {
        logDrainPool.execute(() -> {
            long stallThresholdMs = Math.max(8_000L, segSec * 4000L);
            long checkIntervalMs = Math.max(2000L, segSec * 1500L);
            try {
                Thread.sleep(stallThresholdMs + 5000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            while (!pp.isShutdownInitiated() && pp.process.isAlive()) {
                try {
                    Thread.sleep(checkIntervalMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (pp.isShutdownInitiated() || !pp.process.isAlive()) break;
                try {
                    Path playlist = pp.outputDir.resolve("index.m3u8");
                    if (!Files.exists(playlist)) continue;
                    long lastMod = Files.getLastModifiedTime(playlist).toMillis();
                    long age = System.currentTimeMillis() - lastMod;
                    if (age > stallThresholdMs) {
                        log.warn("融合拼接输出停滞 {}ms（阈值 {}ms），planId={}，终止 FFmpeg 以触发前端自动重连",
                                age, stallThresholdMs, pp.fusionPlanId);
                        try {
                            pp.process.destroy();
                        } catch (Exception ignored) { }
                        break;
                    }
                } catch (Exception e) {
                    log.debug("fusion segment watchdog check error", e);
                }
            }
        });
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
            if (!pp.isShutdownInitiated() && pp.isPlaylistPublished() && pp.canAutoRestart()) {
                pp.incrementRestartCount();
                log.warn("融合拼接 FFmpeg 异常退出(exitCode={})，planId={}，{}s 后自动重启 ({}/{})",
                        exitCode, pp.fusionPlanId,
                        PreviewProcess.AUTO_RESTART_DELAY_MS / 1000.0,
                        pp.getAutoRestartCount(), PreviewProcess.MAX_AUTO_RESTARTS);
                try {
                    Thread.sleep(PreviewProcess.AUTO_RESTART_DELAY_MS);
                    if (pp.isShutdownInitiated()) {
                        cleanupSession(pp);
                        return;
                    }
                    autoRestartProcess(pp);
                    return;
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    cleanupSession(pp);
                    return;
                } catch (Exception e) {
                    log.error("融合拼接自动重启失败，planId={}", pp.fusionPlanId, e);
                }
            }
            try {
                if (!pp.isShutdownInitiated() && pp.isPlaylistPublished()) {
                    pushFusionRuntimeFaultAlarm(pp, exitCode);
                }
            } catch (Exception ex) {
                log.warn("推送融合拼接运行期告警失败", ex);
            }
            cleanupSession(pp);
        });
    }

    private void cleanupSession(PreviewProcess pp) {
        synchronized (FusionStitchPreviewServiceImpl.this) {
            Long fid = pp.getFusionPlanId();
            if (fid != null) {
                PreviewProcess inMap = sessionsByPlanId.get(fid);
                if (inMap != null && inMap.process == pp.process) {
                    sessionsByPlanId.remove(fid, inMap);
                }
            }
            pp.destroy();
        }
    }

    private void autoRestartProcess(PreviewProcess oldPp) throws Exception {
        List<String> cmd = oldPp.getCommand();
        Path workDir = oldPp.getWorkingDir();

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        if (workDir != null) {
            pb.directory(workDir.toFile());
        }
        Process newProcess = pb.start();

        List<DistortionRemapArtifacts> arts = oldPp.detachRemapArtifacts();
        PreviewProcess newPp = new PreviewProcess(newProcess, oldPp.outputDir, oldPp.streamKey,
                arts, oldPp.fusionPlanId, oldPp.fusionPlanName, oldPp.fusionTypeLabel,
                oldPp.deviceSummary, cmd, workDir);
        newPp.transferRestartCount(oldPp.getAutoRestartCount());
        newPp.markPlaylistPublished();

        synchronized (FusionStitchPreviewServiceImpl.this) {
            sessionsByPlanId.put(oldPp.fusionPlanId, newPp);
        }

        drainLines(newProcess, newPp);
        watchExit(newProcess, newPp);

        int segSec = Math.max(2, props.getHlsTimeSeconds());
        startSegmentWatchdog(newPp, segSec);

        log.info("融合拼接 FFmpeg 自动重启成功，planId={}，流标识={}", oldPp.fusionPlanId, oldPp.streamKey);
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
        String base = props.getPublicBaseUrl().replaceAll("/$", "");
        String key = pp.getStreamKey();
        String path = "/media/hls/" + key + "/index.m3u8";
        boolean playlistReady = pp.isPlaylistPublished();
        PreviewSessionDTO.PreviewSessionDTOBuilder b = PreviewSessionDTO.builder()
                .running(playlistReady)
                .streamKey(key)
                .hlsPath(path)
                .pid(String.valueOf(pp.process.pid()));
        if (props.getMediaServer().isEnabled()) {
            ZlmPlaybackUrls.PreviewUrls u = ZlmPlaybackUrls.buildZlmPlayback(props, key);
            b.hlsUrl(u.hlsUrl());
        } else {
            b.hlsUrl(base + path);
        }
        return b.build();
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
            boolean alive;
            try {
                alive = pp.process.isAlive();
            } catch (Exception ignored) {
                continue;
            }
            if (!alive) {
                continue;
            }
            boolean playlistReady = pp.isPlaylistPublished();
            String key = pp.getStreamKey();
            String path = "/media/hls/" + key + "/index.m3u8";
            FusionPanoramaSessionDTO.FusionPanoramaSessionDTOBuilder fb = FusionPanoramaSessionDTO.builder()
                    .fusionPlanId(e.getKey())
                    .planName(pp.getFusionPlanName())
                    .streamKey(key)
                    .running(playlistReady);
            if (props.getMediaServer().isEnabled()) {
                ZlmPlaybackUrls.PreviewUrls u = ZlmPlaybackUrls.buildZlmPlayback(props, key);
                fb.hlsUrl(u.hlsUrl())
                        .httpFlvUrl(u.httpFlvUrl())
                        .webrtcPlayUrl(u.webrtcPlayUrl())
                        .rtspUrl(u.rtspUrl());
            } else {
                fb.hlsUrl(base + path);
            }
            list.add(fb.build());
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
        static final int MAX_AUTO_RESTARTS = 3;
        static final long AUTO_RESTART_DELAY_MS = 2500;

        final Process process;
        final Path outputDir;
        final String streamKey;
        private List<DistortionRemapArtifacts> remapArtifacts;
        final Long fusionPlanId;
        final String fusionPlanName;
        final String fusionTypeLabel;
        final String deviceSummary;
        private final StringBuilder logTail = new StringBuilder();
        private volatile boolean shutdownInitiated;
        private volatile boolean playlistPublished;

        private final List<String> command;
        private final Path workingDir;
        private volatile int autoRestartCount;

        PreviewProcess(Process process, Path outputDir, String streamKey,
                       List<DistortionRemapArtifacts> remapArtifacts,
                       Long fusionPlanId, String fusionPlanName, String fusionTypeLabel, String deviceSummary,
                       List<String> command, Path workingDir) {
            this.process = process;
            this.outputDir = outputDir;
            this.streamKey = streamKey;
            this.remapArtifacts = remapArtifacts != null ? remapArtifacts : List.of();
            this.fusionPlanId = fusionPlanId;
            this.fusionPlanName = fusionPlanName;
            this.fusionTypeLabel = fusionTypeLabel;
            this.deviceSummary = deviceSummary;
            this.command = command != null ? new ArrayList<>(command) : List.of();
            this.workingDir = workingDir;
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

        boolean canAutoRestart() {
            return !command.isEmpty() && autoRestartCount < MAX_AUTO_RESTARTS;
        }

        void incrementRestartCount() {
            autoRestartCount++;
        }

        int getAutoRestartCount() {
            return autoRestartCount;
        }

        void transferRestartCount(int count) {
            this.autoRestartCount = count;
        }

        List<DistortionRemapArtifacts> detachRemapArtifacts() {
            List<DistortionRemapArtifacts> arts = this.remapArtifacts;
            this.remapArtifacts = List.of();
            return arts;
        }

        List<String> getCommand() {
            return command;
        }

        Path getWorkingDir() {
            return workingDir;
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
