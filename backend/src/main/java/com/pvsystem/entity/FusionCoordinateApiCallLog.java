package com.pvsystem.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * 融合点坐标查询 API 调用日志（外部系统回调追溯，RX-FR2.4）。
 */
@Data
@Entity
@Table(name = "fusion_coordinate_api_call_log")
public class FusionCoordinateApiCallLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 调用时间 */
    private LocalDateTime callTime;

    /** 调用方系统标识（请求头 X-Caller-System，缺省为 UNKNOWN） */
    @Column(length = 128)
    private String callerSystemId;

    /** 访问 Token 脱敏摘要 */
    @Column(length = 128)
    private String tokenMasked;

    /** 融合方案 config_id */
    private Long configId;

    /** 是否成功 */
    private Boolean success;

    /** HTTP 状态或业务归一码（200/401/404/500） */
    private Integer httpStatus;

    /** 响应耗时（毫秒） */
    private Long durationMs;

    /** 失败时简要原因 */
    @Column(length = 512)
    private String errorMessage;
}
