package com.pvsystem.service;

import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.dto.StreamDistributionStartDTO;
import com.pvsystem.dto.StreamPlaybackUrlsDTO;
import com.pvsystem.util.ZlmPlaybackUrls;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.StreamDistributionConfig;
import com.pvsystem.repository.StreamDistributionConfigRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 全景视频流分发编排：融合全景绑定、ABR（随观测出口带宽占用调节）/固定码率、带宽统计。
 */
@Service
public class StreamDistributionOrchestrator {

    private final PvVideoProperties props;
    private final FusionStitchPreviewService fusionStitchPreviewService;
    private final FusionPlanService fusionPlanService;
    private final StreamDistributionConfigRepository configRepository;

    private volatile boolean pipelineRunning = false;
    private volatile Long boundFusionPlanId;
    private volatile String boundFusionPlanName;

    private final List<NodeRuntime> nodes = new ArrayList<>();

    private final AtomicLong totalBytesTransferred = new AtomicLong(0);
    private volatile double peakMbps = 0;
    private volatile long lastTickNanos = System.nanoTime();
    private volatile double lastTickDeliveredMbps;
    /** 网络占用平滑值（0~1），用于 ABR 升降决策 */
    private volatile double networkUtilEma = 0.28;

    /** ABR 当前有效码率（kbps），调度线程与接口读取共用 */
    private volatile int abrEffectiveKbps = 6144;

    public StreamDistributionOrchestrator(PvVideoProperties props,
                                          FusionStitchPreviewService fusionStitchPreviewService,
                                          FusionPlanService fusionPlanService,
                                          StreamDistributionConfigRepository configRepository) {
        this.props = props;
        this.fusionStitchPreviewService = fusionStitchPreviewService;
        this.fusionPlanService = fusionPlanService;
        this.configRepository = configRepository;
    }

    @PostConstruct
    public void init() {
        rebuildNodes();
        ensureSingletonConfig();
        abrEffectiveKbps = (props.getDistribution().getAbrMinKbps() + props.getDistribution().getAbrMaxKbps()) / 2;
    }

    private void rebuildNodes() {
        synchronized (nodes) {
            nodes.clear();
            PvVideoProperties.Distribution d = props.getDistribution();
            int n = Math.max(1, d.getNodeCount());
            List<String> bases = d.getNodePublicBaseUrls();
            for (int i = 0; i < n; i++) {
                String base = (bases != null && i < bases.size() && bases.get(i) != null && !bases.get(i).isEmpty())
                        ? bases.get(i).trim().replaceAll("/$", "")
                        : props.getPublicBaseUrl().replaceAll("/$", "");
                String id = "dist-node-" + (i + 1);
                nodes.add(new NodeRuntime(id, "分发节点-" + (i + 1), base, d.getMaxConnectionsPerNode()));
            }
        }
    }

    @Transactional
    public void ensureSingletonConfig() {
        if (!configRepository.existsById(StreamDistributionConfig.SINGLETON_ID)) {
            StreamDistributionConfig c = new StreamDistributionConfig();
            c.setId(StreamDistributionConfig.SINGLETON_ID);
            c.setBitrateMode("ABR");
            c.setFixedBitrateKbps(props.getDistribution().getDefaultFixedKbps());
            c.setUpdateTime(LocalDateTime.now());
            c.setUpdateBy("system");
            configRepository.save(c);
        }
    }

    public StreamDistributionConfig getConfigEntity() {
        ensureSingletonConfig();
        return configRepository.findById(StreamDistributionConfig.SINGLETON_ID).orElseThrow(IllegalStateException::new);
    }

