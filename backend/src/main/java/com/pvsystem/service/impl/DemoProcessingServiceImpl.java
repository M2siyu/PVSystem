package com.pvsystem.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.config.PvDemoProperties;
import com.pvsystem.dto.CalibrationValidationResult;
import com.pvsystem.dto.DemoCalibrationStatusDTO;
import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.repository.VideoDeviceRepository;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.service.CalibrationParameterValidationService;
import com.pvsystem.service.CameraCalibrationDiskRevalidationService;
import com.pvsystem.service.DemoProcessingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class DemoProcessingServiceImpl implements DemoProcessingService {

    private static final Logger log = LoggerFactory.getLogger(DemoProcessingServiceImpl.class);
    private static final Logger alarmLog = LoggerFactory.getLogger("com.pvsystem.alarm.distortion");

    private final PvDemoProperties demoProperties;
    private final CameraCalibrationRepository calibrationRepository;
    private final VideoDeviceRepository videoDeviceRepository;
    private final CalibrationParameterValidationService calibrationValidator;
    private final AnnotationAlarmService annotationAlarmService;
    private final CameraCalibrationDiskRevalidationService diskRevalidationService;
    private final ObjectMapper objectMapper;

    public DemoProcessingServiceImpl(PvDemoProperties demoProperties,
                                     CameraCalibrationRepository calibrationRepository,
                                     VideoDeviceRepository videoDeviceRepository,
                                     CalibrationParameterValidationService calibrationValidator,
                                     AnnotationAlarmService annotationAlarmService,
                                     CameraCalibrationDiskRevalidationService diskRevalidationService,
                                     ObjectMapper objectMapper) {
        this.demoProperties = demoProperties;
        this.calibrationRepository = calibrationRepository;
        this.videoDeviceRepository = videoDeviceRepository;
        this.calibrationValidator = calibrationValidator;
        this.annotationAlarmService = annotationAlarmService;
        this.diskRevalidationService = diskRevalidationService;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void saveCalibrationFile(long deviceId, MultipartFile file) throws IOException {
        if (!videoDeviceRepository.existsById(deviceId)) {
            throw new IllegalArgumentException("设备不存在: " + deviceId);
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            throw new IllegalArgumentException("文件名无效");
        }
        String lower = original.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".json")
                || lower.endsWith(".xml") || lower.endsWith(".txt"))) {
            throw new IllegalArgumentException("仅支持 yaml/yml/json/xml/txt");
        }

        byte[] bytes = file.getBytes();
        String text = new String(bytes, StandardCharsets.UTF_8);
        CalibrationValidationResult vr = calibrationValidator.validate(text, original);
        if (!vr.isValid()) {
            publishCalibrationAlarm(deviceId, "上传校验失败: " + vr.getMessage());
            alarmLog.warn("[RX-FR1.2][deviceId={}] 标定参数校验未通过，保留历史有效参数。原因: {}", deviceId, vr.getMessage());
            throw new IllegalArgumentException(vr.getMessage());
        }

        Path dir = Paths.get(demoProperties.getCalibrationDir(), "device-" + deviceId);
        Files.createDirectories(dir);
        Path target = dir.resolve(safeFileName(original));
        Files.write(target, bytes);

        String relative = "device-" + deviceId + "/" + target.getFileName();

        CameraCalibration row = calibrationRepository.findByDeviceId(deviceId).orElseGet(() -> {
            CameraCalibration c = new CameraCalibration();
            c.setDeviceId(deviceId);
            return c;
        });
        row.setFileName(target.getFileName().toString());
        row.setStoredRelativePath(relative);
        row.setSizeBytes((long) bytes.length);
        row.setUploadedAt(LocalDateTime.now());
        row.setValidationOk(true);
        row.setValidationMessage(vr.getMessage());
        row.setNormalizedParamsJson(vr.getNormalizedParamsJson());
        calibrationRepository.save(row);

        log.info("[RX-FR1.2][deviceId={}] 标定参数已校验并持久化；预览可按需启用几何校正", deviceId);
    }

    private static String safeFileName(String name) {
        String base = name.replace("..", "").replace("/", "").replace("\\", "");
        return base.isBlank() ? "calibration.json" : base;
    }

    private void publishCalibrationAlarm(Long deviceId, String content) {
        AlarmEvent alarm = new AlarmEvent();
        alarm.setAlarmType("标定参数校验失败");
        alarm.setAlarmLevel("警告");
        alarm.setAlarmSource("RX-FR1.2");
        alarm.setAlarmContent(content + (deviceId != null ? " (deviceId=" + deviceId + ")" : ""));
        annotationAlarmService.receiveExternalAlarm(alarm);
    }

    @Override
    @Transactional
    public DemoCalibrationStatusDTO getCalibrationStatus(long deviceId) {
        DemoCalibrationStatusDTO dto = new DemoCalibrationStatusDTO();
        dto.setDeviceId(deviceId);

        Optional<CameraCalibration> opt = calibrationRepository.findByDeviceId(deviceId);
        if (opt.isEmpty()) {
            dto.setValidationStatus("NONE");
            dto.setGeometricCorrectionActive(false);
            dto.setIntrinsicParameters(Collections.emptyMap());
            dto.setIntrinsicSnapshotValidationOk(null);
            dto.setIntrinsicSnapshotValidationMessage("未绑定标定参数文件");
            return dto;
        }

        CameraCalibration c = diskRevalidationService.revalidateFromDisk(opt.get());
        dto.setFileName(c.getFileName());
        dto.setSizeBytes(c.getSizeBytes());
        dto.setUploadedAt(c.getUploadedAt());
        dto.setValidationMessage(c.getValidationMessage());

        boolean valid = c.isValidationOk();
        dto.setValidationStatus(valid ? "VALID" : "INVALID");
        dto.setGeometricCorrectionActive(valid);

        if (valid) {
            enrichIntrinsicFromSnapshot(dto, c);
        } else {
            dto.setIntrinsicParameters(Collections.emptyMap());
            dto.setIntrinsicSnapshotValidationOk(false);
            String msg = c.getValidationMessage();
            dto.setIntrinsicSnapshotValidationMessage(
                    msg != null && !msg.isBlank() ? msg : "标定未通过校验");
        }
        return dto;
    }

    private void enrichIntrinsicFromSnapshot(DemoCalibrationStatusDTO dto, CameraCalibration c) {
        String json = c.getNormalizedParamsJson();
        if (json == null || json.isBlank()) {
            dto.setIntrinsicParameters(Collections.emptyMap());
            dto.setIntrinsicSnapshotValidationOk(false);
            dto.setIntrinsicSnapshotValidationMessage("无规范化标定快照");
            return;
        }
        try {
            Map<String, Object> raw = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            dto.setIntrinsicParameters(orderIntrinsicDisplay(raw));
            CalibrationValidationResult vr = calibrationValidator.validate(json, "normalized-snapshot.json");
            dto.setIntrinsicSnapshotValidationOk(vr.isValid());
            dto.setIntrinsicSnapshotValidationMessage(vr.getMessage());
        } catch (Exception e) {
            dto.setIntrinsicParameters(Collections.emptyMap());
            dto.setIntrinsicSnapshotValidationOk(false);
            dto.setIntrinsicSnapshotValidationMessage("解析或校验快照失败: " + e.getMessage());
        }
    }

    private static Map<String, Object> orderIntrinsicDisplay(Map<String, Object> raw) {
        String[] keys = {"fx", "fy", "cx", "cy", "k1", "k2", "k3", "p1", "p2", "image_width", "image_height",
                "radial_distortion_model", "tangential_correction"};
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : keys) {
            if (raw.containsKey(k)) {
                out.put(k, raw.get(k));
            }
        }
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            if (!out.containsKey(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> listBoundCalibrationDeviceIds() {
        return calibrationRepository.findAll().stream()
                .filter(CameraCalibration::isValidationOk)
                .map(CameraCalibration::getDeviceId)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void unbindCalibration(long deviceId) {
        if (!videoDeviceRepository.existsById(deviceId)) {
            throw new IllegalArgumentException("设备不存在: " + deviceId);
        }
        Optional<CameraCalibration> opt = calibrationRepository.findByDeviceId(deviceId);
        if (opt.isEmpty()) {
            deleteDeviceCalibrationDir(deviceId);
            return;
        }
        calibrationRepository.delete(opt.get());
        deleteDeviceCalibrationDir(deviceId);
        log.info("[RX-FR1.2][deviceId={}] 标定参数已解除与设备的绑定", deviceId);
    }

    private void deleteDeviceCalibrationDir(long deviceId) {
        Path dir = Paths.get(demoProperties.getCalibrationDir(), "device-" + deviceId);
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("[RX-FR1.2][deviceId={}] 删除标定文件失败: {}", deviceId, p, e);
                }
            });
        } catch (IOException e) {
            log.warn("[RX-FR1.2][deviceId={}] 清理标定目录失败: {}", deviceId, e.toString());
        }
    }
}
