package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.DemoCalibrationStatusDTO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.dto.FusionStitchByPlanDTO;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.DemoProcessingService;
import com.pvsystem.service.FusionPlanService;
import com.pvsystem.service.FusionStitchPlanService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * RX-FR1.2 畸变校正（参数上传、校验、状态）与融合预览相关接口。
 */
@RestController
@RequestMapping("/api/v1/demo/processing")
public class DemoProcessingController {

    private final DemoProcessingService demoProcessingService;
    private final FusionPlanService fusionPlanService;
    private final FusionStitchPlanService fusionStitchPlanService;
    private final JwtTokenProvider jwtTokenProvider;

    public DemoProcessingController(DemoProcessingService demoProcessingService,
                                    FusionPlanService fusionPlanService,
                                    FusionStitchPlanService fusionStitchPlanService,
                                    JwtTokenProvider jwtTokenProvider) {
        this.demoProcessingService = demoProcessingService;
        this.fusionPlanService = fusionPlanService;
        this.fusionStitchPlanService = fusionStitchPlanService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @PostMapping("/calibration/upload")
    public ApiResponse<String> uploadCalibration(@RequestParam Long deviceId,
                                               @RequestParam("file") MultipartFile file,
                                               @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<String> denied = adminWriteDenied(authorization);
        if (denied != null) {
            return denied;
        }
        try {
            demoProcessingService.saveCalibrationFile(deviceId, file);
            return ApiResponse.success("上传成功");
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (IOException e) {
            return ApiResponse.error(500, "保存失败: " + e.getMessage());
        }
    }

    @GetMapping("/calibration/{deviceId}")
    public ApiResponse<DemoCalibrationStatusDTO> calibrationStatus(@PathVariable Long deviceId) {
        return ApiResponse.success(demoProcessingService.getCalibrationStatus(deviceId));
    }

    /** 已通过标定校验（validation_ok）的设备 ID，供融合方案配置等模块展示 */
    @GetMapping("/calibration/bound-device-ids")
    public ApiResponse<List<Long>> boundCalibrationDeviceIds() {
        return ApiResponse.success(demoProcessingService.listBoundCalibrationDeviceIds());
    }

    @DeleteMapping("/calibration/{deviceId}")
    public ApiResponse<String> unbindCalibration(@PathVariable Long deviceId,
                                                 @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<String> denied = adminWriteDenied(authorization);
        if (denied != null) {
            return denied;
        }
        try {
            demoProcessingService.unbindCalibration(deviceId);
            return ApiResponse.success("已解除绑定");
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    /**
     * 视频融合页可选方案列表：仅在「融合方案切换」中已执行生效（isActive=1）且未禁用的方案。
     */
    @GetMapping("/fusion/plans-activated")
    public ApiResponse<List<FusionPlanVO>> fusionPlansActivated() {
        return ApiResponse.success(fusionPlanService.listActivatedFusionPlanViews());
    }

    /**
     * 按所选融合方案启动双路拼接：自动剔除故障摄像机，使用方案内其余健康源继续融合，并向管理员推送告警。
     */
    @PostMapping("/fusion-stitch/start-by-plan")
    public ApiResponse<PreviewSessionDTO> startFusionStitchByPlan(@RequestBody FusionStitchByPlanDTO body) {
        if (body == null || body.getPlanId() == null) {
            return ApiResponse.error(400, "planId 不能为空");
        }
        try {
            return ApiResponse.success(fusionStitchPlanService.startStitchByPlan(body));
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.error(400, e.getMessage());
        } catch (Exception e) {
            return ApiResponse.error(500, e.getMessage());
        }
    }

    @PostMapping("/fusion-stitch/stop")
    public ApiResponse<String> stopFusionStitch() {
        fusionStitchPlanService.stopFusionStitch();
        return ApiResponse.success("已停止全部融合拼接");
    }

    @PostMapping("/fusion-stitch/stop-by-plan")
    public ApiResponse<String> stopFusionStitchByPlan(@RequestParam("planId") Long planId) {
        if (planId == null) {
            return ApiResponse.error(400, "planId 不能为空");
        }
        fusionStitchPlanService.stopFusionStitch(planId);
        return ApiResponse.success("已停止该方案的融合拼接");
    }

    /**
     * 查询指定方案当前融合 FFmpeg 是否在跑；用于前端在长时间预览时检测进程退出并自动重连。
     */
    @GetMapping("/fusion-stitch/status")
    public ApiResponse<PreviewSessionDTO> fusionStitchStatus(@RequestParam("planId") Long planId) {
        if (planId == null) {
            return ApiResponse.error(400, "planId 不能为空");
        }
        return ApiResponse.success(fusionStitchPlanService.getFusionStitchStatus(planId));
    }

    private ApiResponse<String> adminWriteDenied(String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "仅管理员可上传、更新或解除摄像机标定参数绑定");
        }
        return null;
    }
}
