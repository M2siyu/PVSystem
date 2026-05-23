package com.pvsystem.service;

import com.pvsystem.dto.FusionStitchByPlanDTO;
import com.pvsystem.dto.PreviewSessionDTO;

/**
 * 按融合方案启动拼接：剔除故障摄像机并降级使用其余健康源，同时推送管理员告警。
 */
public interface FusionStitchPlanService {

    PreviewSessionDTO startStitchByPlan(FusionStitchByPlanDTO body);

    void stopFusionStitch();

    /** 仅停止指定方案的融合拼接，其它方案会话不受影响。 */
    void stopFusionStitch(Long planId);

    /** 当前方案是否仍有 FFmpeg 融合会话在跑（供前端保活轮询）。 */
    PreviewSessionDTO getFusionStitchStatus(Long planId);
}