    @Transactional
    public void applyBitrateConfig(StreamBitrateConfigDTO dto, String operator) {
        StreamDistributionConfig c = getConfigEntity();
        String mode = dto.getBitrateMode() != null ? dto.getBitrateMode().trim().toUpperCase() : "ABR";
        if (!"ABR".equals(mode) && !"FIXED".equals(mode)) {
            throw new IllegalArgumentException("bitrateMode 仅支持 ABR 或 FIXED");
        }
        c.setBitrateMode(mode);
        if ("FIXED".equals(mode)) {
            if (dto.getFixedBitrateKbps() == null || dto.getFixedBitrateKbps() <= 0) {
                throw new IllegalArgumentException("固定码率模式须指定有效的 fixedBitrateKbps");
            }
            c.setFixedBitrateKbps(dto.getFixedBitrateKbps());
        }
        c.setUpdateTime(LocalDateTime.now());
        c.setUpdateBy(operator != null ? operator : "admin");
        configRepository.save(c);
    }

    public StreamBitrateConfigDTO getBitrateConfigDto() {
        StreamDistributionConfig c = getConfigEntity();
        StreamBitrateConfigDTO dto = new StreamBitrateConfigDTO();
        dto.setBitrateMode(c.getBitrateMode());
        dto.setFixedBitrateKbps(c.getFixedBitrateKbps());
        return dto;
    }

    public int resolveEffectiveBitrateKbps() {
        StreamDistributionConfig c = getConfigEntity();
        if ("FIXED".equalsIgnoreCase(c.getBitrateMode())) {
            Integer fixed = c.getFixedBitrateKbps();
            return fixed != null && fixed > 0 ? fixed : props.getDistribution().getDefaultFixedKbps();
        }
        return abrEffectiveKbps;
    }

    /**
     * 定时刷新 ABR：在 ABR 模式下根据上一周期估算出口带宽相对参照带宽的占用率自动升降输出码率；
     * 固定码率模式则锁定为配置值；并累计带宽近似值（由调度器周期性触发）。
     */
    public void tickBandwidthModel() {
        PvVideoProperties.Distribution d = props.getDistribution();
        StreamDistributionConfig c = getConfigEntity();
        int min = d.getAbrMinKbps();
        int max = d.getAbrMaxKbps();

        if ("ABR".equalsIgnoreCase(c.getBitrateMode())) {
            if (!pipelineRunning) {
                int mid = (min + max) / 2;
                int delta = (int) Math.round((mid - abrEffectiveKbps) * 0.12);
                if (delta != 0 && Math.abs(delta) < 64) {
                    delta = mid > abrEffectiveKbps ? 64 : -64;
                }
                abrEffectiveKbps += delta;
            } else {
                double refMbps = d.getAbrReferenceNetworkMbps();
                double instantUtil = refMbps > 0.01 ? Math.min(lastTickDeliveredMbps / refMbps, 2.0) : 0.0;
                networkUtilEma = 0.72 * networkUtilEma + 0.28 * instantUtil;
                if (networkUtilEma > 1.0) {
                    networkUtilEma = 1.0;
                }
                double congest = d.getAbrCongestionUtilization();
                double recover = d.getAbrRecoveryUtilization();
                int up = Math.max(64, d.getAbrAdjustUpStepKbps());
                int down = Math.max(128, d.getAbrAdjustDownStepKbps());
                if (networkUtilEma >= congest) {
                    abrEffectiveKbps -= down;
                } else if (networkUtilEma <= recover) {
                    abrEffectiveKbps += up;
                }
            }
            abrEffectiveKbps = Math.min(max, Math.max(min, abrEffectiveKbps));
        } else {
            Integer fixed = c.getFixedBitrateKbps();
            abrEffectiveKbps = fixed != null && fixed > 0 ? fixed : d.getDefaultFixedKbps();
        }

        int subs = 0;
        double mbps = 0;
        if (pipelineRunning && subs > 0) {
            int eff = resolveEffectiveBitrateKbps();
            mbps = eff * subs / 1000.0 * d.getBandwidthOverheadFactor();
        } else if (pipelineRunning) {
            mbps = resolveEffectiveBitrateKbps() / 1000.0 * d.getBandwidthOverheadFactor() * 0.05;
        }

        if (mbps > peakMbps) {
            peakMbps = mbps;
        }

        long now = System.nanoTime();
        double secs = (now - lastTickNanos) / 1_000_000_000.0;
        if (secs > 0 && mbps > 0) {
            double bytes = (mbps * 1_000_000.0 / 8.0) * secs;
            totalBytesTransferred.addAndGet((long) bytes);
        }
        lastTickNanos = now;
        lastTickDeliveredMbps = mbps;
    }

