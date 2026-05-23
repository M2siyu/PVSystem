package com.pvsystem.controller;

import com.pvsystem.config.PvManagementProperties;
import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.constant.FusionSwitchConstants;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
import com.pvsystem.dto.FusionSwitchBatchResultDTO;
import com.pvsystem.dto.FusionSwitchExternalIntegrationDTO;
import com.pvsystem.dto.FusionSwitchHistoryVO;
import com.pvsystem.dto.FusionSwitchResultDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.FusionPlanService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 融合方案控制器：配置 CRUD、切换与审计日志。仅管理员 JWT 可访问（与前端路由一致）。
 */
@RestController
@RequestMapping("/api/v1/fusion/plan")
public class FusionPlanController {

    private final FusionPlanService fusionPlanService;
    private final JwtTokenProvider jwtTokenProvider;
    private final PvManagementProperties managementProperties;
    private final PvVideoProperties videoProperties;

    public FusionPlanController(FusionPlanService fusionPlanService,
                                JwtTokenProvider jwtTokenProvider,
                                PvManagementProperties managementProperties,
                                PvVideoProperties videoProperties) {
        this.fusionPlanService = fusionPlanService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.managementProperties = managementProperties;
        this.videoProperties = videoProperties;
    }

    private ApiResponse<?> requireAdmin(String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "仅管理员可操作融合方案配置");
        }
        return null;
    }

    @GetMapping("/list")
    public ApiResponse<List<FusionPlanVO>> getFusionPlanList(
            FusionPlanDTO query,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        return ApiResponse.success(fusionPlanService.getFusionPlanViewList(query));
    }

    /**
     * 设置方案配置激活状态：available=true 已激活（可在融合方案切换中执行生效）；false 禁用。
     */
    @PostMapping("/{id}/activation")
    public ApiResponse<Boolean> setPlanActivationAvailability(
            @PathVariable Long id,
            @RequestParam boolean available,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            fusionPlanService.setPlanActivationAvailability(id, available, operator);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public ApiResponse<FusionPlanVO> getFusionPlanById(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        FusionPlanVO plan = fusionPlanService.getFusionPlanViewById(id);
        if (plan != null) {
            return ApiResponse.success(plan);
        }
        return ApiResponse.error(404, "方案不存在");
    }

    /** 兼容：返回首个已生效方案；多方案请用 {@link #listEffectivePlans} */
    @GetMapping("/active")
    public ApiResponse<FusionPlanVO> getActivePlan(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        FusionPlan plan = fusionPlanService.getActivePlan();
        if (plan != null) {
            return ApiResponse.success(fusionPlanService.getFusionPlanViewById(plan.getId()));
        }
        return ApiResponse.success("当前无生效方案", null);
    }

    /** 当前所有已生效方案（可多选并存） */
    @GetMapping("/effective")
    public ApiResponse<List<FusionPlanVO>> listEffectivePlans(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        return ApiResponse.success(fusionPlanService.listEffectiveFusionPlanViews());
    }

    /**
     * @param operator 操作人（建议传当前登录用户名，写入审计日志）
     */
    @PostMapping
    public ApiResponse<Boolean> addFusionPlan(
            @RequestBody FusionPlan plan,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            fusionPlanService.addFusionPlan(plan, operator);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @PutMapping
    public ApiResponse<Boolean> updateFusionPlan(
            @RequestBody FusionPlan plan,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            fusionPlanService.updateFusionPlan(plan, operator);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> deleteFusionPlan(
            @PathVariable Long id,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            fusionPlanService.deleteFusionPlan(id, operator);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    /**
     * newName 可选；省略时后台按「原名+副本」生成唯一名称
     */
    @PostMapping("/copy/{id}")
    public ApiResponse<Boolean> copyFusionPlan(
            @PathVariable Long id,
            @RequestParam(required = false) String newName,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            fusionPlanService.copyFusionPlan(id, newName, operator);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    /**
     * 管理员界面执行方案生效（RX-FR2.2）。平滑模式下可通过 smoothDurationSeconds 覆盖方案默认过渡时长。
     */
    /**
     * 批量执行方案生效。planIds 为英文逗号分隔的方案 ID 列表。
     */
    @PostMapping("/switch/batch")
    public ApiResponse<FusionSwitchBatchResultDTO> switchFusionPlansBatch(
            @RequestParam String planIds,
            @RequestParam Integer switchMode,
            @RequestParam(required = false) Integer smoothDurationSeconds,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        List<Long> ids = parsePlanIdsParam(planIds);
        if (ids == null) {
            return ApiResponse.error(400, "planIds 格式无效: " + planIds);
        }
        try {
            FusionSwitchBatchResultDTO data = fusionPlanService.switchFusionPlansBatch(
                    ids, switchMode, smoothDurationSeconds, operator, FusionSwitchConstants.TRIGGER_MANUAL);
            return ApiResponse.success(data);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.error(500, e.getMessage());
        }
    }

    /**
     * 批量执行方案失效。planIds 为英文逗号分隔的方案 ID 列表；允许失效后无任何生效方案。
     */
    @PostMapping("/switch/deactivate/batch")
    public ApiResponse<FusionSwitchBatchResultDTO> deactivateFusionPlansBatch(
            @RequestParam String planIds,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        List<Long> ids = parsePlanIdsParam(planIds);
        if (ids == null) {
            return ApiResponse.error(400, "planIds 格式无效: " + planIds);
        }
        try {
            FusionSwitchBatchResultDTO data = fusionPlanService.deactivateFusionPlansBatch(
                    ids, operator, FusionSwitchConstants.TRIGGER_MANUAL);
            return ApiResponse.success(data);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @PostMapping("/switch")
    public ApiResponse<FusionSwitchResultDTO> switchFusionPlan(
            @RequestParam Long planId,
            @RequestParam Integer switchMode,
            @RequestParam(required = false) Integer smoothDurationSeconds,
            @RequestParam(required = false) String operator,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        try {
            FusionSwitchResultDTO data = fusionPlanService.switchFusionPlan(
                    planId, switchMode, smoothDurationSeconds, operator, FusionSwitchConstants.TRIGGER_MANUAL);
            return ApiResponse.success(data);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.error(500, e.getMessage());
        }
    }

    @GetMapping("/switch/history")
    public ApiResponse<List<FusionSwitchHistoryVO>> getSwitchHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        return ApiResponse.success(fusionPlanService.getSwitchHistory());
    }

    /**
     * 外部系统对接说明（不含令牌明文），供融合方案切换页展示。
     */
    @GetMapping("/switch/external-integration")
    public ApiResponse<FusionSwitchExternalIntegrationDTO> getSwitchExternalIntegration(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        String token = managementProperties.getApiToken();
        FusionSwitchExternalIntegrationDTO dto = new FusionSwitchExternalIntegrationDTO();
        dto.setApiEnabled(token != null && !token.isBlank());
        String base = videoProperties.getPublicBaseUrl();
        dto.setApiBaseUrl(base != null && !base.isBlank() ? base.replaceAll("/$", "") : "http://localhost:8080");
        dto.setSwitchEndpointPath("/api/v1/mgmt/fusion/plan/switch");
        dto.setTokenHeaderName("X-PV-Mgmt-Token");
        dto.setCallerIdHeaderName("X-External-Caller-Id");
        dto.setRequestBodyExample("{\"planId\":1,\"smoothDurationSeconds\":5}");
        dto.setTokenConfigHint("application.yml 中 pv.management.api-token，或环境变量 PV_MGMT_TOKEN");
        return ApiResponse.success(dto);
    }

    private static List<Long> parsePlanIdsParam(String planIds) {
        List<Long> ids = new java.util.ArrayList<>();
        if (planIds == null || planIds.isBlank()) {
            return ids;
        }
        for (String part : planIds.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(t));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return ids;
    }

    /** 融合方案配置 CRUD 操作日志 */
    @GetMapping("/operation/logs")
    public ApiResponse<List<FusionPlanOperationLogVO>> getOperationLogs(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        return ApiResponse.success(fusionPlanService.getFusionPlanOperationLogs());
    }
}
