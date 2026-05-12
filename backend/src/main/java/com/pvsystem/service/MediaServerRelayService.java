package com.pvsystem.service;

import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.entity.VideoDevice;

import java.util.Optional;

/**
 * 将单路 FFmpeg 拉流转推到 RTMP（SRS / ZLMediaKit 等），由流媒体服务器提供 HLS / HTTP-FLV / WebRTC 播放地址。
 */
public interface MediaServerRelayService {

    PreviewSessionDTO startRelay(VideoDevice device, String ffmpegInputUrl, Optional<DistortionRemapArtifacts> remapArtifacts);

    void stopRelay(long deviceId);

    void stopAllRelays();

    PreviewSessionDTO getRelayStatus(long deviceId);

    boolean isRelaying(long deviceId);

    Optional<Long> findAnyRunningRelayDeviceId();
}
