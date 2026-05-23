package com.pvsystem.service;

import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.dto.FusionSwitchBatchResultDTO;
import com.pvsystem.dto.FusionSwitchHistoryVO;
import com.pvsystem.dto.FusionSwitchResultDTO;
import com.pvsystem.entity.FusionPlan;

import java.util.List;

/**
 * 融合方案服务接口
 * 对应RX-FR2.1 融合方案配置
 */
public interface FusionPlanService {

    List<FusionPlan> getFusionPlanList(FusionPlanDTO query);

    /** 含各摄像机标定就绪摘要（方案 A） */
    List<FusionPlanVO> getFusionPlanViewList(FusionPlanDTO query);

    FusionPlan getFusionPlanById(Long id);

    FusionPlanVO getFusionPlanViewById(Long id);

    FusionPlan getActivePlan();

    /**
     * 视频融合拼接等模块可选方案：已生效（isActive=1）且未禁用（enabled 为 null 或 1）。
     */
    List<FusionPlan> listActivatedFusionPlans();

    List<FusionPlanVO> listActivatedFusionPlanViews();

    boolean isPlanAvailableForFusion(FusionPlan plan);

    /**
     * 解析方案 cameraIds 字段（英文或中文逗号分隔）为摄像机 ID 列表。
     */
    List<Long> parseCameraIds(String raw);

    /**
     * @param operator 操作人（前端传登录名，用于审计）
     */
    void addFusionPlan(FusionPlan plan, String operator);

    void updateFusionPlan(FusionPlan plan, String operator);

    void deleteFusionPlan(Long id, String operator);

    /**
     * @param newName 可为空，空则自动使用「原名+副本」，并保证名称唯一
     */
    void copyFusionPlan(Long id, String newName, String operator);

    /**
     * 设置方案配置「激活状态」：已激活（可执行生效）或禁用（不可生效；若原为已生效则清除 isActive）。
     */
    void setPlanActivationAvailability(Long id, boolean available, String operator);

    /**
     * 融合方案生效（RX-FR2.2）：将目标方案设为已生效，不取消其他已生效方案；历史落库。
     *
     * @param smoothDurationSeconds 平滑模式下可选过渡秒数（Demo 示意）；立即模式忽略
     * @param triggerSource         {@link com.pvsystem.constant.FusionSwitchConstants#TRIGGER_MANUAL} 或 API
     */
    FusionSwitchResultDTO switchFusionPlan(Long planId, Integer switchMode, Integer smoothDurationSeconds,
                                           String operator, String triggerSource);

    /**
     * 批量生效：平滑模式下仅示意一次过渡，再在同一事务内标记全部目标方案。
     */
    FusionSwitchBatchResultDTO switchFusionPlansBatch(List<Long> planIds, Integer switchMode,
                                                      Integer smoothDurationSeconds, String operator,
                                                      String triggerSource);

    /**
     * 批量失效：清除 isActive，允许系统中无任何生效方案。
     */
    FusionSwitchBatchResultDTO deactivateFusionPlansBatch(List<Long> planIds, String operator,
                                                          String triggerSource);

    /** 当前所有已生效方案（isActive=1 且未禁用） */
    List<FusionPlan> listEffectiveFusionPlans();

    List<FusionPlanVO> listEffectiveFusionPlanViews();

    List<FusionSwitchHistoryVO> getSwitchHistory();

    /** 融合方案配置 CRUD 操作日志（最近 100 条） */
    List<FusionPlanOperationLogVO> getFusionPlanOperationLogs();
}
