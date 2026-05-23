package com.pvsystem.service.impl;

import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.dto.CalibrationValidationResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.service.CalibrationParameterValidationService;
import com.pvsystem.service.CameraCalibrationDiskRevalidationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
public class CameraCalibrationDiskRevalidationServiceImpl implements CameraCalibrationDiskRevalidationService {

    private static final Logger log = LoggerFactory.getLogger(CameraCalibrationDiskRevalidationServiceImpl.class);
    private static final Logger alarmLog = LoggerFactory.getLogger("com.pvsystem.alarm.distortion");

    private final PvDemoProperties demoProperties;
    private final CalibrationParameterValidationService calibrationValidator;
    private final AnnotationAlarmService annotationAlarmService;
    private final CameraCalibrationRepository calibrationRepository;

    public CameraCalibrationDiskRevalidationServiceImpl(PvDemoProperties demoProperties,
                                                          CalibrationParameterValidationService calibrationValidator,
                                                          AnnotationAlarmService annotationAlarmService,
                                                          CameraCalibrationRepository calibrationRepository) {
        this.demoProperties = demoProperties;
        this.calibrationValidator = calibrationValidator;
        this.annotationAlarmService = annotationAlarmService;
        this.calibrationRepository = calibrationRepository;
    }

    @Override
    @Transactional
    public CameraCalibration revalidateFromDisk(CameraCalibration row) {
        if (row == null) {
            return null;
        }
        String rel = row.getStoredRelativePath();
        if (rel == null || rel.isBlank()) {
            return row;
        }
        Long deviceId = row.getDeviceId();
        Path base = Paths.get(demoProperties.getCalibrationDir()).toAbsolutePath().normalize();
        Path file = base.resolve(rel).normalize();
        if (!file.startsWith(base)) {
            publishAlarm(deviceId, "标定路径非法，跳过: " + rel);
            return row;
        }
        if (!Files.isRegularFile(file)) {
            return handleDiskMissingOrInvalid(deviceId, row, "标定文件不存在: " + file);
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            String text = new String(bytes, StandardCharsets.UTF_8);
            String name = row.getFileName() != null ? row.getFileName() : file.getFileName().toString();
            CalibrationValidationResult vr = calibrationValidator.validate(text, name);
            if (!vr.isValid()) {
                return handleDiskMissingOrInvalid(deviceId, row, "磁盘标定文件校验失败: " + vr.getMessage());
            }
            row.setValidationOk(true);
            row.setValidationMessage(vr.getMessage());
            row.setNormalizedParamsJson(vr.getNormalizedParamsJson());
            row.setSizeBytes((long) bytes.length);
            return calibrationRepository.save(row);
        } catch (Exception e) {
            return handleDiskMissingOrInvalid(deviceId, row, "读取或校验标定文件失败: " + e.getMessage());
        }
    }

    private CameraCalibration handleDiskMissingOrInvalid(long deviceId, CameraCalibration row, String reason) {
        alarmLog.warn("[RX-FR1.2][deviceId={}] {} — 尝试使用库内 normalized 快照", deviceId, reason);
        publishAlarm(deviceId, reason);
        String snap = row.getNormalizedParamsJson();
        if (snap != null && !snap.isBlank()) {
            CalibrationValidationResult vr2 = calibrationValidator.validate(snap, "normalized-snapshot.json");
            if (vr2.isValid()) {
                row.setValidationOk(true);
                row.setValidationMessage("磁盘标定失效，已继续使用库内已校验参数快照");
                row.setNormalizedParamsJson(vr2.getNormalizedParamsJson());
                return calibrationRepository.save(row);
            }
        }
        row.setValidationOk(false);
        row.setValidationMessage(reason);
        return calibrationRepository.save(row);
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
