package com.pvsystem.config;

import com.pvsystem.config.ws.DeviceStatusWebSocketHandler;
import com.pvsystem.config.ws.ExternalAlarmWebSocketHandler;
import com.pvsystem.config.ws.SystemEventWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * RF-IFA5 / RF-IFA3：WebSocket 挂载在应用根路径下的 /ws/**（与 SRS 一致）。
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final DeviceStatusWebSocketHandler deviceStatusWebSocketHandler;
    private final SystemEventWebSocketHandler systemEventWebSocketHandler;
    private final ExternalAlarmWebSocketHandler externalAlarmWebSocketHandler;

    public WebSocketConfig(DeviceStatusWebSocketHandler deviceStatusWebSocketHandler,
                           SystemEventWebSocketHandler systemEventWebSocketHandler,
                           ExternalAlarmWebSocketHandler externalAlarmWebSocketHandler) {
        this.deviceStatusWebSocketHandler = deviceStatusWebSocketHandler;
        this.systemEventWebSocketHandler = systemEventWebSocketHandler;
        this.externalAlarmWebSocketHandler = externalAlarmWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(deviceStatusWebSocketHandler, "/ws/device-status")
                .setAllowedOriginPatterns("*");
        registry.addHandler(systemEventWebSocketHandler, "/ws/system-event")
                .setAllowedOriginPatterns("*");
        registry.addHandler(externalAlarmWebSocketHandler, "/ws/external-alarm")
                .setAllowedOriginPatterns("*");
    }
}
