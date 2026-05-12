package com.pvsystem.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.dto.AlertRuleDTO;
import com.pvsystem.dto.DeviceStatusDTO;
import com.pvsystem.dto.MonitorAlertVO;
import com.pvsystem.dto.MonitorOperationLogVO;
import com.pvsystem.dto.MonitorStatusSummaryDTO;
import com.pvsystem.entity.AlertRule;
import com.pvsystem.entity.MonitorAlert;
import com.pvsystem.entity.MonitorOperationLog;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.AlertRuleRepository;
import com.pvsystem.repository.MonitorAlertRepository;
import com.pvsystem.repository.MonitorOperationLogRepository;
import com.pvsystem.repository.VideoDeviceRepository;
import com.pvsystem.service.DeviceMonitorService;
import com.pvsystem.service.VideoDeviceService;
import com.pvsystem.util.HostMetrics;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 与 {@link VideoDevice} 同步展示；告警持久化；服务器指标来自 {@link HostMetrics}
 */
@Service
public class DeviceMonitorServiceImpl implements DeviceMonitorService {

    private static final String ST_OPEN = "OPEN";
    private static final String ST_CONFIRMED = "CONFIRMED";

    private static final String TYPE_DEVICE_OFFLINE = "DEVICE_OFFLINE";
    private static final String TYPE_DEVICE_DEGRADED = "DEVICE_DEGRADED";
    private static final String TYPE_SIGNAL_LOW = "SIGNAL_LOW";
    private static final String TYPE_FPS_LOW = "FPS_LOW";
    private static final String TYPE_SERVER_CPU = "SERVER_CPU_HIGH";
    private static final String TYPE_SERVER_MEM = "SERVER_MEMORY_HIGH";
    private static final String TYPE_SERVER_PKT = "SERVER_PACKET_LOSS_HIGH";

    private static final long SERVER_DEVICE_ID = -1L;

    private final VideoDeviceRepository videoDeviceRepository;
    private final VideoDeviceService videoDeviceService;
    private final AlertRuleRepository alertRuleRepository;
    private final MonitorAlertRepository monitorAlertRepository;
    private final MonitorOperationLogRepository monitorOperationLogRepository;
    private final ObjectMapper objectMapper;

