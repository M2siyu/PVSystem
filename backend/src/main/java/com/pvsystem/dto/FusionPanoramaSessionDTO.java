package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 一路正在运行中的融合全景会话（按融合方案区分目录），供内部分发编排查询。
 */
@Data
@Builder
public class FusionPanoramaSessionDTO {
    private Long fusionPlanId;
    private String planName;
    private String streamKey;
    private String hlsUrl;
    private String httpFlvUrl;
    private String webrtcPlayUrl;
    /** ZLM RTSP，便于第三方系统接入 */
    private String rtspUrl;
    /** 首包已发布且 FFmpeg 仍存活时为 true */
    private boolean running;
}
