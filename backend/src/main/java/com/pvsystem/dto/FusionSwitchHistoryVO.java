package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 前端切换历史表格字段对齐（time / operator / targetPlan / switchMode / result）
 */
@Data
public class FusionSwitchHistoryVO {

    private Long targetPlanId;

    private LocalDateTime time;

    private String operator;

    private String targetPlan;

    private String switchMode;

    /** MANUAL / API */
    private String triggerSource;

    /** 平滑切换时长（秒），立即切换为空 */
    private Integer smoothDurationSec;

    private String result;

    private String detail;
}
