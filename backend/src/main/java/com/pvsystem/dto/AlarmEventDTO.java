package com.pvsystem.dto;

import lombok.Data;

/**
 * 告警事件DTO
 */
@Data
public class AlarmEventDTO {

    private Long id;

    private String alarmType;

    private String alarmLevel;

    private String alarmSource;

    private Double positionX;

    private Double positionY;

    private String alarmContent;

    private String status;

    private String alarmTime;

    private Integer pageNum;

    private Integer pageSize;
}
