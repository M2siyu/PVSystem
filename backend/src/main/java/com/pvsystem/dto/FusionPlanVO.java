package com.pvsystem.dto;

import com.pvsystem.entity.FusionPlan;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 融合方案对外视图：持久化字段 + 方案内各摄像机标定就绪摘要（方案 A）。
 */
@Data
public class FusionPlanVO {

    private Long id;
    private String planName;
    private String planType;
    private String cameraIds;
    private String outputResolution;
    private Integer outputFrameRate;
    private Integer outputBitrate;
    private String fusionType;
    private String seamStrategy;
    private String maskImageSize;
    private String maskImageFormat;
    private Integer isActive;
    private Integer enabled;
    private Integer switchMode;
    private Integer switchDuration;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private String remark;

    /**
     * 1 或 null：参与融合的摄像机须均已通过标定校验；0：允许无标定（拼接时对无标定路使用原图）。
     */
    private Integer requireCalibration;

    /** 方案内各摄像机标定状态（与 cameraIds 顺序一致） */
    private List<FusionPlanCameraCalibVO> cameraCalibrations = new ArrayList<>();

    /** 在 requireCalibration 策略下是否满足启动融合拼接条件 */
    private boolean calibrationReady;

    /** 人类可读摘要，如「2/2 已标定」 */
    private String calibrationSummary;

    public static FusionPlanVO fromEntity(FusionPlan plan) {
        FusionPlanVO vo = new FusionPlanVO();
        if (plan == null) {
            return vo;
        }
        vo.setId(plan.getId());
        vo.setPlanName(plan.getPlanName());
        vo.setPlanType(plan.getPlanType());
        vo.setCameraIds(plan.getCameraIds());
        vo.setOutputResolution(plan.getOutputResolution());
        vo.setOutputFrameRate(plan.getOutputFrameRate());
        vo.setOutputBitrate(plan.getOutputBitrate());
        vo.setFusionType(plan.getFusionType());
        vo.setSeamStrategy(plan.getSeamStrategy());
        vo.setMaskImageSize(plan.getMaskImageSize());
        vo.setMaskImageFormat(plan.getMaskImageFormat());
        vo.setIsActive(plan.getIsActive());
        vo.setEnabled(plan.getEnabled());
        vo.setSwitchMode(plan.getSwitchMode());
        vo.setSwitchDuration(plan.getSwitchDuration());
        vo.setCreateTime(plan.getCreateTime());
        vo.setUpdateTime(plan.getUpdateTime());
        vo.setRemark(plan.getRemark());
        vo.setRequireCalibration(plan.getRequireCalibration());
        return vo;
    }
}
