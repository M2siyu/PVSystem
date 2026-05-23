package com.pvsystem.service;

import com.pvsystem.dto.FusionPlanCameraCalibVO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.VideoDevice;

import java.util.List;

/**
 * RX-FR1.2 与融合方案（RX-FR2.1）衔接：按 device_id 汇总标定就绪状态并校验方案。
 */
public interface CameraCalibrationReadinessService {

    boolean isRequireCalibration(FusionPlan plan);

    List<FusionPlanCameraCalibVO> buildCameraCalibViews(List<Long> deviceIdsInOrder);

    void enrichFusionPlanView(FusionPlanVO vo);

    /**
     * 保存/更新方案时：若要求标定，则方案内全部摄像机须 validation_ok。
     */
    void assertPlanCamerasCalibratedForSave(FusionPlan plan, List<Long> cameraIds);

    /**
     * 启动融合拼接前：对将参与拼接的健康设备校验标定（尊重 requireCalibration）。
     */
    void assertDevicesReadyForFusionStitch(FusionPlan plan, List<VideoDevice> devicesInOrder);
}
