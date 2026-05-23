package com.pvsystem;

import com.pvsystem.config.JwtConfig;
import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.config.PvManagementProperties;
import com.pvsystem.config.PvMonitorProperties;
import com.pvsystem.config.PvVideoProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 全景视频系统主入口
 * PVSystem - Panoramic Video System
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({PvVideoProperties.class, JwtConfig.class, PvDemoProperties.class,
        PvManagementProperties.class, PvMonitorProperties.class})
public class PvSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(PvSystemApplication.class, args);
    }
}
