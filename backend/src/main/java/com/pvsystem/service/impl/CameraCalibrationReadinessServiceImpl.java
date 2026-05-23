package com.pvsystem.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.dto.FusionPlanCameraCalibVO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.repository.VideoDeviceRepository;
import com.pvsystem.service.CameraCalibrationReadinessService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class CameraCalibrationReadinessServiceImpl implements CameraCalibrationReadinessService {

    private final CameraCalibrationRepository calibrationRepository;
    private final VideoDeviceRepository videoDeviceRepository;
    private final ObjectMapper objectMapper;

    public CameraCalibrationReadinessServiceImpl(CameraCalibrationRepository calibrationRepository,
                                                 VideoDeviceRepository videoDeviceRepository,
                                                 ObjectMapper objectMapper) {
        this.calibrationRepository = calibrationRepository;
        this.videoDeviceRepository = videoDeviceRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isRequireCalibration(FusionPlan plan) {
        if (plan == null) {
            return true;
        }
        Integer rc = plan.getRequireCalibration();
        return rc == null || rc != 0;
    }

    @Override
    public List<FusionPlanCameraCalibVO> buildCameraCalibViews(List<Long> deviceIdsInOrder) {
        if (deviceIdsInOrder == null || deviceIdsInOrder.isEmpty()) {
            return List.of();
        }
        List<CameraCalibration> calibs = calibrationRepository.findByDeviceIdIn(deviceIdsInOrder);
        Map<Long, CameraCalibration> byDevice = new HashMap<>();
        for (CameraCalibration c : calibs) {
            if (c.getDeviceId() != null) {
                byDevice.put(c.getDeviceId(), c);
            }
        }
        List<FusionPlanCameraCalibVO> out = new ArrayList<>();
        for (Long deviceId : deviceIdsInOrder) {
            out.add(buildOne(deviceId, byDevice.get(deviceId)));
        }
        return out;
    }

    @Override
    public void enrichFusionPlanView(FusionPlanVO vo) {
        if (vo == null) {
            return;
        }
        List<Long> ids = parseIds(vo.getCameraIds());
        List<FusionPlanCameraCalibVO> cams = buildCameraCalibViews(ids);
        vo.setCameraCalibrations(cams);
        int valid = (int) cams.stream().filter(FusionPlanCameraCalibVO::isValidationOk).count();
        int total = cams.size();
        vo.setCalibrationSummary(total == 0 ? "未配置摄像机" : valid + "/" + total + " 已标定");
        boolean require = isRequireCalibrationFromVo(vo);
        vo.setCalibrationReady(!require || (total > 0 && valid == total));
    }

    @Override
    public void assertPlanCamerasCalibratedForSave(FusionPlan plan, List<Long> cameraIds) {
        if (!isRequireCalibration(plan) || cameraIds == null || cameraIds.isEmpty()) {
            return;
        }
        List<String> problems = collectMissingLabels(cameraIds);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(
                    "方案已开启「须全部标定」：以下摄像机未完成有效畸变标定，请先在「畸变校正处理」上传并校验通过后再保存。 "
                            + String.join("；", problems));
        }
    }

    @Override
    public void assertDevicesReadyForFusionStitch(FusionPlan plan, List<VideoDevice> devicesInOrder) {
        if (!isRequireCalibration(plan) || devicesInOrder == null || devicesInOrder.isEmpty()) {
            return;
        }
        List<Long> ids = devicesInOrder.stream()
                .map(VideoDevice::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        List<String> problems = collectMissingLabels(ids);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                    "方案「" + (plan.getPlanName() != null ? plan.getPlanName() : "—")
                            + "」要求参与拼接的摄像机均须已完成畸变标定。未就绪："
                            + String.join("；", problems)
                            + "。请先在「畸变校正处理」完成绑定，或管理员在方案中关闭「须全部标定」。");
        }
    }

    private List<String> collectMissingLabels(List<Long> deviceIds) {
        List<FusionPlanCameraCalibVO> views = buildCameraCalibViews(deviceIds);
        List<String> problems = new ArrayList<>();
        for (FusionPlanCameraCalibVO v : views) {
            if (v.isValidationOk()) {
                continue;
            }
            String name = v.getDeviceName() != null ? v.getDeviceName() : "ID:" + v.getDeviceId();
            if (!v.isCalibrationBound()) {
                problems.add(name + "(ID=" + v.getDeviceId() + ") 未绑定标定");
            } else {
                String msg = v.getValidationMessage();
                problems.add(name + "(ID=" + v.getDeviceId() + ") 标定未通过"
                        + (msg != null && !msg.isBlank() ? "：" + msg : ""));
            }
        }
        return problems;
    }

    private FusionPlanCameraCalibVO buildOne(Long deviceId, CameraCalibration calib) {
        FusionPlanCameraCalibVO vo = new FusionPlanCameraCalibVO();
        vo.setDeviceId(deviceId);
        videoDeviceRepository.findById(deviceId).ifPresent(d ->
                vo.setDeviceName(d.getDeviceName() != null ? d.getDeviceName() : ("设备" + deviceId)));
        if (calib == null) {
            vo.setCalibrationBound(false);
            vo.setValidationOk(false);
            vo.setGeometricCorrectionActive(false);
            vo.setValidationMessage("未绑定标定参数");
            return vo;
        }
        vo.setCalibrationBound(true);
        boolean valid = calib.isValidationOk();
        vo.setValidationOk(valid);
        vo.setGeometricCorrectionActive(valid);
        vo.setValidationMessage(calib.getValidationMessage());
        vo.setCalibrationResolution(parseResolutionFromJson(calib.getNormalizedParamsJson()));
        return vo;
    }

    private String parseResolutionFromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            Integer w = intOrNull(node.get("image_width"));
            Integer h = intOrNull(node.get("image_height"));
            if (w != null && h != null && w > 0 && h > 0) {
                return w + "x" + h;
            }
        } catch (Exception ignored) {
            // ignore
        }
        return null;
    }

    private static Integer intOrNull(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isInt()) {
            return n.intValue();
        }
        if (n.isNumber()) {
            return n.intValue();
        }
        if (n.isTextual()) {
            try {
                return Integer.parseInt(n.asText().trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private static boolean isRequireCalibrationFromVo(FusionPlanVO vo) {
        Integer rc = vo.getRequireCalibration();
        return rc == null || rc != 0;
    }

    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : raw.split("[,，]")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(t));
            } catch (NumberFormatException ignored) {
                // skip invalid fragment in view layer
            }
        }
        return ids;
    }
}
