package com.pvsystem.dto;

import lombok.Data;

/**
 * 融合方案内单台摄像机的畸变标定就绪状态（RX-FR1.2，按 device_id 关联）。
 */
@Data
public class FusionPlanCameraCalibVO {

    private Long deviceId;

    private String deviceName;

    /** 库内是否存在 camera_calibration 记录 */
    private boolean calibrationBound;

    /** 标定是否通过校验（validation_ok） */
    private boolean validationOk;

    /** 与 validationOk 一致：拼接链路将对此设备启用 FFmpeg remap */
    private boolean geometricCorrectionActive;

    private String validationMessage;

    /** 标定快照中的分辨率，如 2560x1440 */
    private String calibrationResolution;
}
