package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.StreamBitrateConfigDTO;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.VideoStreamService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
