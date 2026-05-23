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
 * 融合方案（持久化，RX-FR2.1）
 */
@Data
@Entity
@Table(name = "fusion_plan")
public class FusionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 128)
    private String planName;

    @Column(length = 64)
    private String planType;

    @Column(length = 512)
    private String cameraIds;

    @Column(length = 32)
    private String outputResolution;

    private Integer outputFrameRate;

    private Integer outputBitrate;

    @Column(length = 64)
    private String fusionType;

    @Column(length = 32)
    private String seamStrategy;

    @Column(length = 64)
    private String maskImageSize;

    @Column(length = 16)
    private String maskImageFormat;

    /** 1：已生效，可在视频融合拼接模块选用；0 或 null：未生效。允许多个方案同时生效。 */
    private Integer isActive;

    /**
     * 1 或 null：已激活，可供融合切换等使用；0：禁用，不参与切换且不可被设为已采用方案。
     */
    private Integer enabled;

    private Integer switchMode;

    private Integer switchDuration;

    /**
     * 1 或 null：方案内摄像机须均已通过畸变标定校验方可保存/拼接；0：允许无标定（拼接时对无标定路使用原图）。
     */
    @Column(name = "require_calibration")
    private Integer requireCalibration;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Column(length = 512)
    private String remark;
}
