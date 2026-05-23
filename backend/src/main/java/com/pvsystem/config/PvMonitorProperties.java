package com.pvsystem.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 设备监控：本机资源采样（CPU/内存/网络/GPU/丢包探测目标等）。
 */
@Data
@ConfigurationProperties(prefix = "pv.monitor")
public class PvMonitorProperties {

    /**
     * 丢包率探测目标（ping）；默认本机环回，可改为网关或业务对端 IP。
     */
    private String packetLossPingHost = "127.0.0.1";

    /**
     * 丢包率探测周期（毫秒），后台异步执行，不阻塞 HTTP 采样接口。
     */
    private long packetLossProbeIntervalMs = 45000;

    /**
     * nvidia-smi 可执行路径；留空则使用 PATH 中的 nvidia-smi。
     */
    private String nvidiaSmiPath = "nvidia-smi";

    /**
     * GPU 指标缓存时间（毫秒），避免频繁拉起子进程。
     */
    private long gpuProbeCacheMs = 5000;
}
