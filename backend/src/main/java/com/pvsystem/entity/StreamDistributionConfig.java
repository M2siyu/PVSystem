package com.pvsystem.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * 全景视频流分发全局配置（单行，id 固定为 1）。
 * 码率模式仅管理员可切换；持久化至 H2 供重启后保持。
 */
@Data
@Entity
@Table(name = "stream_distribution_config")
public class StreamDistributionConfig {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id = SINGLETON_ID;

    /** ABR | FIXED */
    @Column(length = 16, nullable = false)
    private String bitrateMode = "ABR";

    /** 固定码率模式下生效（kbps） */
    private Integer fixedBitrateKbps = 6144;

    private LocalDateTime updateTime;

    @Column(length = 64)
    private String updateBy;
}