    public synchronized boolean startDistributionPipeline(StreamDistributionStartDTO dto) {
        StreamDistributionStartDTO d = dto != null ? dto : new StreamDistributionStartDTO();
        Long pid = d.getFusionPlanId();
        if (pid == null) {
            return false;
        }
        PreviewSessionDTO fusion = fusionStitchPreviewService.getFusionStitchStatus(pid);
        if (fusion.getStreamKey() == null || fusion.getStreamKey().isBlank()) {
            return false;
        }
        this.boundFusionPlanId = pid;
        FusionPlan plan = fusionPlanService.getFusionPlanById(pid);
        this.boundFusionPlanName = plan != null && plan.getPlanName() != null ? plan.getPlanName() : null;
        this.pipelineRunning = true;
        return true;
    }

    public synchronized boolean stopDistributionPipeline() {
        pipelineRunning = false;
        boundFusionPlanId = null;
        boundFusionPlanName = null;
        peakMbps = 0;
        totalBytesTransferred.set(0);
        lastTickNanos = System.nanoTime();
        lastTickDeliveredMbps = 0;
        networkUtilEma = 0.28;
        return true;
    }

    /**
     * 融合拼接停止：若绑定的是该方案则解绑，或自动切换到其它仍在输出的全景。
     */
    public synchronized void onFusionStitchStopped(Long fusionPlanId) {
        if (fusionPlanId == null) {
            stopDistributionPipeline();
            return;
        }
        if (!pipelineRunning || !fusionPlanId.equals(boundFusionPlanId)) {
            return;
        }
        for (FusionPanoramaSessionDTO s : fusionStitchPreviewService.listRunningFusionPanoramas()) {
            if (s.getFusionPlanId() == null || fusionPlanId.equals(s.getFusionPlanId())) {
                continue;
            }
            if (s.getStreamKey() != null && !s.getStreamKey().isBlank()) {
                StreamDistributionStartDTO next = new StreamDistributionStartDTO();
                next.setFusionPlanId(s.getFusionPlanId());
                startDistributionPipeline(next);
                return;
            }
        }
        stopDistributionPipeline();
    }

