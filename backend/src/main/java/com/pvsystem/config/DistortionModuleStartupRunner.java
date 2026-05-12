package com.pvsystem.config;

import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.service.DistortionGpuCapability;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时恢复 RX-FR1.2 持久化标定上下文并记录自动化管线就绪情况。
 */
@Component
@Order(30)
public class DistortionModuleStartupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DistortionModuleStartupRunner.class);

    private final CameraCalibrationRepository calibrationRepository;
    private final DistortionGpuCapability gpuCapability;

    public DistortionModuleStartupRunner(CameraCalibrationRepository calibrationRepository,
                                         DistortionGpuCapability gpuCapability) {
        this.calibrationRepository = calibrationRepository;
        this.gpuCapability = gpuCapability;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<CameraCalibration> all = calibrationRepository.findAll();
        boolean gpu = gpuCapability.isAccelerationAvailable();
        log.info("RX-FR1.2 畸变校正模块：已加载 {} 条摄像机标定持久化记录；GPU 加速配置可用={}", all.size(), gpu);
        for (CameraCalibration c : all) {
            if (c.isValidationOk()) {
                log.info("设备 deviceId={} 标定参数有效（径向+切向系数已校验），可与采集流绑定自动校正；GPU={}",
                        c.getDeviceId(), gpu);
            }
        }
    }
}
