package com.pvsystem.controller;

import com.pvsystem.config.PvManagementProperties;
import com.pvsystem.constant.FusionSwitchConstants;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.FusionSwitchApiRequest;
import com.pvsystem.dto.FusionSwitchResultDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.service.FusionPlanService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理服务 REST：外部业务系统在持有合法令牌时可触发融合方案切换（RX-FR2.2），无需人工登录界面。
 * <p>
 * 鉴权：请求头 {@code X-PV-Mgmt-Token} 与配置项 {@code pv.management.api-token} 完全一致。
 * 可选请求头 {@code X-External-Caller-Id}：写入切换历史「操作人」字段，便于区分调用方。
 * <p>
 * 请求体推荐：{@code planId} + {@code smoothDurationSeconds}（1～120），无需管理员登录即可对目标方案执行平滑生效。
 */
@RestController
@RequestMapping("/api/v1/mgmt/fusion/plan")
public class FusionSwitchMgmtController {

    private final FusionPlanService fusionPlanService;
    private final PvManagementProperties managementProperties;

    public FusionSwitchMgmtController(FusionPlanService fusionPlanService,
                                      PvManagementProperties managementProperties) {
        this.fusionPlanService = fusionPlanService;
        this.managementProperties = managementProperties;
    }

    @PostMapping("/switch")
    public ApiResponse<FusionSwitchResultDTO> switchPlan(
            @RequestHeader(value = "X-PV-Mgmt-Token", required = false) String token,
            @RequestHeader(value = "X-External-Caller-Id", required = false) String callerId,
            @RequestBody(required = false) FusionSwitchApiRequest body) {
        String configured = managementProperties.getApiToken();
        if (configured == null || configured.isBlank()) {
            return ApiResponse.error(503, "管理服务未启用：未配置 pv.management.api-token");
        }
        if (token == null || !configured.equals(token.trim())) {
            return ApiResponse.error(403, "管理服务令牌无效或未授权");
        }
        if (body == null || body.getPlanId() == null) {
            return ApiResponse.error(400, "请求体需包含 planId；平滑生效请同时传 smoothDurationSeconds（1～120）");
        }

        int switchMode;
        Integer smoothSeconds = body.getSmoothDurationSeconds();
        if (body.getSwitchMode() != null) {
            switchMode = body.getSwitchMode();
        } else if (smoothSeconds != null && smoothSeconds > 0) {
            switchMode = FusionSwitchConstants.MODE_SMOOTH;
        } else {
            switchMode = FusionSwitchConstants.MODE_IMMEDIATE;
            smoothSeconds = null;
        }

        String operator = callerId != null && !callerId.isBlank()
                ? callerId.trim()
                : "外部业务系统(API)";

        FusionPlan targetPlan = fusionPlanService.getFusionPlanById(body.getPlanId());
        if (targetPlan == null) {
            return ApiResponse.error(400, "方案不存在");
        }
        if (Integer.valueOf(0).equals(targetPlan.getEnabled())) {
            return ApiResponse.error(400, "方案已禁用，无法生效");
        }

        try {
            FusionSwitchResultDTO data = fusionPlanService.switchFusionPlan(
                    body.getPlanId(),
                    switchMode,
                    smoothSeconds,
                    operator,
                    FusionSwitchConstants.TRIGGER_API);
            return ApiResponse.success(data);
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.error(500, e.getMessage());
        }
    }
}
