package com.pvsystem.config;

import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.service.CalibrationParameterValidationService;
import com.pvsystem.dto.CalibrationValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * RX-FR1.2：系统启动时按摄像机 ID 从磁盘加载标定文件并重新校验格式与数值范围；
 * 磁盘失效时保留库内已校验参数（normalized JSON）继续运行并记录告警。
 */
@Component
@Order(5)
public class DistortionCalibrationStartupValidator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DistortionCalibrationStartupValidator.class);
    private static final Logger alarmLog = LoggerFactory.getLogger("com.pvsystem.alarm.distortion");

    private final CameraCalibrationRepository calibrationRepository;
    private final CalibrationParameterValidationService calibrationValidator;
    private final AnnotationAlarmService annotationAlarmService;
    private final PvDemoProperties demoProperties;

    public DistortionCalibrationStartupValidator(CameraCalibrationRepository calibrationRepository,
                                                 CalibrationParameterValidationService calibrationValidator,
                                                 AnnotationAlarmService annotationAlarmService,
                                                 PvDemoProperties demoProperties) {
        this.calibrationRepository = calibrationRepository;
        this.calibrationValidator = calibrationValidator;
        this.annotationAlarmService = annotationAlarmService;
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
                revalidateOne(row);
            } catch (Exception e) {
                log.warn("[RX-FR1.2][deviceId={}] 启动标定校验异常: {}", row.getDeviceId(), e.toString());
            }
        }
    }

    private void revalidateOne(CameraCalibration row) {
        Long deviceId = row.getDeviceId();
        String rel = row.getStoredRelativePath();
        if (rel == null || rel.isBlank()) {
            return;
        }
        Path base = Paths.get(demoProperties.getCalibrationDir()).toAbsolutePath().normalize();
        Path file = base.resolve(rel).normalize();
        if (!file.startsWith(base)) {
            publishAlarm(deviceId, "标定路径非法，跳过: " + rel);
            return;
        }
        if (!Files.isRegularFile(file)) {
            handleDiskMissingOrInvalid(deviceId, row, "标定文件不存在: " + file);
            return;
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            String text = new String(bytes, StandardCharsets.UTF_8);
            String name = row.getFileName() != null ? row.getFileName() : file.getFileName().toString();
            CalibrationValidationResult vr = calibrationValidator.validate(text, name);
            if (!vr.isValid()) {
                handleDiskMissingOrInvalid(deviceId, row, "磁盘标定文件校验失败: " + vr.getMessage());
                return;
            }
            row.setValidationOk(true);
            row.setValidationMessage(vr.getMessage());
            row.setNormalizedParamsJson(vr.getNormalizedParamsJson());
            calibrationRepository.save(row);
            log.info("[RX-FR1.2][deviceId={}] 启动重校验通过: {}", deviceId, name);
        } catch (Exception e) {
            handleDiskMissingOrInvalid(deviceId, row, "读取或校验标定文件失败: " + e.getMessage());
        }
    }

    private void handleDiskMissingOrInvalid(long deviceId, CameraCalibration row, String reason) {
        alarmLog.warn("[RX-FR1.2][deviceId={}] {} — 尝试使用库内 normalized 快照", deviceId, reason);
        publishAlarm(deviceId, reason);
        String snap = row.getNormalizedParamsJson();
        if (snap != null && !snap.isBlank()) {
            CalibrationValidationResult vr2 = calibrationValidator.validate(snap, "normalized-snapshot.json");
            if (vr2.isValid()) {
                row.setValidationOk(true);
                row.setValidationMessage("磁盘标定失效，已继续使用库内已校验参数快照");
                row.setNormalizedParamsJson(vr2.getNormalizedParamsJson());
                calibrationRepository.save(row);
                log.warn("[RX-FR1.2][deviceId={}] {}", deviceId, row.getValidationMessage());
                return;
            }
        }
        row.setValidationOk(false);
        row.setValidationMessage(reason);
        calibrationRepository.save(row);
        log.warn("[RX-FR1.2][deviceId={}] 标定已标记为无效（磁盘与快照均不可用）", deviceId);
    }

    private void publishAlarm(Long deviceId, String content) {
        AlarmEvent alarm = new AlarmEvent();
        alarm.setAlarmType("标定参数校验失败");
        alarm.setAlarmLevel("警告");
        alarm.setAlarmSource("RX-FR1.2");
        alarm.setAlarmContent(content + (deviceId != null ? " (deviceId=" + deviceId + ")" : ""));
        annotationAlarmService.receiveExternalAlarm(alarm);
    }
}
