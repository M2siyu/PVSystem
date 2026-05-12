package com.pvsystem.config;

import com.pvsystem.service.VideoStreamService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 分发监控指标定时刷新（ABR 模型、带宽累计）。
 */
@Component
public class StreamDistributionMetricsScheduler {

    private final VideoStreamService videoStreamService;

    public StreamDistributionMetricsScheduler(VideoStreamService videoStreamService) {
        this.videoStreamService = videoStreamService;
    }

    @Scheduled(fixedDelayString = "${pv.video.distribution.metrics-interval-ms:2000}")
    public void tick() {
        videoStreamService.tickDistributionMetrics();
    }
}
