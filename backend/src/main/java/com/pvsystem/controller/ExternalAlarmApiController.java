package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.service.AnnotationAlarmService;
import org.springframework.web.bind.annotation.*;

/**
 * RF-IFA3 文档路径：POST /api/v1/external/alarm
 */
@RestController
@RequestMapping("/api/v1/external")
public class ExternalAlarmApiController {

    private final AnnotationAlarmService annotationAlarmService;

    public ExternalAlarmApiController(AnnotationAlarmService annotationAlarmService) {
        this.annotationAlarmService = annotationAlarmService;
    }

    @PostMapping("/alarm")
    public ApiResponse<String> receiveExternalAlarm(@RequestBody AlarmEvent alarm) {
        boolean result = annotationAlarmService.receiveExternalAlarm(alarm);
        return result ? ApiResponse.success("告警已接收") : ApiResponse.error("接收失败");
    }
}
