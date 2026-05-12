package com.pvsystem.service;

import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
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

    FusionPlan getFusionPlanById(Long id);

    FusionPlan getActivePlan();

    /**
     * 融合配置中「已激活」可供使用的方案列表（enabled 为 null 或 1），含当前全景采用标记 isActive。
     */
    List<FusionPlan> listActivatedFusionPlans();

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
     * 设置方案「激活状态」：已激活（可供融合切换使用）或禁用（不参与切换；若原为已采用方案则清除采用标记）。
     */
    void setPlanActivationAvailability(Long id, boolean available, String operator);

    /**
     * 融合方案切换（RX-FR2.2）：支持立即 / 平滑；切换历史始终落库。
     *
     * @param smoothDurationSeconds 平滑过渡秒数，可选；立即模式忽略
     * @param triggerSource         {@link com.pvsystem.constant.FusionSwitchConstants#TRIGGER_MANUAL} 或 API
     */
    FusionSwitchResultDTO switchFusionPlan(Long planId, Integer switchMode, Integer smoothDurationSeconds,
                                           String operator, String triggerSource);

    List<FusionSwitchHistoryVO> getSwitchHistory();

    /** 融合方案配置 CRUD 操作日志（最近 100 条） */
    List<FusionPlanOperationLogVO> getFusionPlanOperationLogs();
}
