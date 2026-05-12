package com.pvsystem.service.impl;

import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.dto.StreamDistributionStartDTO;
import com.pvsystem.service.StreamDistributionOrchestrator;
import com.pvsystem.service.VideoStreamService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 视频流分发对外门面：委托 {@link StreamDistributionOrchestrator} 完成多协议、负载均衡与码率策略。
 */
@Service
public class VideoStreamServiceImpl implements VideoStreamService {

    private final StreamDistributionOrchestrator orchestrator;

    public VideoStreamServiceImpl(StreamDistributionOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @Override
    public boolean startDistributionService(StreamDistributionStartDTO dto) {
        return orchestrator.startDistributionPipeline(dto != null ? dto : new StreamDistributionStartDTO());
    }

    @Override
    public boolean stopDistributionService() {
        return orchestrator.stopDistributionPipeline();
    }

    @Override
    public Map<String, Object> getDistributionStatus() {
        return orchestrator.buildDistributionStatus();
    }

    @Override
    public int getCurrentConnections() {
        return 0;
    }

    @Override
    public Map<String, Object> getBandwidthUsage() {
        return orchestrator.buildBandwidthUsage();
    }

    @Override
    public boolean isDistributionRunning() {
        return orchestrator.isPipelineRunning();
    }

    @Override
    public Long getBoundDeviceId() {
        return orchestrator.getBoundDeviceId();
    }

    @Override
    public String getBoundHlsStreamKey() {
        return orchestrator.getBoundHlsStreamKey();
    }

    @Override
    public List<FusionPanoramaSessionDTO> listFusionPanoramaSessions() {
        return orchestrator.listFusionPanoramaSessions();
    }

    @Override
    public StreamBitrateConfigDTO getBitrateConfig() {
        return orchestrator.getBitrateConfigDto();
    }

    @Override
    public void updateBitrateConfig(StreamBitrateConfigDTO dto, String operatorUsername) {
        orchestrator.applyBitrateConfig(dto, operatorUsername);
    }

    @Override
    public void tickDistributionMetrics() {
        orchestrator.tickBandwidthModel();
    }
}
