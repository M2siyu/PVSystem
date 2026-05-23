package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 一路视频的多协议播放地址（ZLM 直链 + 可选对外稳定 HLS 别名）。
 */
@Data
@Builder
public class StreamPlaybackUrlsDTO {
    private String hls;
    private String httpFlv;
    private String webrtc;
    private String rtsp;
    /** 分发服务运行时的稳定 HLS 别名，形如 {@code http://host/panorama/hls.m3u8} */
    private String aliasHls;
}
