package com.pvsystem.dto;

import lombok.Data;

/**
 * 融合方案DTO
 */
@Data
public class FusionPlanDTO {

    private Long id;

    private String planName;

    private String planType;

    private String cameraIds;

    private String outputResolution;

    private Integer outputFrameRate;

    private Integer outputBitrate;

    private String fusionType;

    private String seamStrategy;

    private String maskImageSize;

    private String maskImageFormat;

    private Integer isActive;

    private Integer switchMode;

    private Integer switchDuration;

    private Integer pageNum;

    private Integer pageSize;
}
