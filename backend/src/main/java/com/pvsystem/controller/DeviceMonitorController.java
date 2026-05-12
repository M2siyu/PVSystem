package com.pvsystem.controller;

import com.pvsystem.dto.AlertRuleDTO;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.DeviceStatusDTO;
import com.pvsystem.dto.MonitorAlertVO;
import com.pvsystem.dto.MonitorOperationLogVO;
import com.pvsystem.dto.MonitorStatusSummaryDTO;
import com.pvsystem.dto.RemoteRebootRequest;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.DeviceMonitorService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 设备状态监控（RX-FR3.1），仅管理员可操作。
 */
@RestController
@RequestMapping("/api/v1/monitor/device")
public class DeviceMonitorController {

    private final DeviceMonitorService deviceMonitorService;
    private final JwtTokenProvider jwtTokenProvider;

    public DeviceMonitorController(DeviceMonitorService deviceMonitorService,
                                   JwtTokenProvider jwtTokenProvider) {
        this.deviceMonitorService = deviceMonitorService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    private boolean denyIfNotAdmin(String authorization, ApiResponse<?> errHolder) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            errHolder.setCode(401);
            errHolder.setMessage("未授权");
            return true;
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            errHolder.setCode(403);
            errHolder.setMessage("需要管理员权限");
            return true;
        }
        return false;
    }

    @GetMapping("/list")
    public ApiResponse<List<DeviceStatusDTO>> getDeviceStatusList(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<List<DeviceStatusDTO>> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getDeviceStatusList());
    }

    @GetMapping("/summary")
    public ApiResponse<MonitorStatusSummaryDTO> getSummary(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<MonitorStatusSummaryDTO> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getStatusSummary());
    }

    @GetMapping("/detail/{deviceId}")
    public ApiResponse<DeviceStatusDTO> getDeviceStatusById(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long deviceId) {
        ApiResponse<DeviceStatusDTO> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        DeviceStatusDTO status = deviceMonitorService.getDeviceStatusById(deviceId);
        if (status != null) {
            return ApiResponse.success(status);
        }
        return ApiResponse.error(404, "设备不存在");
    }

    @GetMapping("/server/status")
    public ApiResponse<Map<String, Object>> getServerResourceStatus(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<Map<String, Object>> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getServerResourceStatus());
    }

    @PostMapping("/heartbeat")
    public ApiResponse<Boolean> heartbeatDetection(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<Boolean> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        deviceMonitorService.heartbeatDetection();
        return ApiResponse.success(true);
    }

    @PostMapping("/{deviceId}/reboot")
    public ApiResponse<String> remoteReboot(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long deviceId,
            @RequestBody(required = false) RemoteRebootRequest body) {
        ApiResponse<String> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        String pwd = body != null ? body.getConfirmPassword() : null;
        String user = jwtTokenProvider.getUsername(authorization);
        boolean ok = deviceMonitorService.remoteReboot(deviceId, pwd, user != null ? user : "admin");
        return ok ? ApiResponse.success("重启指令已下发并完成一次重连探测") : ApiResponse.error("校验失败或设备不存在");
    }

    @GetMapping("/health")
    public ApiResponse<String> getHealthScore(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<String> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getHealthScore());
    }

    @GetMapping("/alarm/list")
    public ApiResponse<List<MonitorAlertVO>> getAlarmList(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<List<MonitorAlertVO>> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getOpenAlarms());
    }

    @PostMapping("/alarm/{alarmId}/confirm")
    public ApiResponse<Boolean> confirmAlarm(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long alarmId) {
        ApiResponse<Boolean> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        String user = jwtTokenProvider.getUsername(authorization);
        boolean result = deviceMonitorService.confirmAlarm(alarmId, user != null ? user : "admin");
        return result ? ApiResponse.success(true) : ApiResponse.error("确认失败");
    }

    @GetMapping("/alarm/history")
    public ApiResponse<List<MonitorAlertVO>> getAlarmHistory(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<List<MonitorAlertVO>> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getAlarmHistory());
    }

    @GetMapping("/rules")
    public ApiResponse<AlertRuleDTO> getRules(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<AlertRuleDTO> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getAlertRules());
    }

    @PutMapping("/rules")
    public ApiResponse<Void> saveRules(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AlertRuleDTO body) {
        ApiResponse<Void> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        String user = jwtTokenProvider.getUsername(authorization);
        deviceMonitorService.saveAlertRules(body, user != null ? user : "admin");
        return ApiResponse.success();
    }

    @GetMapping("/operation-logs")
    public ApiResponse<List<MonitorOperationLogVO>> operationLogs(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<List<MonitorOperationLogVO>> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ApiResponse.error(err.getCode(), err.getMessage());
        }
        return ApiResponse.success(deviceMonitorService.getOperationLogs());
    }

    @GetMapping("/export/alarms")
    public ResponseEntity<byte[]> exportAlarms(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<Void> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ResponseEntity.status(err.getCode() != null ? err.getCode() : 403).build();
        }
        String csv = deviceMonitorService.exportAlarmsCsv();
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=monitor-alarms.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    @GetMapping("/export/rules")
    public ResponseEntity<byte[]> exportRules(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        ApiResponse<Void> err = new ApiResponse<>();
        if (denyIfNotAdmin(authorization, err)) {
            return ResponseEntity.status(err.getCode() != null ? err.getCode() : 403).build();
        }
        String json = deviceMonitorService.exportRulesJson();
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=alert-rules.json")
                .contentType(MediaType.APPLICATION_JSON)
                .body(bytes);
    }
}