    public Map<String, Object> buildDistributionStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("isRunning", pipelineRunning);
        status.put("connections", 0);
        status.put("pipelineConnections", pipelineRunning ? 1 : 0);
        status.put("protocols", new String[]{"WebRTC", "HTTP-FLV", "HLS"});
        StreamDistributionConfig c = getConfigEntity();
        status.put("bitrateMode", c.getBitrateMode());
        status.put("abrEnabled", "ABR".equalsIgnoreCase(c.getBitrateMode()));
        status.put("fixedBitrateKbps", c.getFixedBitrateKbps());
        status.put("effectiveBitrateKbps", resolveEffectiveBitrateKbps());
        status.put("loadBalancing", nodes.size() > 1);
        status.put("distributionNodes", nodes.size());
        status.put("boundDeviceId", null);
        status.put("inputSource", "FUSION_STITCH");
        status.put("boundFusionPlanId", boundFusionPlanId);
        status.put("boundFusionPlanName", boundFusionPlanName);
        status.put("subscriberSessions", 0);
        status.put("maxConnectionsPerNode", props.getDistribution().getMaxConnectionsPerNode());
        status.put("abrNetworkUtilizationEma", round2(networkUtilEma));
        status.put("abrReferenceNetworkMbps", round2(props.getDistribution().getAbrReferenceNetworkMbps()));
        status.put("boundHlsStreamKey", getBoundHlsStreamKey());
        StreamPlaybackUrlsDTO outputUrls = buildBoundPlaybackUrls();
        if (outputUrls != null) {
            status.put("outputUrls", outputUrls);
        }
        return status;
    }

    /**
     * 当前绑定融合全景的多协议播放地址；分发未运行或拼接已停时返回 null。
     */
    public StreamPlaybackUrlsDTO buildBoundPlaybackUrls() {
        if (!pipelineRunning || boundFusionPlanId == null) {
            return null;
        }
        PreviewSessionDTO st = fusionStitchPreviewService.getFusionStitchStatus(boundFusionPlanId);
        if (st.getStreamKey() == null || st.getStreamKey().isBlank()) {
            return null;
        }
        String base = props.getPublicBaseUrl().replaceAll("/$", "");
        String panoramaId = props.getPanoramaStreamId() != null ? props.getPanoramaStreamId().trim() : "panorama";
        String aliasHls = base + "/" + panoramaId + "/hls.m3u8";
        StreamPlaybackUrlsDTO.StreamPlaybackUrlsDTOBuilder b = StreamPlaybackUrlsDTO.builder().aliasHls(aliasHls);
        String key = st.getStreamKey();
        if (st.getHlsUrl() != null && !st.getHlsUrl().isBlank()) {
            b.hls(st.getHlsUrl());
        } else if (key != null && !key.isBlank()) {
            b.hls(base + "/media/hls/" + key + "/index.m3u8");
        }
        if (key != null && !key.isBlank() && props.getMediaServer().isEnabled()) {
            ZlmPlaybackUrls.PreviewUrls u = ZlmPlaybackUrls.buildZlmPlayback(props, key);
            b.httpFlv(u.httpFlvUrl()).webrtc(u.webrtcPlayUrl()).rtsp(u.rtspUrl());
        }
        return b.build();
    }

    public Map<String, Object> buildBandwidthUsage() {
        Map<String, Object> usage = new HashMap<>();
        int subs = 0;
        double current = 0;
        if (pipelineRunning && subs > 0) {
            int eff = resolveEffectiveBitrateKbps();
            current = eff * subs / 1000.0 * props.getDistribution().getBandwidthOverheadFactor();
        } else if (pipelineRunning) {
            current = resolveEffectiveBitrateKbps() / 1000.0 * props.getDistribution().getBandwidthOverheadFactor() * 0.05;
        }
        usage.put("currentMbps", round2(current));
        usage.put("peakMbps", round2(peakMbps));
        usage.put("totalGB", round2(totalBytesTransferred.get() / (1024.0 * 1024.0 * 1024.0)));
        usage.put("effectiveBitrateKbps", resolveEffectiveBitrateKbps());
        return usage;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public boolean isPipelineRunning() {
        return pipelineRunning;
    }

    public Long getBoundDeviceId() {
        return null;
    }

    /**
     * 当前分发绑定的 HLS 目录名（如 fusion-plan-12）。
     */
    public String getBoundHlsStreamKey() {
        if (!pipelineRunning || boundFusionPlanId == null) {
            return null;
        }
        PreviewSessionDTO st = fusionStitchPreviewService.getFusionStitchStatus(boundFusionPlanId);
        if (st.getStreamKey() != null && !st.getStreamKey().isBlank()) {
            return st.getStreamKey();
        }
        return null;
    }

    private static final class NodeRuntime {
        final String id;
        final String label;
        final String publicBaseUrl;
        final int maxConnections;

        NodeRuntime(String id, String label, String publicBaseUrl, int maxConnections) {
            this.id = id;
            this.label = label;
            this.publicBaseUrl = publicBaseUrl;
            this.maxConnections = maxConnections;
        }
    }
}