    public DeviceMonitorServiceImpl(VideoDeviceRepository videoDeviceRepository,
                                    VideoDeviceService videoDeviceService,
                                    AlertRuleRepository alertRuleRepository,
                                    MonitorAlertRepository monitorAlertRepository,
                                    MonitorOperationLogRepository monitorOperationLogRepository,
                                    ObjectMapper objectMapper) {
        this.videoDeviceRepository = videoDeviceRepository;
        this.videoDeviceService = videoDeviceService;
        this.alertRuleRepository = alertRuleRepository;
        this.monitorAlertRepository = monitorAlertRepository;
        this.monitorOperationLogRepository = monitorOperationLogRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<DeviceStatusDTO> getDeviceStatusList() {
        List<VideoDevice> devices = videoDeviceRepository.findAll();
        List<Long> openAlertDevices = monitorAlertRepository.findByStatusOrderByOccurredAtDesc(ST_OPEN).stream()
                .map(MonitorAlert::getDeviceId)
                .distinct()
                .collect(Collectors.toList());
        List<DeviceStatusDTO> list = new ArrayList<>();
        for (VideoDevice d : devices) {
            list.add(toDeviceStatusDto(d, openAlertDevices.contains(d.getId())));
        }
        return list;
    }

    @Override
    public DeviceStatusDTO getDeviceStatusById(Long deviceId) {
        return getDeviceStatusList().stream()
                .filter(x -> deviceId.equals(x.getDeviceId()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public Map<String, Object> getServerResourceStatus() {
        return HostMetrics.snapshot();
    }

    @Override
    public boolean heartbeatDetection() {
        runScheduledHeartbeatAndAlerts();
        return true;
    }

    @Override
    @Transactional
    public boolean remoteReboot(Long deviceId, String confirmPassword, String operatorName) {
        if (!"admin123".equals(confirmPassword)) {
            return false;
        }
        VideoDevice device = videoDeviceRepository.findById(deviceId).orElse(null);
        if (device == null) {
            return false;
        }
        try {
            Thread.sleep(600L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        videoDeviceService.deviceHeartbeat(deviceId);
        appendOpLog("REMOTE_REBOOT",
                "远程重启设备 id=" + deviceId + " name=" + device.getDeviceName(),
                operatorName);
        return true;
    }

    @Override
    public String getHealthScore() {
        List<DeviceStatusDTO> list = buildDtoListWithoutHighlightQuery();
        if (list.isEmpty()) {
            return "—";
        }
        long online = list.stream().filter(d -> "在线".equals(d.getStatus())).count();
        long degradedCount = list.stream().filter(d -> "降级".equals(d.getStatus())).count();
        double ratio = online / (double) list.size();
        double avgScore = list.stream()
                .mapToInt(d -> d.getHealthScoreNumeric() != null ? d.getHealthScoreNumeric() : 0)
                .average()
                .orElse(0);
        if (ratio >= 0.85 && degradedCount <= 1) {
            return "优秀（综合约 " + Math.round(avgScore) + "）";
        }
        if (ratio >= 0.5) {
            return "良好（综合约 " + Math.round(avgScore) + "）";
        }
        return "需关注（综合约 " + Math.round(avgScore) + "）";
    }

    private List<DeviceStatusDTO> buildDtoListWithoutHighlightQuery() {
        List<VideoDevice> devices = videoDeviceRepository.findAll();
        List<DeviceStatusDTO> list = new ArrayList<>();
        for (VideoDevice d : devices) {
            list.add(toDeviceStatusDto(d, false));
        }
        return list;
    }

    @Override
    public MonitorStatusSummaryDTO getStatusSummary() {
        List<DeviceStatusDTO> list = buildDtoListWithoutHighlightQuery();
        MonitorStatusSummaryDTO s = new MonitorStatusSummaryDTO();
        s.setTotal(list.size());
        s.setOnline((int) list.stream().filter(d -> "在线".equals(d.getStatus())).count());
        s.setDegrade((int) list.stream().filter(d -> "降级".equals(d.getStatus())).count());
        s.setOffline((int) list.stream().filter(d -> "离线".equals(d.getStatus())).count());
        s.setOpenAlarmCount((int) monitorAlertRepository.findByStatusOrderByOccurredAtDesc(ST_OPEN).size());
        return s;
    }

    @Override
    public List<MonitorAlertVO> getOpenAlarms() {
        return monitorAlertRepository.findByStatusOrderByOccurredAtDesc(ST_OPEN).stream()
                .map(this::toAlertVo)
                .collect(Collectors.toList());
    }

    @Override
    public List<MonitorAlertVO> getAlarmHistory() {
        return monitorAlertRepository.findAll().stream()
                .sorted(Comparator.comparing(MonitorAlert::getOccurredAt).reversed())
                .map(this::toAlertVo)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public boolean confirmAlarm(Long alarmId, String operatorName) {
        MonitorAlert a = monitorAlertRepository.findById(alarmId).orElse(null);
        if (a == null || !ST_OPEN.equals(a.getStatus())) {
            return false;
        }
        a.setStatus(ST_CONFIRMED);
        a.setConfirmedAt(LocalDateTime.now());
        a.setConfirmedBy(operatorName != null ? operatorName : "admin");
        monitorAlertRepository.save(a);
        appendOpLog("ALARM_CONFIRM",
                "确认告警 id=" + alarmId + " type=" + a.getAlarmType(),
                operatorName);
        return true;
    }

    @Override
    public AlertRuleDTO getAlertRules() {
        return toRuleDto(loadOrCreateRule());
    }

    @Override
    @Transactional
    public void saveAlertRules(AlertRuleDTO dto, String operatorName) {
        AlertRule rule = loadOrCreateRule();
        if (dto.getMinSignalStrength() != null) {
            rule.setMinSignalStrength(dto.getMinSignalStrength());
        }
        if (dto.getMinFrameRate() != null) {
            rule.setMinFrameRate(dto.getMinFrameRate());
        }
        if (dto.getMaxServerCpuPercent() != null) {
            rule.setMaxServerCpuPercent(dto.getMaxServerCpuPercent());
        }
        if (dto.getMaxServerMemoryPercent() != null) {
            rule.setMaxServerMemoryPercent(dto.getMaxServerMemoryPercent());
        }
        if (dto.getMaxPacketLossPercent() != null) {
            rule.setMaxPacketLossPercent(dto.getMaxPacketLossPercent());
        }
        if (dto.getNotifyPopup() != null) {
            rule.setNotifyPopup(dto.getNotifyPopup());
        }
        if (dto.getNotifyMessage() != null) {
            rule.setNotifyMessage(dto.getNotifyMessage());
        }
        if (dto.getHeartbeatIntervalSeconds() != null) {
            rule.setHeartbeatIntervalSeconds(dto.getHeartbeatIntervalSeconds());
        }
        rule.setUpdateTime(LocalDateTime.now());
        alertRuleRepository.save(rule);
        try {
            appendOpLog("RULE_UPDATE", objectMapper.writeValueAsString(toRuleDto(rule)), operatorName);
        } catch (Exception e) {
            appendOpLog("RULE_UPDATE", "告警规则已更新", operatorName);
        }
    }

    @Override
    public void runScheduledHeartbeatAndAlerts() {
        List<VideoDevice> all = videoDeviceRepository.findAll();
        for (VideoDevice d : all) {
            try {
                videoDeviceService.deviceHeartbeat(d.getId());
            } catch (Exception ignored) {
                /* 单机 Demo：单设备探测失败不阻断整体 */
            }
        }
        evaluateAlerts();
    }

    @Override
    public List<MonitorOperationLogVO> getOperationLogs() {
        return monitorOperationLogRepository.findTop200ByOrderByCreateTimeDesc().stream()
                .map(this::toOpVo)
                .collect(Collectors.toList());
    }

    @Override
    public String exportAlarmsCsv() {
        List<MonitorAlert> rows = monitorAlertRepository.findAll().stream()
                .sorted(Comparator.comparing(MonitorAlert::getOccurredAt).reversed())
                .collect(Collectors.toList());
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff');
        sb.append("id,deviceId,deviceName,alarmType,alarmLevel,description,occurredAt,status,confirmedAt,confirmedBy\n");
        for (MonitorAlert r : rows) {
            sb.append(csv(r.getId())).append(',')
                    .append(csv(r.getDeviceId())).append(',')
                    .append(csv(r.getDeviceName())).append(',')
                    .append(csv(r.getAlarmType())).append(',')
                    .append(csv(r.getAlarmLevel())).append(',')
                    .append(csv(r.getDescription())).append(',')
                    .append(csv(r.getOccurredAt())).append(',')
                    .append(csv(r.getStatus())).append(',')
                    .append(csv(r.getConfirmedAt())).append(',')
                    .append(csv(r.getConfirmedBy())).append('\n');
        }
        return sb.toString();
    }

    @Override
    public String exportRulesJson() {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(toRuleDto(loadOrCreateRule()));
        } catch (Exception e) {
            return "{}";
        }
    }

    private static String csv(Object o) {
        if (o == null) {
            return "";
        }
        String s = o.toString().replace("\"", "\"\"");
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s + "\"";
        }
        return s;
    }

    private void evaluateAlerts() {
        AlertRule rule = loadOrCreateRule();
        List<VideoDevice> devices = videoDeviceRepository.findAll();
        for (VideoDevice d : devices) {
            String st = d.getStatus() != null ? d.getStatus() : "离线";
            if ("离线".equals(st)) {
                ensureOpen(d.getId(), d.getDeviceName(), TYPE_DEVICE_OFFLINE, "CRITICAL",
                        "设备掉线或视频流探测失败（设备 ID=" + d.getId() + "）");
                continue;
            }
            if ("降级".equals(st)) {
                ensureOpen(d.getId(), d.getDeviceName(), TYPE_DEVICE_DEGRADED, "WARN",
                        "设备降级运行：帧率/分辨率/信号强度未达最优（设备 ID=" + d.getId() + "）");
            }
            if ("在线".equals(st) || "降级".equals(st)) {
                double sig = d.getSignalStrength() != null ? d.getSignalStrength() : 0;
                if (sig < rule.getMinSignalStrength()) {
                    ensureOpen(d.getId(), d.getDeviceName(), TYPE_SIGNAL_LOW, "WARN",
                            String.format(Locale.ROOT, "信号强度 %.1f 低于阈值 %.1f", sig, rule.getMinSignalStrength()));
                }
                int fps = d.getFrameRate() != null ? d.getFrameRate() : 0;
                if (fps > 0 && fps < rule.getMinFrameRate()) {
                    ensureOpen(d.getId(), d.getDeviceName(), TYPE_FPS_LOW, "WARN",
                            String.format(Locale.ROOT, "帧率 %d 低于阈值 %d", fps, rule.getMinFrameRate()));
                }
            }
        }

        Map<String, Object> host = HostMetrics.snapshot();
        double cpu = asDouble(host.get("cpuUsage"));
        double mem = asDouble(host.get("memoryUsage"));
        double loss = asDouble(host.get("packetLossRate"));
        if (cpu > rule.getMaxServerCpuPercent()) {
            ensureOpen(SERVER_DEVICE_ID, "系统服务器", TYPE_SERVER_CPU, "WARN",
                    String.format(Locale.ROOT, "CPU 使用率 %.1f%% 超过阈值 %.1f%%", cpu, rule.getMaxServerCpuPercent()));
        }
        if (mem > rule.getMaxServerMemoryPercent()) {
            ensureOpen(SERVER_DEVICE_ID, "系统服务器", TYPE_SERVER_MEM, "WARN",
                    String.format(Locale.ROOT, "内存使用率 %.1f%% 超过阈值 %.1f%%", mem, rule.getMaxServerMemoryPercent()));
        }
        if (loss > rule.getMaxPacketLossPercent()) {
            ensureOpen(SERVER_DEVICE_ID, "系统服务器", TYPE_SERVER_PKT, "WARN",
                    String.format(Locale.ROOT, "网络丢包率 %.2f%% 超过阈值 %.2f%%", loss, rule.getMaxPacketLossPercent()));
        }
    }

    private static double asDouble(Object o) {
        if (o instanceof Number) {
            return ((Number) o).doubleValue();
        }
        return 0;
    }

    private void ensureOpen(Long deviceId, String deviceName, String type, String level, String desc) {
        if (monitorAlertRepository.existsByDeviceIdAndAlarmTypeAndStatus(deviceId, type, ST_OPEN)) {
            return;
        }
        MonitorAlert a = new MonitorAlert();
        a.setDeviceId(deviceId);
        a.setDeviceName(deviceName);
        a.setAlarmType(type);
        a.setAlarmLevel(level);
        a.setDescription(desc);
        a.setOccurredAt(LocalDateTime.now());
        a.setStatus(ST_OPEN);
        monitorAlertRepository.save(a);
    }

    private DeviceStatusDTO toDeviceStatusDto(VideoDevice d, boolean highlight) {
        DeviceStatusDTO dto = new DeviceStatusDTO();
        dto.setDeviceId(d.getId());
        dto.setDeviceName(d.getDeviceName());
        dto.setDeviceType(d.getDeviceType());
        String st = d.getStatus() != null ? d.getStatus() : "离线";
        dto.setStatus(st);
        dto.setSignalStrength(d.getSignalStrength());
        dto.setFrameRate(d.getFrameRate());
        dto.setResolution(d.getResolution());
        dto.setLastHeartbeatAt(d.getLastHeartbeatAt());
        int score = computeHealthNumeric(d, st);
        dto.setHealthScoreNumeric(score);
        dto.setHealthScoreLabel(labelForScore(score, st));
        dto.setAlertHighlight(highlight);
        return dto;
    }

    private static int computeHealthNumeric(VideoDevice d, String status) {
        if ("离线".equals(status)) {
            return 0;
        }
        double sig = d.getSignalStrength() != null ? d.getSignalStrength() : 0;
        int fps = d.getFrameRate() != null ? d.getFrameRate() : 0;
        double fpsPart = Math.min(30, fps) / 30.0 * 35.0;
        double sigPart = sig / 100.0 * 45.0;
        int resBonus = 20;
        String res = d.getResolution();
        if (res != null && res.contains("x")) {
            try {
                String w = res.substring(0, res.indexOf('x'));
                int rw = Integer.parseInt(w.trim());
                if (rw < 1280) {
                    resBonus = 10;
                }
            } catch (Exception ignored) {
                /* ignore */
            }
        }
        int total = (int) Math.round(sigPart + fpsPart + resBonus);
        if ("降级".equals(status)) {
            total = Math.min(total, 68);
        }
        return Math.max(0, Math.min(100, total));
    }

    private static String labelForScore(int score, String status) {
        if ("离线".equals(status)) {
            return "离线";
        }
        if (score >= 85) {
            return "优秀";
        }
        if (score >= 60) {
            return "良好";
        }
        return "一般";
    }

    private MonitorAlertVO toAlertVo(MonitorAlert a) {
        MonitorAlertVO v = new MonitorAlertVO();
        v.setId(a.getId());
        v.setDeviceId(a.getDeviceId());
        v.setDeviceName(a.getDeviceName());
        v.setAlarmType(a.getAlarmType());
        v.setAlarmLevel(a.getAlarmLevel());
        v.setDescription(a.getDescription());
        v.setOccurredAt(a.getOccurredAt());
        v.setStatus(a.getStatus());
        v.setConfirmedAt(a.getConfirmedAt());
        v.setConfirmedBy(a.getConfirmedBy());
        return v;
    }

    private MonitorOperationLogVO toOpVo(MonitorOperationLog o) {
        MonitorOperationLogVO v = new MonitorOperationLogVO();
        v.setId(o.getId());
        v.setActionType(o.getActionType());
        v.setDetail(o.getDetail());
        v.setOperatorName(o.getOperatorName());
        v.setCreateTime(o.getCreateTime());
        return v;
    }

    private void appendOpLog(String action, String detail, String operator) {
        MonitorOperationLog log = new MonitorOperationLog();
        log.setActionType(action);
        log.setDetail(detail);
        log.setOperatorName(operator != null ? operator : "admin");
        log.setCreateTime(LocalDateTime.now());
        monitorOperationLogRepository.save(log);
    }

    private AlertRule loadOrCreateRule() {
        List<AlertRule> all = alertRuleRepository.findAll();
        if (!all.isEmpty()) {
            return all.get(0);
        }
        AlertRule r = new AlertRule();
        r.setUpdateTime(LocalDateTime.now());
        return alertRuleRepository.save(r);
    }

    private AlertRuleDTO toRuleDto(AlertRule r) {
        AlertRuleDTO d = new AlertRuleDTO();
        d.setId(r.getId());
        d.setMinSignalStrength(r.getMinSignalStrength());
        d.setMinFrameRate(r.getMinFrameRate());
        d.setMaxServerCpuPercent(r.getMaxServerCpuPercent());
        d.setMaxServerMemoryPercent(r.getMaxServerMemoryPercent());
        d.setMaxPacketLossPercent(r.getMaxPacketLossPercent());
        d.setNotifyPopup(r.getNotifyPopup());
        d.setNotifyMessage(r.getNotifyMessage());
        d.setHeartbeatIntervalSeconds(r.getHeartbeatIntervalSeconds());
        return d;
    }
}
