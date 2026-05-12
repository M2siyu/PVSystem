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
 * 设备标注与外部告警集成模块操作日志（标注配置、告警接收与处置、日志审计）。
 */
@Data
@Entity
@Table(name = "annotation_alarm_operation_log")
public class AnnotationAlarmOperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ANNOTATION / ALARM / LOG_AUDIT */
    @Column(length = 32, nullable = false)
    private String logCategory;

    /** 具体动作：CREATE、UPDATE、DELETE、BATCH_IMPORT、BATCH_DELETE、RECEIVE、DISPOSE、LOG_CREATE 等 */
    @Column(length = 64, nullable = false)
    private String actionType;

    @Column(length = 128)
    private String operatorName;

    @Column(length = 256)
    private String resourceRef;

    @Column(length = 512)
    private String summary;

    @Column(length = 8000)
    private String detail;

    private LocalDateTime createdAt;
}
