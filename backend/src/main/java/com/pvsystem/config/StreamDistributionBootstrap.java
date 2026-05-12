package com.pvsystem.config;

import com.pvsystem.dto.StreamDistributionStartDTO;
import com.pvsystem.service.VideoStreamService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 系统启动后自动尝试拉起分发管线（前置：融合拼接全景 HLS 已在运行）。
 */
@Slf4j
@Component
@Order(20)
public class StreamDistributionBootstrap implements ApplicationRunner {

    private final PvVideoProperties pvVideoProperties;
    private final VideoStreamService videoStreamService;

    public StreamDistributionBootstrap(PvVideoProperties pvVideoProperties,
                                       VideoStreamService videoStreamService) {
        this.pvVideoProperties = pvVideoProperties;
        this.videoStreamService = videoStreamService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!pvVideoProperties.getDistribution().isAutoStart()) {
            log.info("[分发启动] 已配置 pv.video.distribution.auto-start=false，跳过自动启动");
            return;
        }
        boolean ok = videoStreamService.startDistributionService(new StreamDistributionStartDTO());
        if (ok) {
            log.info("[分发启动] 已自动启动全景分发管线（绑定融合拼接输出）");
        } else {
            log.info("[分发启动] 当前无运行中的融合拼接，分发管线待手动启动（请在视频融合处理中完成拼接后再试）");
        }
    }
}
