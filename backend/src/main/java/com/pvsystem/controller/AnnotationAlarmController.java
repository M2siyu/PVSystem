package com.pvsystem.controller;

import com.pvsystem.dto.AlarmConfirmRequest;
import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.PageResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.AnnotationAlarmOperationLog;
import com.pvsystem.entity.DeviceAnnotation;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.AnnotationAlarmService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 设备标注与外部告警集成（RX-FR3.2 / RF-IFA3）。
 */
@RestController
@RequestMapping("/api/v1/annotation")
public class AnnotationAlarmController {

    private final AnnotationAlarmService annotationAlarmService;
    private final JwtTokenProvider jwtTokenProvider;

    public AnnotationAlarmController(AnnotationAlarmService annotationAlarmService,
                                     JwtTokenProvider jwtTokenProvider) {
        this.annotationAlarmService = annotationAlarmService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    private String operator(String authorization) {
        String u = jwtTokenProvider.getUsername(authorization);
        return u != null ? u : "anonymous";
    }

    private ApiResponse<Void> gateAuth(String authorization) {
        if (!jwtTokenProvider.validateToken(authorization)) {
            return ApiResponse.error(401, "未授权：请先登录");
        }
        return null;
    }

    private ApiResponse<Void> gateAdmin(String authorization) {
        ApiResponse<Void> a = gateAuth(authorization);
        if (a != null) {
            return a;
        }
        if (!"admin".equals(jwtTokenProvider.getRole(authorization))) {
            return ApiResponse.error(403, "需要管理员权限");
        }
        return null;
    }

    @GetMapping("/list")
    public ApiResponse<List<DeviceAnnotation>> getAnnotationList(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        return ApiResponse.success(annotationAlarmService.getAnnotationList());
    }

    @GetMapping("/{id}")
    public ApiResponse<DeviceAnnotation> getAnnotationById(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        DeviceAnnotation annotation = annotationAlarmService.getAnnotationById(id);
        if (annotation != null) {
            return ApiResponse.success(annotation);
        }
        return ApiResponse.error(404, "标注不存在");
    }

    @GetMapping("/{id}/dynamic-demo")
    public ApiResponse<Map<String, Object>> refreshDynamicDemo(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        try {
            return ApiResponse.success(annotationAlarmService.refreshAnnotationDynamicDemo(id));
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(404, e.getMessage());
        }
    }

    @PostMapping
    public ApiResponse<Boolean> addAnnotation(
            @RequestBody DeviceAnnotation annotation,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean result = annotationAlarmService.addAnnotation(annotation, operator(authorization));
        return result ? ApiResponse.success(true) : ApiResponse.error("添加失败");
    }

    @PutMapping
    public ApiResponse<Boolean> updateAnnotation(
            @RequestBody DeviceAnnotation annotation,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean result = annotationAlarmService.updateAnnotation(annotation, operator(authorization));
        return result ? ApiResponse.success(true) : ApiResponse.error("更新失败");
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> deleteAnnotation(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean result = annotationAlarmService.deleteAnnotation(id, operator(authorization));
        return result ? ApiResponse.success(true) : ApiResponse.error("删除失败");
    }

    @PostMapping("/batch")
    public ApiResponse<Boolean> batchImport(
            @RequestBody List<DeviceAnnotation> annotations,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean result = annotationAlarmService.batchImportAnnotations(annotations, operator(authorization));
        return result ? ApiResponse.success(true) : ApiResponse.error("批量导入失败");
    }

    @PostMapping("/batch-delete")
    public ApiResponse<Integer> batchDelete(
            @RequestBody List<Long> ids,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        int n = annotationAlarmService.batchDeleteAnnotations(ids, operator(authorization));
        return ApiResponse.success(n);
    }

    @PostMapping("/import/csv")
    public ApiResponse<Integer> importCsv(
            @RequestPart("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String authorization) throws Exception {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        int n = annotationAlarmService.importAnnotationsCsv(file.getBytes(), operator(authorization));
        return ApiResponse.success(n);
    }

    @GetMapping("/export/csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ResponseEntity.status(deny.getCode()).build();
        }
        byte[] body = annotationAlarmService.exportAnnotationsCsv();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"annotations_export.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(body);
    }

    @PostMapping("/import/xlsx")
    public ApiResponse<Integer> importXlsx(
            @RequestPart("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String authorization) throws Exception {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        int n = annotationAlarmService.importAnnotationsExcel(file.getBytes(), operator(authorization));
        return ApiResponse.success(n);
    }

    @GetMapping("/export/xlsx")
    public ResponseEntity<byte[]> exportXlsx(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ResponseEntity.status(deny.getCode()).build();
        }
        byte[] body = annotationAlarmService.exportAnnotationsExcel();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"annotations_export.xlsx\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    /** REST 备用接收通道（外部系统）；无需 JWT，便于集成演示。 */
    @PostMapping("/alarm/receive")
    public ApiResponse<String> receiveExternalAlarm(@RequestBody AlarmEvent alarm) {
        boolean result = annotationAlarmService.receiveExternalAlarm(alarm);
        return result ? ApiResponse.success("告警已接收") : ApiResponse.error("接收失败");
    }

    @GetMapping("/alarm/active")
    public ApiResponse<List<AlarmEvent>> getActiveAlarms(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean admin = "admin".equals(jwtTokenProvider.getRole(authorization));
        return ApiResponse.success(annotationAlarmService.getActiveAlarms(admin));
    }

    @GetMapping("/alarm/page")
    public ApiResponse<PageResult<AlarmEvent>> pageAlarms(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String alarmType,
            @RequestParam(required = false) String alarmSource,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeTo,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean admin = "admin".equals(jwtTokenProvider.getRole(authorization));
        return ApiResponse.success(annotationAlarmService.pageAlarms(page, size, status, alarmType,
                alarmSource, keyword, timeFrom, timeTo, admin));
    }

    @PostMapping("/alarm/{alarmId}/confirm")
    public ApiResponse<Boolean> confirmAlarm(
            @PathVariable Long alarmId,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) AlarmConfirmRequest body,
            @RequestParam(required = false) String user,
            @RequestParam(required = false) String handleResult) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        String u = body != null && body.getUser() != null ? body.getUser() : user;
        if (u == null || u.isBlank()) {
            u = operator(authorization);
        }
        String hr = body != null && body.getHandleResult() != null ? body.getHandleResult() : handleResult;
        if (hr == null || hr.isBlank()) {
            hr = "已处置";
        }
        boolean result = annotationAlarmService.confirmAlarm(alarmId, u, hr);
        return result ? ApiResponse.success(true) : ApiResponse.error("确认失败");
    }

    @GetMapping("/logs/page")
    public ApiResponse<PageResult<AnnotationAlarmOperationLog>> pageLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String logCategory,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String operatorName,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeTo,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAuth(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        return ApiResponse.success(annotationAlarmService.pageLogs(page, size, logCategory, actionType,
                operatorName, keyword, timeFrom, timeTo));
    }

    @PostMapping("/logs")
    public ApiResponse<AnnotationAlarmOperationLog> createLog(
            @RequestBody AnnotationAlarmOperationLog row,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        return ApiResponse.success(annotationAlarmService.createOperationLog(row));
    }

    @PutMapping("/logs")
    public ApiResponse<AnnotationAlarmOperationLog> updateLog(
            @RequestBody AnnotationAlarmOperationLog row,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        try {
            return ApiResponse.success(annotationAlarmService.updateOperationLog(row));
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(404, e.getMessage());
        }
    }

    @DeleteMapping("/logs/{id}")
    public ApiResponse<Boolean> deleteLog(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        boolean ok = annotationAlarmService.deleteOperationLog(id);
        return ok ? ApiResponse.success(true) : ApiResponse.error(404, "日志不存在");
    }

    @GetMapping("/logs/export")
    public ResponseEntity<byte[]> exportLogs(
            @RequestParam(required = false) String logCategory,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String operatorName,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime timeTo,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ResponseEntity.status(deny.getCode()).build();
        }
        byte[] body = annotationAlarmService.exportOperationLogsCsv(logCategory, actionType, operatorName,
                keyword, timeFrom, timeTo);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"annotation_alarm_logs.tsv\"")
                .contentType(MediaType.parseMediaType("text/tab-separated-values; charset=UTF-8"))
                .body(body);
    }

    @PostMapping("/logs/import")
    public ApiResponse<Integer> importLogs(
            @RequestPart("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String authorization) throws Exception {
        ApiResponse<Void> deny = gateAdmin(authorization);
        if (deny != null) {
            return ApiResponse.error(deny.getCode(), deny.getMessage());
        }
        int n = annotationAlarmService.importOperationLogsCsv(file.getBytes(), operator(authorization));
        return ApiResponse.success(n);
    }
}
