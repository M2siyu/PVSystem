package com.pvsystem.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.LocalDateTime;

/**
 * 摄像机标定参数持久化（RX-FR1.2 畸变校正）
 * 与视频采集模块中的 deviceId 一一对应；重启后自动加载。
 */
@Data
@Entity
@Table(name = "camera_calibration", uniqueConstraints = {
        @UniqueConstraint(name = "uk_camera_calibration_device", columnNames = {"device_id"})
})
public class CameraCalibration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "file_name", length = 512)
    private String fileName;

    /** 相对 calibration 根目录的路径片段，例如 device-12/calib.yaml */
    @Column(name = "stored_relative_path", length = 1024)
    private String storedRelativePath;

    private Long sizeBytes;

    private LocalDateTime uploadedAt;

    @Column(name = "validation_ok", nullable = false)
    private boolean validationOk;

    @Column(name = "validation_message", length = 1024)
    private String validationMessage;

    /** 校验通过后的规范化 JSON（便于审计与下游读取） */
    @Column(name = "normalized_params_json", columnDefinition = "CLOB")
    private String normalizedParamsJson;
}
