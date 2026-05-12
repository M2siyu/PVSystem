package com.pvsystem.service;

import com.pvsystem.dto.PreviewSessionDTO;

/**
 * 按融合方案启动拼接：剔除故障摄像机并降级使用其余健康源，同时推送管理员告警。
 */
public interface FusionStitchPlanService {

    PreviewSessionDTO startStitchByPlanId(Long planId);

    void stopFusionStitch();
}
