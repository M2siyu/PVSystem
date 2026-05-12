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
 * 融合方案切换历史（RX-FR2.2）
 */
@Data
@Entity
@Table(name = "fusion_switch_history")
public class FusionSwitchHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long planId;

    @Column(length = 128)
    private String planName;

    /** 0 立即 1 平滑 */
    private Integer switchMode;

    @Column(length = 64)
    private String operatorName;

    @Column(length = 32)
    private String result;

    /** MANUAL 管理员界面 / API 外部管理服务 */
    @Column(length = 16)
    private String triggerSource;

    /** 平滑切换实际采用的过渡时长（秒）；立即切换为 null */
    private Integer smoothDurationSec;

    @Column(length = 512)
    private String detail;

    private LocalDateTime switchTime;
}
