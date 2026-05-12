package com.pvsystem.dto;

import lombok.Data;

/**
 * 告警规则配置
 */
@Data
public class AlertRuleDTO {

    private Long id;

    private Double minSignalStrength;

    private Integer minFrameRate;

    private Double maxServerCpuPercent;

    private Double maxServerMemoryPercent;

    private Double maxPacketLossPercent;

    private Boolean notifyPopup;

    private Boolean notifyMessage;

    private Integer heartbeatIntervalSeconds;
}
