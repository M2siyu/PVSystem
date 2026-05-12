package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class FusionPlanOperationLogVO {

    private Long id;
    private String actionType;
    private Long planId;
    private String planName;
    private String detail;
    private String operatorName;
    private LocalDateTime createTime;
}
