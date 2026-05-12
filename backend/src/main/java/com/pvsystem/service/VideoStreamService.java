package com.pvsystem.service;

import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.dto.StreamDistributionStartDTO;

import java.util.List;
import java.util.Map;

/**
 * 视频流分发服务接口
 * 对应 RX-FR2.3 视频流分发
 */
public interface VideoStreamService {

    /** 启动分发；请求体须含 {@code fusionPlanId}，且该方案下融合拼接须正在输出 HLS。 */
    boolean startDistributionService(StreamDistributionStartDTO dto);

    boolean stopDistributionService();

    Map<String, Object> getDistributionStatus();

    int getCurrentConnections();

    Map<String, Object> getBandwidthUsage();

    /** 分发服务是否运行（SRS 风格 HLS 别名入口依赖） */
    boolean isDistributionRunning();

    /** 全景分发仅绑定融合拼接；单路设备 ID 恒为 null（保留接口兼容）。 */
    Long getBoundDeviceId();

    /** 当前分发绑定的 HLS 流目录名（如 fusion-plan-12），供全景 HLS 别名解析 */
    String getBoundHlsStreamKey();

    /** 当前已成功出流、可供分发选择的融合全景会话列表 */
    List<FusionPanoramaSessionDTO> listFusionPanoramaSessions();

    StreamBitrateConfigDTO getBitrateConfig();

    void updateBitrateConfig(StreamBitrateConfigDTO dto, String operatorUsername);

    /** 内部调度：刷新 ABR 与带宽累计 */
    void tickDistributionMetrics();
}
