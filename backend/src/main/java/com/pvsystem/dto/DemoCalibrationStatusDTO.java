package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * RX-FR1.2 畸变校正页状态：标定文件与内参展示。
 * 是否做几何校正由「设备是否已绑定并通过校验的标定」与预览接口参数共同决定（见预览 disableDistortionRemap）。
 */
@Data
public class DemoCalibrationStatusDTO {

    private Long deviceId;

    private String fileName;

    private Long sizeBytes;

    private LocalDateTime uploadedAt;

    /** NONE / VALID / INVALID */
    private String validationStatus;

    private String validationMessage;

    /** 当前是否对已校验标定启用几何校正（与 validationStatus=VALID 一致） */
    private Boolean geometricCorrectionActive;

    /**
     * 库内已校验标定快照（fx/fy/cx/cy、k1–k3、p1/p2、image_width/height 等）；无有效标定时不返回或为空 Map。
     */
    private Map<String, Object> intrinsicParameters;

    /** 对 intrinsic 来源 JSON 再次执行与上传相同的规则校验 */
    private Boolean intrinsicSnapshotValidationOk;

    private String intrinsicSnapshotValidationMessage;
}
