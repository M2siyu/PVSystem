package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.dto.StreamDistributionStartDTO;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.VideoStreamService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 视频流分发控制器
 * 对应RX-FR2.3 视频流分发
 * 接口: RX-IFA1 融合视频流输出接口
 */
@RestController
@RequestMapping("/api/v1/stream")
public class VideoStreamController {

    private final VideoStreamService videoStreamService;
    private final JwtTokenProvider jwtTokenProvider;

    public VideoStreamController(VideoStreamService videoStreamService,
                                 JwtTokenProvider jwtTokenProvider) {
        this.videoStreamService = videoStreamService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @GetMapping("/fusion-panoramas")
    public ApiResponse<List<FusionPanoramaSessionDTO>> listFusionPanoramas() {
        return ApiResponse.success(videoStreamService.listFusionPanoramaSessions());
    }

    @PostMapping("/start")
    public ApiResponse<String> startDistributionService(@RequestBody(required = false) StreamDistributionStartDTO dto) {
        StreamDistributionStartDTO body = dto != null ? dto : new StreamDistributionStartDTO();
        if (body.getFusionPlanId() == null) {
            return ApiResponse.error(400, "请选择要分发的融合全景：请求体 fusionPlanId 不能为空");
        }
        boolean result = videoStreamService.startDistributionService(body);
        if (result) {
            return ApiResponse.success("分发服务已启动：已绑定所选融合方案的全景流，WebRTC / HTTP-FLV / HLS 三路对外输出");
        }
        return ApiResponse.error("启动失败：所选方案（ID=" + body.getFusionPlanId() + "）下融合拼接未运行或 HLS 未就绪，请先在「视频融合处理」中启动对应方案的拼接");
    }

    @PostMapping("/stop")
    public ApiResponse<String> stopDistributionService() {
        boolean result = videoStreamService.stopDistributionService();
        return result ? ApiResponse.<String>success("分发服务已停止") : ApiResponse.error("停止失败");
    }

    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> getDistributionStatus() {
        Map<String, Object> status = videoStreamService.getDistributionStatus();
        return ApiResponse.success(status);
    }

    @GetMapping("/connections")
    public ApiResponse<Integer> getCurrentConnections() {
        int connections = videoStreamService.getCurrentConnections();
        return ApiResponse.success(connections);
    }

    @GetMapping("/bandwidth")
    public ApiResponse<Map<String, Object>> getBandwidthUsage() {
        Map<String, Object> usage = videoStreamService.getBandwidthUsage();
        return ApiResponse.success(usage);
    }

    @GetMapping("/config/bitrate")
    public ApiResponse<StreamBitrateConfigDTO> getBitrateConfig(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "仅管理员可查看码率策略");
        }
        return ApiResponse.success(videoStreamService.getBitrateConfig());
    }

    /**
     * 管理员切换 ABR / 固定码率模式。
     */
    @PutMapping("/config/bitrate")
    public ApiResponse<String> updateBitrateConfig(
            @RequestBody StreamBitrateConfigDTO dto,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "仅管理员可切换码率模式");
        }
        try {
            String user = "admin";
            videoStreamService.updateBitrateConfig(dto, user);
            return ApiResponse.success("码率策略已更新");
        } catch (IllegalArgumentException ex) {
            return ApiResponse.error(400, ex.getMessage());
        }
    }
}
