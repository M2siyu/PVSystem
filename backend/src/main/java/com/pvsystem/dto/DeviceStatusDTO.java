package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 设备状态 DTO（与 {@link com.pvsystem.entity.VideoDevice} 监控字段对齐）
 */
@Data
public class DeviceStatusDTO {

    private Long deviceId;

    private String deviceName;

    private String deviceType;

    /** 在线 / 降级 / 离线 */
    private String status;

    private Double signalStrength;

    private Integer frameRate;

    private String resolution;

    private LocalDateTime lastHeartbeatAt;

    /** 0–100 综合健康度 */
    private Integer healthScoreNumeric;

    /** 优秀 / 良好 / 一般 / 离线 等 */
    private String healthScoreLabel;

    /** 存在未确认告警时前端行高亮 */
    private Boolean alertHighlight;
}
