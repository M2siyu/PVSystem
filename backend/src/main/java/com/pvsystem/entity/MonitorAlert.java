package com.pvsystem.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * 设备/服务器告警事件
 */
@Data
@Entity
@Table(name = "monitor_alert")
public class MonitorAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 设备主键；服务器类告警使用 -1 表示无关联设备。
     */
    @Column(nullable = false)
    private Long deviceId;

    @Column(length = 128)
    private String deviceName;

    @Column(length = 64, nullable = false)
    private String alarmType;

    @Column(length = 32, nullable = false)
    private String alarmLevel;

    @Column(length = 1024)
    private String description;

    @Column(nullable = false)
    private LocalDateTime occurredAt;

    /** OPEN / CONFIRMED */
    @Column(length = 32, nullable = false)
    private String status;

    private LocalDateTime confirmedAt;

    @Column(length = 64)
    private String confirmedBy;
}
