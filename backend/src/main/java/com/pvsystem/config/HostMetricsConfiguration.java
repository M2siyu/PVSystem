package com.pvsystem.config;

import com.pvsystem.util.HostMetrics;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

@Configuration
public class HostMetricsConfiguration {

    private final PvMonitorProperties monitorProperties;

    public HostMetricsConfiguration(PvMonitorProperties monitorProperties) {
        this.monitorProperties = monitorProperties;
    }

    @PostConstruct
    public void bindHostMetrics() {
        HostMetrics.configure(monitorProperties);
        HostMetrics.warmupProbes();
    }
}
