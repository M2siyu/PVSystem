package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 一路正在运行中的融合全景 HLS（按融合方案区分目录），供视频流分发页下拉选择。
 */
@Data
@Builder
public class FusionPanoramaSessionDTO {
    private Long fusionPlanId;
    private String planName;
    private String streamKey;
    private String hlsUrl;
    /** 首包已发布且 FFmpeg 仍存活时为 true */
    private boolean running;
}
