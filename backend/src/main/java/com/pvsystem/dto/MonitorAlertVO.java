package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MonitorAlertVO {

    private Long id;

    private Long deviceId;

    private String deviceName;

    private String alarmType;

    private String alarmLevel;

    private String description;

    private LocalDateTime occurredAt;

    private String status;

    private LocalDateTime confirmedAt;

    private String confirmedBy;
}
