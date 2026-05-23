package com.pvsystem.service;

import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.dto.StreamDistributionStartDTO;

import java.util.Map;

/**
 * 视频流分发服务接口
 * 对应 RX-FR2.3 视频流分发
 */
public interface VideoStreamService {

    /** 内部启动分发管线（系统启动或融合拼接成功后自动绑定）。 */
    boolean startDistributionService(StreamDistributionStartDTO dto);

    /** 融合拼接停止后：若当前绑定该方案则解绑或切换到其它仍在运行的全景。 */
    void onFusionStitchStopped(Long fusionPlanId);

    Map<String, Object> getDistributionStatus();

    int getCurrentConnections();

    Map<String, Object> getBandwidthUsage();

    /** 分发服务是否运行（SRS 风格 HLS 别名入口依赖） */
    boolean isDistributionRunning();

    /** 全景分发仅绑定融合拼接；单路设备 ID 恒为 null（保留接口兼容）。 */
    Long getBoundDeviceId();

    /** 当前分发绑定的 HLS 流目录名（如 fusion-plan-12），供全景 HLS 别名解析 */
    String getBoundHlsStreamKey();

    StreamBitrateConfigDTO getBitrateConfig();

    void updateBitrateConfig(StreamBitrateConfigDTO dto, String operatorUsername);

    /** 内部调度：刷新 ABR 与带宽累计 */
    void tickDistributionMetrics();
}
