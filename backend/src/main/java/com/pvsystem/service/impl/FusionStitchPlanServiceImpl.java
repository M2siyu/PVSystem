package com.pvsystem.service.impl;

import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.FusionStitchByPlanDTO;
import com.pvsystem.dto.FusionStitchHorizonTuning;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoProbeResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.service.CameraCalibrationReadinessService;
import com.pvsystem.service.FusionPlanService;
import com.pvsystem.service.FusionStitchPlanService;
import com.pvsystem.service.FusionStitchPreviewService;
import com.pvsystem.service.RtspPreviewService;
import com.pvsystem.service.VideoStreamService;
import com.pvsystem.dto.StreamDistributionStartDTO;
import com.pvsystem.service.VideoDeviceService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class FusionStitchPlanServiceImpl implements FusionStitchPlanService {

    private final FusionPlanService fusionPlanService;
    private final VideoDeviceService videoDeviceService;
    private final RtspPreviewService rtspPreviewService;
    private final FusionStitchPreviewService fusionStitchPreviewService;
    private final AnnotationAlarmService annotationAlarmService;
    private final CameraCalibrationReadinessService calibrationReadinessService;
    private final PvVideoProperties pvVideoProperties;
    private final VideoStreamService videoStreamService;

    public FusionStitchPlanServiceImpl(FusionPlanService fusionPlanService,
                                       VideoDeviceService videoDeviceService,
                                       RtspPreviewService rtspPreviewService,
                                       FusionStitchPreviewService fusionStitchPreviewService,
                                       AnnotationAlarmService annotationAlarmService,
                                       CameraCalibrationReadinessService calibrationReadinessService,
                                       PvVideoProperties pvVideoProperties,
                                       VideoStreamService videoStreamService) {
        this.fusionPlanService = fusionPlanService;
        this.videoDeviceService = videoDeviceService;
        this.rtspPreviewService = rtspPreviewService;
        this.fusionStitchPreviewService = fusionStitchPreviewService;
        this.annotationAlarmService = annotationAlarmService;
        this.calibrationReadinessService = calibrationReadinessService;
        this.pvVideoProperties = pvVideoProperties;
        this.videoStreamService = videoStreamService;
    }

    @Override
    public PreviewSessionDTO startStitchByPlan(FusionStitchByPlanDTO body) {
        if (body == null || body.getPlanId() == null) {
            throw new IllegalArgumentException("planId 不能为空");
        }
        Long planId = body.getPlanId();
        FusionStitchHorizonTuning tuning = FusionStitchHorizonTuning.merge(body, pvVideoProperties);
        FusionPlan plan = fusionPlanService.getFusionPlanById(planId);
        if (plan == null) {
            throw new IllegalArgumentException("融合方案不存在");
        }
        if (!fusionPlanService.isPlanAvailableForFusion(plan)) {
            throw new IllegalArgumentException("该融合方案未生效或已禁用，请先在「融合方案切换」中执行生效");
        }
        List<Long> cameraIds;
        try {
            cameraIds = fusionPlanService.parseCameraIds(plan.getCameraIds());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        if (cameraIds.size() < 2) {
            throw new IllegalArgumentException("方案摄像机组合须至少包含两路有效 ID");
        }

        List<VideoDevice> healthyOrdered = new ArrayList<>();
        List<String> faultLines = new ArrayList<>();

        for (Long id : cameraIds) {
            VideoDevice d = videoDeviceService.getDeviceById(id);
            if (d == null) {
                String line = "摄像机 ID=" + id + " 未在视频采集中找到";
                faultLines.add(line);
                pushFusionCameraFaultAlarm(plan, id, "（未知）", "设备不存在或未入库");
                continue;
            }
            String st = d.getStatus() != null ? d.getStatus() : "离线";
            if (!"在线".equals(st) && !"降级".equals(st)) {
                faultLines.add(deviceLabel(d) + " 状态=" + st);
                pushFusionCameraFaultAlarm(plan, id, d.getDeviceName(),
                        "设备非可用状态（" + st + "），无法参与实时监控融合");
                continue;
            }
            VideoProbeResult pr = rtspPreviewService.probe(d);
            if (!pr.isSuccess()) {
                String detail = pr.getMessage() != null ? pr.getMessage() : "源流探测失败";
                faultLines.add(deviceLabel(d) + " " + detail);
                pushFusionCameraFaultAlarm(plan, id, d.getDeviceName(),
                        "实时监控源流不可用：" + detail);
                continue;
            }
            healthyOrdered.add(d);
        }

        if (healthyOrdered.size() < 2) {
            throw new IllegalStateException("方案内可用摄像机不足 2 路，无法融合输出。"
                    + (faultLines.isEmpty() ? "" : " 详情：" + String.join("；", faultLines)));
        }

        calibrationReadinessService.assertDevicesReadyForFusionStitch(plan, healthyOrdered);

        PreviewSessionDTO session = fusionStitchPreviewService.startFusionStitch(plan, healthyOrdered, tuning);

        List<Long> usedIds = healthyOrdered.stream().map(VideoDevice::getId).collect(Collectors.toList());
        boolean prefixMatch = usedIds.size() <= cameraIds.size();
        if (prefixMatch) {
            for (int i = 0; i < usedIds.size(); i++) {
                if (!Objects.equals(usedIds.get(i), cameraIds.get(i))) {
                    prefixMatch = false;
                    break;
                }
            }
        }
        boolean degraded = !faultLines.isEmpty() || cameraIds.size() != usedIds.size() || !prefixMatch;

        if (degraded) {
            StringBuilder sb = new StringBuilder();
            sb.append("已自动剔除不可用摄像机，按方案「")
                    .append(plan.getPlanName() != null ? plan.getPlanName() : "—")
                    .append("」（")
                    .append(plan.getFusionType() != null && !plan.getFusionType().isBlank()
                            ? plan.getFusionType() : "同层融合")
                    .append("）使用 ")
                    .append(usedIds.size())
                    .append(" 路继续拼接：");
            for (int i = 0; i < healthyOrdered.size(); i++) {
                if (i > 0) {
                    sb.append("、");
                }
                sb.append(deviceLabel(healthyOrdered.get(i)));
            }
            sb.append("。");
            if (!faultLines.isEmpty()) {
                sb.append(" 剔除项：").append(String.join("；", faultLines)).append("。");
            }
            session.setDegradedFusion(true);
            session.setDegradedFusionSummary(sb.toString());
        } else {
            session.setDegradedFusion(false);
            session.setDegradedFusionSummary(null);
        }
        StreamDistributionStartDTO dist = new StreamDistributionStartDTO();
        dist.setFusionPlanId(planId);
        videoStreamService.startDistributionService(dist);
        return session;
    }

    @Override
    public void stopFusionStitch() {
        fusionStitchPreviewService.stopFusionStitch();
        videoStreamService.onFusionStitchStopped(null);
    }

    @Override
    public void stopFusionStitch(Long planId) {
        if (planId == null) {
            stopFusionStitch();
            return;
        }
        fusionStitchPreviewService.stopFusionStitch(planId);
        videoStreamService.onFusionStitchStopped(planId);
    }

    @Override
    public PreviewSessionDTO getFusionStitchStatus(Long planId) {
        return fusionStitchPreviewService.getFusionStitchStatus(planId);
    }

    private static String deviceLabel(VideoDevice d) {
        String n = d.getDeviceName() != null ? d.getDeviceName() : "摄像机";
        return n + "(ID=" + d.getId() + ")";
    }

    private void pushFusionCameraFaultAlarm(FusionPlan plan, Long deviceId, String deviceName, String reason) {
        AlarmEvent alarm = new AlarmEvent();
        alarm.setAlarmType("融合摄像机故障降级");
        alarm.setAlarmLevel("WARN");
        alarm.setAlarmSource("视频融合拼接");
        alarm.setAssociatedDeviceId(String.valueOf(deviceId));
        alarm.setAlarmTime(LocalDateTime.now());
        alarm.setStatus("未确认");
        String planPart = plan.getPlanName() != null ? plan.getPlanName() : "方案";
        alarm.setAlarmContent(String.format(Locale.SIMPLIFIED_CHINESE,
                "融合方案「%s」(方案ID=%d) 中摄像机「%s」(设备ID=%d) 无法正常实时监控，已从本次融合输出中剔除；"
                        + "系统将使用方案内其余正常摄像机继续拼接。原因：%s",
                planPart, plan.getId(), deviceName != null ? deviceName : "—", deviceId, reason));
        annotationAlarmService.receiveExternalAlarm(alarm);
    }
}
