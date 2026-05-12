package com.pvsystem.dto;

import lombok.Data;

/**
 * 视频设备查询DTO
 */
@Data
public class VideoDeviceDTO {

    private Long id;

    private String deviceName;

    private String deviceIp;

    private Integer devicePort;

    private String protocolType;

    private String deviceType;

    private String status;

    private String resolution;

    private Integer pageNum;

    private Integer pageSize;
}
