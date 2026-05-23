package com.pvsystem.config;

import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.service.CameraCalibrationDiskRevalidationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * RX-FR1.2：系统启动时按摄像机 ID 从磁盘加载标定文件并重新校验格式与数值范围；
 * 磁盘失效时保留库内已校验参数（normalized JSON）继续运行并记录告警。
 */
@Component
@Order(5)
public class DistortionCalibrationStartupValidator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DistortionCalibrationStartupValidator.class);

    private final CameraCalibrationRepository calibrationRepository;
    private final CameraCalibrationDiskRevalidationService diskRevalidationService;
    private final PvDemoProperties demoProperties;

    public DistortionCalibrationStartupValidator(CameraCalibrationRepository calibrationRepository,
                                                 CameraCalibrationDiskRevalidationService diskRevalidationService,
                                                 PvDemoProperties demoProperties) {
        this.calibrationRepository = calibrationRepository;
        this.diskRevalidationService = diskRevalidationService;
        this.demoProperties = demoProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!demoProperties.isDistortionStartupRevalidate()) {
            log.info("RX-FR1.2 启动标定重校验已关闭（pv.demo.distortion-startup-revalidate=false）");
            return;
        }
        List<CameraCalibration> all = calibrationRepository.findAll();
        for (CameraCalibration row : all) {
            try {
                CameraCalibration updated = diskRevalidationService.revalidateFromDisk(row);
                if (updated != null && updated.isValidationOk()) {
                    log.info("[RX-FR1.2][deviceId={}] 启动重校验通过: {}", updated.getDeviceId(), updated.getFileName());
                }
            } catch (Exception e) {
                log.warn("[RX-FR1.2][deviceId={}] 启动标定校验异常: {}", row.getDeviceId(), e.toString());
            }
        }
    }
}
