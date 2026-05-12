package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MonitorOperationLogVO {

    private Long id;

    private String actionType;

    private String detail;

    private String operatorName;

    private LocalDateTime createTime;
}
