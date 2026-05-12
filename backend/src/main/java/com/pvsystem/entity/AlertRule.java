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
 * 告警规则（单例配置行，Demo：一条记录保存全局阈值与通知开关）
 */
@Data
@Entity
@Table(name = "alert_rule")
public class AlertRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 信号强度最低阈值（0–100） */
    @Column(nullable = false)
    private Double minSignalStrength = 35.0;

    /** 最低可接受帧率 */
    @Column(nullable = false)
    private Integer minFrameRate = 12;

    /** 服务器 CPU 使用率上限（%） */
    @Column(nullable = false)
    private Double maxServerCpuPercent = 90.0;

    /** 服务器内存使用率上限（%） */
    @Column(nullable = false)
    private Double maxServerMemoryPercent = 92.0;

    /** 网络丢包率上限（%） */
    @Column(nullable = false)
    private Double maxPacketLossPercent = 3.0;

    /** 系统弹窗通知 */
    @Column(nullable = false)
    private Boolean notifyPopup = true;

    /** 站内消息提示 */
    @Column(nullable = false)
    private Boolean notifyMessage = true;

    /** 心跳检测间隔（秒），用于界面展示与调度对齐说明 */
    @Column(nullable = false)
    private Integer heartbeatIntervalSeconds = 30;

    private LocalDateTime updateTime;
}
