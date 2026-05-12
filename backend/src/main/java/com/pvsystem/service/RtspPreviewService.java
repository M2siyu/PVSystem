package com.pvsystem.service;

import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoProbeResult;
import com.pvsystem.entity.VideoDevice;

import java.util.Optional;

/**
 * RTSP 探测与 HLS 预览（FFmpeg），用于实体摄像机接入测试。
 */
public interface RtspPreviewService {

    VideoProbeResult probe(VideoDevice device);

    /**
     * @param disableDistortionRemap 为 true 时不应用 RX-FR1.2 畸变 remap（仅原始/转码 HLS），用于畸变页「切换设备后须本会话重新上传」的预览。
     */
    PreviewSessionDTO startHlsPreview(VideoDevice device, boolean disableDistortionRemap);

    default PreviewSessionDTO startHlsPreview(VideoDevice device) {
        return startHlsPreview(device, false);
    }

    void stopHlsPreview(Long deviceId);

    PreviewSessionDTO getPreviewStatus(Long deviceId);

    Optional<Long> findAnyRunningDeviceId();
}
