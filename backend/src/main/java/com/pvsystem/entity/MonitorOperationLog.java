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
 * 设备监控模块操作日志（远程重启、告警确认、规则变更）
 */
@Data
@Entity
@Table(name = "monitor_operation_log")
public class MonitorOperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** REMOTE_REBOOT / ALARM_CONFIRM / RULE_UPDATE */
    @Column(length = 32, nullable = false)
    private String actionType;

    @Column(length = 2048)
    private String detail;

    @Column(length = 64)
    private String operatorName;

    @Column(nullable = false)
    private LocalDateTime createTime;
}
