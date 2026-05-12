package com.pvsystem.service;

import com.pvsystem.dto.AlertRuleDTO;
import com.pvsystem.dto.DeviceStatusDTO;
import com.pvsystem.dto.MonitorAlertVO;
import com.pvsystem.dto.MonitorOperationLogVO;
import com.pvsystem.dto.MonitorStatusSummaryDTO;

import java.util.List;
import java.util.Map;

/**
 * 设备状态监控（RX-FR3.1）：设备列表、服务器指标、告警、规则、追溯
 */
public interface DeviceMonitorService {

    List<DeviceStatusDTO> getDeviceStatusList();

    DeviceStatusDTO getDeviceStatusById(Long deviceId);

    Map<String, Object> getServerResourceStatus();

    /** 手动触发一轮心跳检测与告警评估（与定时任务逻辑一致） */
    boolean heartbeatDetection();

    boolean remoteReboot(Long deviceId, String confirmPassword, String operatorName);

    String getHealthScore();

    MonitorStatusSummaryDTO getStatusSummary();

    List<MonitorAlertVO> getOpenAlarms();

    List<MonitorAlertVO> getAlarmHistory();

    boolean confirmAlarm(Long alarmId, String operatorName);

    AlertRuleDTO getAlertRules();

    void saveAlertRules(AlertRuleDTO dto, String operatorName);

    /** 定时任务在每个心跳周期后调用 */
    void runScheduledHeartbeatAndAlerts();

    List<MonitorOperationLogVO> getOperationLogs();

    String exportAlarmsCsv();

    String exportRulesJson();
}
