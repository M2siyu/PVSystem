package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class VideoProbeResult {
    private boolean success;
    private String message;
    /**
     * 失败时的归类代码，便于前端与运维识别：AUTH_FAILED、NETWORK_UNREACHABLE、TIMEOUT、IP_INVALID、DEVICE_REFUSED、OTHER 等。
     */
    private String failureCategory;
    private Integer width;
    private Integer height;
    private Double frameRate;
    private String videoCodec;
}
