package com.pvsystem.controller;

import com.pvsystem.constant.FusionCoordinateApiConstants;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.CoordinateMappingDTO;
import com.pvsystem.dto.FusionCoordinateApiCallLogVO;
import com.pvsystem.dto.PageResult;
import com.pvsystem.dto.WorldCoordinateDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.CoordinateQueryService;
import com.pvsystem.service.FusionCoordinateApiLogService;
import com.pvsystem.service.FusionPlanService;
import com.pvsystem.service.MaskImageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 融合点坐标查询（RX-FR2.4 / RX-IFA1）。
 * <p>
 * 外部调用方（数字仿真支撑系统、全景资源仿真模拟系统）请先使用 {@code POST /api/v1/auth/login}
 * 获取 JWT，再在请求头携带 {@code Authorization: Bearer &lt;token&gt;}；
 * 可选请求头 {@link FusionCoordinateApiConstants#HEADER_CALLER_SYSTEM} 标识调用方系统便于审计。
 * </p>
 */
@RestController
@RequestMapping("/api/v1/fusion/point")
public class CoordinateQueryController {

    private final CoordinateQueryService coordinateQueryService;
    private final FusionPlanService fusionPlanService;
    private final JwtTokenProvider jwtTokenProvider;
    private final MaskImageService maskImageService;
    private final FusionCoordinateApiLogService fusionCoordinateApiLogService;

    public CoordinateQueryController(CoordinateQueryService coordinateQueryService,
                                     FusionPlanService fusionPlanService,
                                     JwtTokenProvider jwtTokenProvider,
                                     MaskImageService maskImageService,
                                     FusionCoordinateApiLogService fusionCoordinateApiLogService) {
        this.coordinateQueryService = coordinateQueryService;
        this.fusionPlanService = fusionPlanService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.maskImageService = maskImageService;
        this.fusionCoordinateApiLogService = fusionCoordinateApiLogService;
    }

    /**
     * 融合点坐标查询（Query 参数形式，config_id 与需求规格标识一致）。
     */
    @GetMapping("/coordinate")
    public ResponseEntity<ApiResponse<CoordinateMappingDTO>> queryCoordinateByConfigId(
            @RequestParam("config_id") Long configId,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = FusionCoordinateApiConstants.HEADER_CALLER_SYSTEM, required = false) String callerSystem) {
        return executeCoordinateQuery(configId, authorization, callerSystem);
    }

    /**
     * 融合点坐标查询（路径变量形式，与 REST 资源定位一致）。
     */
    @GetMapping("/{configId}/mapping")
    public ResponseEntity<ApiResponse<CoordinateMappingDTO>> queryCoordinateByPath(
            @PathVariable Long configId,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = FusionCoordinateApiConstants.HEADER_CALLER_SYSTEM, required = false) String callerSystem) {
        return executeCoordinateQuery(configId, authorization, callerSystem);
    }

    /**
     * 返回当前 Mask 完整 URL（需方案存在；不校验激活状态，便于排障）。
     */
    @GetMapping("/{configId}/mask")
    public ApiResponse<String> getMaskImageUrl(@PathVariable Long configId) {
        String maskUrl = coordinateQueryService.getPublicMaskImageUrl(configId);
        if (maskUrl == null) {
            return ApiResponse.error(404, FusionCoordinateApiConstants.MSG_CONFIG_INVALID);
        }
        return ApiResponse.success(maskUrl);
    }

    /**
     * 灰度 PNG Mask 字节流（与 {@link CoordinateMappingDTO#getMaskImageUrl()} 指向同一资源）。
     */
    @GetMapping(value = "/{configId}/mask.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getMaskPng(@PathVariable Long configId) {
        FusionPlan plan = fusionPlanService.getFusionPlanById(configId);
        if (plan == null) {
            return ResponseEntity.notFound().build();
        }
        byte[] png = maskImageService.generateGrayscaleMaskPng(plan);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header("Cache-Control", "public, max-age=3600")
                .body(png);
    }

    /**
     * 全景像素 → 世界坐标（毫米）；须为当前激活方案；映射规则与坐标查询中的 DEMO 模式一致。
     */
    @GetMapping("/{configId}/world")
    public ResponseEntity<ApiResponse<WorldCoordinateDTO>> worldFromPixel(
            @PathVariable Long configId,
            @RequestParam("pixel_x") double pixelX,
            @RequestParam("pixel_y") double pixelY,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = FusionCoordinateApiConstants.HEADER_CALLER_SYSTEM, required = false) String callerSystem) {
        long t0 = System.nanoTime();
        String caller = callerSystem != null && !callerSystem.isBlank() ? callerSystem.trim() : "UNKNOWN";
        try {
            if (!jwtTokenProvider.validateToken(authorization)) {
                long ms = elapsedMs(t0);
                fusionCoordinateApiLogService.record(caller, authorization, configId, false, 401, ms,
                        FusionCoordinateApiConstants.MSG_TOKEN_INVALID);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.error(401, FusionCoordinateApiConstants.MSG_TOKEN_INVALID));
            }
            FusionPlan plan = fusionPlanService.getFusionPlanById(configId);
            if (plan == null || !Integer.valueOf(1).equals(plan.getIsActive())) {
                long ms = elapsedMs(t0);
                fusionCoordinateApiLogService.record(caller, authorization, configId, false, 404, ms,
                        FusionCoordinateApiConstants.MSG_CONFIG_INVALID);
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(404, FusionCoordinateApiConstants.MSG_CONFIG_INVALID));
            }
            WorldCoordinateDTO data = coordinateQueryService.queryWorldFromPixel(plan, pixelX, pixelY);
            long ms = elapsedMs(t0);
            fusionCoordinateApiLogService.record(caller, authorization, configId, true, 200, ms, null);
            return ResponseEntity.ok(ApiResponse.success(data));
        } catch (IllegalStateException ex) {
            long ms = elapsedMs(t0);
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            fusionCoordinateApiLogService.record(caller, authorization, configId, false, 400, ms, msg);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(400, msg));
        } catch (Exception ex) {
            long ms = elapsedMs(t0);
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            fusionCoordinateApiLogService.record(caller, authorization, configId, false, 500, ms, msg);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(500, "像素映射处理失败"));
        }
    }

    @GetMapping("/coordinate-call-logs")
    public ApiResponse<PageResult<FusionCoordinateApiCallLogVO>> listCoordinateCallLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "仅管理员可查看融合坐标 API 调用日志");
        }
        return ApiResponse.success(fusionCoordinateApiLogService.page(page, size));
    }

    private ResponseEntity<ApiResponse<CoordinateMappingDTO>> executeCoordinateQuery(Long configId,
                                                                                     String authorization,
                                                                                     String callerSystem) {
        long t0 = System.nanoTime();
        String caller = callerSystem != null && !callerSystem.isBlank() ? callerSystem.trim() : "UNKNOWN";
        try {
            if (!jwtTokenProvider.validateToken(authorization)) {
                long ms = elapsedMs(t0);
                fusionCoordinateApiLogService.record(caller, authorization, configId, false, 401, ms,
                        FusionCoordinateApiConstants.MSG_TOKEN_INVALID);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.error(401, FusionCoordinateApiConstants.MSG_TOKEN_INVALID));
            }

            FusionPlan plan = fusionPlanService.getFusionPlanById(configId);
            if (plan == null || !Integer.valueOf(1).equals(plan.getIsActive())) {
                long ms = elapsedMs(t0);
                fusionCoordinateApiLogService.record(caller, authorization, configId, false, 404, ms,
                        FusionCoordinateApiConstants.MSG_CONFIG_INVALID);
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(404, FusionCoordinateApiConstants.MSG_CONFIG_INVALID));
            }

            CoordinateMappingDTO data = coordinateQueryService.buildCoordinateMapping(plan);
            long ms = elapsedMs(t0);
            fusionCoordinateApiLogService.record(caller, authorization, configId, true, 200, ms, null);
            return ResponseEntity.ok(ApiResponse.success(data));
        } catch (Exception ex) {
            long ms = elapsedMs(t0);
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            fusionCoordinateApiLogService.record(caller, authorization, configId, false, 500, ms, msg);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(500, "融合点坐标查询处理失败"));
        }
    }

    private static long elapsedMs(long t0Nano) {
        return (System.nanoTime() - t0Nano) / 1_000_000L;
    }
}
