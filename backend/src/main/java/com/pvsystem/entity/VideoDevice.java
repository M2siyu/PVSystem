package com.pvsystem.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * 视频设备实体类
 * 对应 RX-FR1.1 视频采集与管理
 */
@Data
@Entity
@Table(name = "video_device")
public class VideoDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String deviceName;

    private String deviceIp;

    private Integer devicePort;

    private String protocolType;

    private String deviceType;

    private String username;

    /**
     * 仅在写入接口接收密码；列表与详情接口不回显。
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(length = 256)
    private String password;

    /**
     * RTSP 路径，例如 /Streaming/Channels/101 或 /stream1
     */
    @Column(length = 512)
    private String rtspPath;

    private String status;

    /**
     * 设备厂商原始流地址（可选）
     */
    @Column(length = 1024)
    private String streamUrl;

    private Double signalStrength;

    private Integer frameRate;

    private String resolution;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /**
     * 最近一次心跳/探测成功时间，用于管理员查看连接活性。
     */
    private LocalDateTime lastHeartbeatAt;

    @Column(length = 512)
    private String remark;
}
