package com.pvsystem.schedule;

import com.pvsystem.service.DeviceMonitorService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时心跳探测（联动 RX-FR1.1 设备表）与告警评估。
 */
@Component
public class MonitorHeartbeatScheduler {

    private final DeviceMonitorService deviceMonitorService;

    public MonitorHeartbeatScheduler(DeviceMonitorService deviceMonitorService) {
        this.deviceMonitorService = deviceMonitorService;
    }

    @Scheduled(fixedDelayString = "${pv.monitor.heartbeat-fixed-delay-ms:30000}")
    public void tick() {
        deviceMonitorService.runScheduledHeartbeatAndAlerts();
    }
}
