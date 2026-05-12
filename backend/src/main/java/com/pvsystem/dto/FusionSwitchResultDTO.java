package com.pvsystem.dto;

import lombok.Data;

/**
 * 融合方案切换统一返回（手动 UI / REST API 共用数据结构，便于兼容与演示）。
 */
@Data
public class FusionSwitchResultDTO {

    private boolean success;

    private String message;

    private Long targetPlanId;

    private String targetPlanName;

    /** 0 立即 / 1 平滑 */
    private Integer switchModeApplied;

    /** 平滑模式下实际采用的过渡秒数；立即模式为 null */
    private Integer smoothDurationSecondsApplied;

    /** MANUAL / API */
    private String triggerSource;

    /** Demo：平滑模式下示意性过渡耗时说明 */
    private String modeBehaviorHint;
}
