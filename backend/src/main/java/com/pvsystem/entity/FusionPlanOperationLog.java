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
 * 融合方案配置操作日志（RX-FR2.1 管理员 CRUD 追溯）
 */
@Data
@Entity
@Table(name = "fusion_plan_operation_log")
public class FusionPlanOperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** CREATE / UPDATE / COPY / DELETE */
    @Column(length = 32)
    private String actionType;

    private Long planId;

    @Column(length = 256)
    private String planName;

    @Column(length = 1024)
    private String detail;

    @Column(length = 64)
    private String operatorName;

    private LocalDateTime createTime;
}
