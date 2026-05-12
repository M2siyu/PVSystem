package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PreviewSessionDTO {
    private boolean running;
    private String streamKey;
    /**
     * 相对浏览器同源的路径，例如 /media/hls/device-1/index.m3u8
     */
    private String hlsPath;
    /**
     * 完整 URL（按 pv.video.public-base-url 拼接）。
     */
    private String hlsUrl;

    /** 媒体服务器 HTTP-FLV（启用 {@code pv.video.media-server} 且 RTMP 转发成功时有效）。 */
    private String httpFlvUrl;

    /** 媒体服务器 WebRTC 播放 URL（SRS 等）。 */
    private String webrtcPlayUrl;

    private String pid;

    /** 是否因部分摄像机故障而自动降级（使用方案内其余健康源参与拼接） */
    private Boolean degradedFusion;

    /** 降级说明：剔除的设备与当前参与拼接的设备 */
    private String degradedFusionSummary;
}
