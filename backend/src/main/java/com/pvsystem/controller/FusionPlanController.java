package com.pvsystem.controller;

import com.pvsystem.constant.FusionSwitchConstants;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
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

    public FusionPlanController(FusionPlanService fusionPlanService, JwtTokenProvider jwtTokenProvider) {
        this.fusionPlanService = fusionPlanService;
        this.jwtTokenProvider = jwtTokenProvider;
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
    public ApiResponse<List<FusionPlan>> getFusionPlanList(
            FusionPlanDTO query,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        List<FusionPlan> list = fusionPlanService.getFusionPlanList(query);
        return ApiResponse.success(list);
    }

    /**
     * 设置方案激活状态：available=true 已激活（可供融合切换使用）；false 禁用。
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
    public ApiResponse<FusionPlan> getFusionPlanById(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        FusionPlan plan = fusionPlanService.getFusionPlanById(id);
        if (plan != null) {
            return ApiResponse.success(plan);
        }
        return ApiResponse.error(404, "方案不存在");
    }

    @GetMapping("/active")
    public ApiResponse<FusionPlan> getActivePlan(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<?> denied = requireAdmin(authorization);
        if (denied != null) {
            return ApiResponse.error(denied.getCode(), denied.getMessage());
        }
        FusionPlan plan = fusionPlanService.getActivePlan();
        if (plan != null) {
            return ApiResponse.success(plan);
        }
        return ApiResponse.error(404, "无激活方案");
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
     * 管理员界面触发切换（RX-FR2.2）。平滑模式下可通过 smoothDurationSeconds 覆盖方案默认过渡时长。
     */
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
