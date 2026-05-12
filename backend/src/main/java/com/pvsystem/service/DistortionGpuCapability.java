package com.pvsystem.service;

import com.pvsystem.config.PvDemoProperties;
import org.springframework.stereotype.Component;

/**
 * Demo 环境 GPU 能力探测：不引入外部组件；可通过配置与环境变量模拟可用性。
 */
@Component
public class DistortionGpuCapability {

    private final PvDemoProperties demoProperties;

    public DistortionGpuCapability(PvDemoProperties demoProperties) {
        this.demoProperties = demoProperties;
    }

    public boolean isAccelerationAvailable() {
        if (!demoProperties.isGpuAccelerationEnabled()) {
            return false;
        }
        if (demoProperties.isHonorGpuEnvOverride()) {
            String env = System.getenv("PV_GPU_AVAILABLE");
            if ("0".equalsIgnoreCase(env) || "false".equalsIgnoreCase(env)) {
                return false;
            }
        }
        return true;
    }
}
