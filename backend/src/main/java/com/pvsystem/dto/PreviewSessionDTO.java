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

    private String pid;

    /** 是否因部分摄像机故障而自动降级（使用方案内其余健康源参与拼接） */
    private Boolean degradedFusion;

    /** 降级说明：剔除的设备与当前参与拼接的设备 */
    private String degradedFusionSummary;

    /** 本次拼接已启用 RX-FR1.2 remap 的设备 ID */
    private java.util.List<Long> distortionRemapDeviceIds;

    /** 本次拼接未应用 remap（无有效标定）的设备 ID */
    private java.util.List<Long> distortionPassthroughDeviceIds;

    /** 畸变校正应用情况说明 */
    private String distortionRemapSummary;
}
