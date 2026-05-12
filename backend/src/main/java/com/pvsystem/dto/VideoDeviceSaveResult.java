package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 添加/编辑设备后的持久化结果与最近一次流探测结果（用于前端提示连接是否成功）。
 */
@Data
@Builder
public class VideoDeviceSaveResult {
    private Long deviceId;
    private VideoProbeResult probeResult;
    private boolean persisted;
}
