package com.pvsystem.service.impl;

import com.pvsystem.dto.BatchImportResult;
import com.pvsystem.dto.BatchImportRowResult;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoDeviceDTO;
import com.pvsystem.dto.VideoDeviceSaveResult;
import com.pvsystem.dto.VideoProbeResult;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.VideoDeviceRepository;
import com.pvsystem.service.RtspPreviewService;
import com.pvsystem.config.MonitorDemoDeviceSeed;
import com.pvsystem.service.VideoDeviceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 视频设备服务（JPA 持久化 + RTSP 探测/预览）
 */
@Service
public class VideoDeviceServiceImpl implements VideoDeviceService {

    private final VideoDeviceRepository repository;
    private final RtspPreviewService rtspPreviewService;
    /** 同类自调用时通过代理触发各事务（批量导入逐条入库） */
    private VideoDeviceService self;

    public VideoDeviceServiceImpl(VideoDeviceRepository repository, RtspPreviewService rtspPreviewService) {
        this.repository = repository;
        this.rtspPreviewService = rtspPreviewService;
    }

    @Lazy
    @Autowired
    public void setSelf(VideoDeviceService self) {
        this.self = self;
    }

    @Override
    public List<VideoDevice> getDeviceList(VideoDeviceDTO query) {
        List<VideoDevice> all = repository.findAll(Sort.by(Sort.Direction.DESC, "id"));
        if (query == null || query.getStatus() == null || query.getStatus().isBlank()) {
            return all;
        }
        return all.stream()
                .filter(d -> query.getStatus().equals(d.getStatus()))
                .collect(Collectors.toList());
    }

    @Override
    public VideoDevice getDeviceById(Long id) {
        return repository.findById(id).orElse(null);
    }

    @Override
    @Transactional
    public VideoDeviceSaveResult addDevice(VideoDevice device) {
        LocalDateTime now = LocalDateTime.now();
        device.setId(null);
        device.setCreateTime(now);
        device.setUpdateTime(now);
        if (device.getStatus() == null || device.getStatus().isBlank()) {
            device.setStatus("离线");
        }
        if (device.getRtspPath() == null || device.getRtspPath().isBlank()) {
            device.setRtspPath("/");
        }
        if (device.getDevicePort() == null) {
            device.setDevicePort(554);
        }
        VideoDevice saved = repository.save(device);
        VideoProbeResult r;
        String proto = Optional.ofNullable(saved.getProtocolType()).orElse("RTSP");
        if ("RTSP".equalsIgnoreCase(proto)
                || "GB28181".equalsIgnoreCase(proto)
                || "HTTP-FLV".equalsIgnoreCase(proto)
                || "HTTP_FLV".equalsIgnoreCase(proto)) {
            r = rtspPreviewService.probe(saved);
            applyProbeToEntity(saved, r);
            saved.setUpdateTime(LocalDateTime.now());
            repository.save(saved);
        } else {
            r = VideoProbeResult.builder()
                    .success(false)
                    .failureCategory("PROTOCOL_UNSUPPORTED")
                    .message("当前协议类型未配置 ffprobe 探测")
                    .build();
            saved.setUpdateTime(LocalDateTime.now());
            repository.save(saved);
        }
        return VideoDeviceSaveResult.builder()
                .deviceId(saved.getId())
                .probeResult(r)
                .persisted(true)
                .build();
    }

    @Override
    @Transactional
    public VideoDeviceSaveResult updateDevice(VideoDevice device) {
        Optional<VideoDevice> existingOpt = repository.findById(device.getId());
        if (!existingOpt.isPresent()) {
            return VideoDeviceSaveResult.builder().persisted(false).build();
        }
        VideoDevice existing = existingOpt.get();
        rtspPreviewService.stopHlsPreview(device.getId());
        if (device.getPassword() == null || device.getPassword().isBlank()) {
            device.setPassword(existing.getPassword());
        }
        device.setCreateTime(existing.getCreateTime());
        device.setUpdateTime(LocalDateTime.now());
        if (device.getRtspPath() == null || device.getRtspPath().isBlank()) {
            device.setRtspPath("/");
        }
        repository.save(device);
        VideoDevice saved = repository.findById(device.getId()).orElse(device);
        VideoProbeResult r;
        String protoU = Optional.ofNullable(saved.getProtocolType()).orElse("RTSP");
        if ("RTSP".equalsIgnoreCase(protoU)
                || "GB28181".equalsIgnoreCase(protoU)
                || "HTTP-FLV".equalsIgnoreCase(protoU)
                || "HTTP_FLV".equalsIgnoreCase(protoU)) {
            r = rtspPreviewService.probe(saved);
            applyProbeToEntity(saved, r);
            saved.setUpdateTime(LocalDateTime.now());
            repository.save(saved);
        } else {
            r = VideoProbeResult.builder()
                    .success(false)
                    .failureCategory("PROTOCOL_UNSUPPORTED")
                    .message("当前协议类型未配置 ffprobe 探测")
                    .build();
            saved.setUpdateTime(LocalDateTime.now());
            repository.save(saved);
        }
        return VideoDeviceSaveResult.builder()
                .deviceId(saved.getId())
                .probeResult(r)
                .persisted(true)
                .build();
    }

    @Override
    @Transactional
    public boolean deleteDevice(Long id) {
        if (!repository.existsById(id)) {
            return false;
        }
        rtspPreviewService.stopHlsPreview(id);
        repository.deleteById(id);
        return true;
    }

    @Override
    public BatchImportResult batchImportDevices(List<VideoDevice> devices) {
        List<BatchImportRowResult> failures = new ArrayList<>();
        int probeOk = 0;
        int row = 0;
        for (VideoDevice device : devices) {
            row++;
            try {
                VideoDeviceSaveResult sr = self.addDevice(device);
                if (!sr.isPersisted()) {
                    failures.add(BatchImportRowResult.builder()
                            .rowNumber(row)
                            .deviceName(nullToEmpty(device.getDeviceName()))
                            .reason("保存失败")
                            .build());
                    continue;
                }
                if (sr.getProbeResult() != null && sr.getProbeResult().isSuccess()) {
                    probeOk++;
                } else {
                    String msg = sr.getProbeResult() != null ? sr.getProbeResult().getMessage() : "流验证失败";
                    failures.add(BatchImportRowResult.builder()
                            .rowNumber(row)
                            .deviceName(nullToEmpty(device.getDeviceName()))
                            .reason("已保存配置，视频流验证未通过：" + msg)
                            .build());
                }
            } catch (Exception ex) {
                failures.add(BatchImportRowResult.builder()
                        .rowNumber(row)
                        .deviceName(nullToEmpty(device.getDeviceName()))
                        .reason(ex.getMessage() != null ? ex.getMessage() : "导入异常")
                        .build());
            }
        }
        return BatchImportResult.builder()
                .totalRows(devices.size())
                .successCount(probeOk)
                .failureCount(failures.size())
                .failures(failures)
                .build();
    }

    @Override
    public BatchImportResult batchImportFromCsv(byte[] fileBytes) {
        List<BatchImportRowResult> failures = new ArrayList<>();
        int probeOk = 0;
        int dataRows = 0;
        try {
            List<String[]> rows = parseCsvLines(fileBytes);
            if (rows.size() < 2) {
                return BatchImportResult.builder()
                        .totalRows(0)
                        .successCount(0)
                        .failureCount(1)
                        .failures(List.of(BatchImportRowResult.builder()
                                .rowNumber(1)
                                .reason("文件缺少表头或数据行")
                                .build()))
                        .build();
            }
            String[] header = rows.get(0);
            for (int i = 1; i < rows.size(); i++) {
                String[] cols = rows.get(i);
                if (isBlankRow(cols)) {
                    continue;
                }
                dataRows++;
                int rowNum = i + 1;
                try {
                    VideoDevice d = mapCsvRowToDevice(cols, header);
                    VideoDeviceSaveResult sr = self.addDevice(d);
                    if (!sr.isPersisted()) {
                        failures.add(BatchImportRowResult.builder()
                                .rowNumber(rowNum)
                                .deviceName(nullToEmpty(d.getDeviceName()))
                                .reason("保存失败")
                                .build());
                        continue;
                    }
                    if (sr.getProbeResult() != null && sr.getProbeResult().isSuccess()) {
                        probeOk++;
                    } else {
                        String msg = sr.getProbeResult() != null ? sr.getProbeResult().getMessage() : "流验证失败";
                        failures.add(BatchImportRowResult.builder()
                                .rowNumber(rowNum)
                                .deviceName(nullToEmpty(d.getDeviceName()))
                                .reason("已保存配置，视频流验证未通过：" + msg)
                                .build());
                    }
                } catch (Exception ex) {
                    failures.add(BatchImportRowResult.builder()
                            .rowNumber(rowNum)
                            .deviceName("")
                            .reason(ex.getMessage() != null ? ex.getMessage() : "解析或保存失败")
                            .build());
                }
            }
        } catch (IOException e) {
            return BatchImportResult.builder()
                    .totalRows(0)
                    .successCount(0)
                    .failureCount(1)
                    .failures(List.of(BatchImportRowResult.builder()
                            .rowNumber(0)
                            .reason("读取文件失败：" + e.getMessage())
                            .build()))
                    .build();
        }
        return BatchImportResult.builder()
                .totalRows(dataRows)
                .successCount(probeOk)
                .failureCount(failures.size())
                .failures(failures)
                .build();
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }

    private static List<String[]> parseCsvLines(byte[] raw) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(raw), StandardCharsets.UTF_8))) {
            List<String[]> rows = new ArrayList<>();
            String line;
            boolean firstLine = true;
            while ((line = br.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    if (line.startsWith("\uFEFF")) {
                        line = line.substring(1);
                    }
                }
                if (line.isBlank()) {
                    continue;
                }
                rows.add(parseCsvLine(line));
            }
            return rows;
        }
    }

    private static String[] parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                fields.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        fields.add(cur.toString().trim());
        return fields.toArray(new String[0]);
    }

    private static boolean isBlankRow(String[] cols) {
        if (cols == null || cols.length == 0) {
            return true;
        }
        for (String c : cols) {
            if (c != null && !c.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private VideoDevice mapCsvRowToDevice(String[] cols, String[] headerRow) {
        Map<String, Integer> hi = headerIndex(headerRow);
        String name = requireCol(cols, hi, "deviceName", "设备名称");
        String ip = requireCol(cols, hi, "deviceIp", "ip", "deviceip", "ip地址");
        String portStr = requireCol(cols, hi, "devicePort", "port", "端口");
        String protocol = requireCol(cols, hi, "protocolType", "protocol", "协议", "协议类型");
        String dtype = getCol(cols, hi, "deviceType", "类型", "设备类型");
        String user = getCol(cols, hi, "username", "用户名");
        String pass = getCol(cols, hi, "password", "密码");
        String path = getCol(cols, hi, "rtspPath", "rtsppath", "路径", "rtsp路径");

        int port;
        try {
            port = Integer.parseInt(portStr.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("端口必须为有效数字");
        }
        VideoDevice d = new VideoDevice();
        d.setDeviceName(name.trim());
        d.setDeviceIp(ip.trim());
        d.setDevicePort(port);
        d.setProtocolType(protocol.trim());
        d.setDeviceType(dtype != null && !dtype.isBlank() ? dtype.trim() : "枪机");
        d.setUsername(user != null ? user.trim() : "");
        d.setPassword(pass != null ? pass : "");
        d.setRtspPath(path != null && !path.isBlank() ? path.trim() : "/");
        return d;
    }

    private static Map<String, Integer> headerIndex(String[] headerRow) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < headerRow.length; i++) {
            String key = headerRow[i] == null ? "" : headerRow[i].trim().toLowerCase(Locale.ROOT);
            m.put(key, i);
        }
        return m;
    }

    private static String requireCol(String[] cols, Map<String, Integer> hi, String... keys) {
        String v = getCol(cols, hi, keys);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("缺少必填列：" + keys[0]);
        }
        return v;
    }

    private static String getCol(String[] cols, Map<String, Integer> hi, String... keys) {
        for (String k : keys) {
            Integer idx = hi.get(k.toLowerCase(Locale.ROOT));
            if (idx != null && idx >= 0 && idx < cols.length) {
                String val = cols[idx];
                return val != null ? val : "";
            }
        }
        return "";
    }

    @Override
    public Object getDeviceStatusSummary() {
        Map<String, Integer> summary = new HashMap<>();
        summary.put("在线", 0);
        summary.put("离线", 0);
        summary.put("降级", 0);
        List<VideoDevice> all = repository.findAll();
        summary.put("总数", all.size());
        for (VideoDevice device : all) {
            String status = device.getStatus() != null ? device.getStatus() : "离线";
            summary.merge(status, 1, Integer::sum);
        }
        return summary;
    }

    @Override
    @Transactional
    public boolean deviceHeartbeat(Long id) {
        VideoDevice device = repository.findById(id).orElse(null);
        if (device == null) {
            return false;
        }
        if (MonitorDemoDeviceSeed.isDemoDevice(device)) {
            touchDemoDeviceHeartbeat(device);
            return !"离线".equals(device.getStatus());
        }
        VideoProbeResult r = rtspPreviewService.probe(device);
        applyProbeToEntity(device, r);
        device.setUpdateTime(LocalDateTime.now());
        repository.save(device);
        return r.isSuccess();
    }

    @Override
    public PreviewSessionDTO startPreview(Long id, boolean disableDistortionRemap) {
        VideoDevice device = repository.findById(id).orElseThrow(() -> new IllegalArgumentException("设备不存在"));
        PreviewSessionDTO dto = rtspPreviewService.startHlsPreview(device, disableDistortionRemap);
        device.setStatus("在线");
        device.setLastHeartbeatAt(LocalDateTime.now());
        device.setUpdateTime(LocalDateTime.now());
        repository.save(device);
        return dto;
    }

    @Override
    public void stopPreview(Long id) {
        rtspPreviewService.stopHlsPreview(id);
    }

    @Override
    public PreviewSessionDTO getPreviewStatus(Long id) {
        return rtspPreviewService.getPreviewStatus(id);
    }

    /** 演示设备不发起 RTSP 探测，仅刷新在线/降级设备的心跳时间。 */
    private void touchDemoDeviceHeartbeat(VideoDevice device) {
        String st = device.getStatus() != null ? device.getStatus() : "离线";
        if ("在线".equals(st) || "降级".equals(st)) {
            device.setLastHeartbeatAt(LocalDateTime.now());
        }
        device.setUpdateTime(LocalDateTime.now());
        repository.save(device);
    }

    private static void applyProbeToEntity(VideoDevice device, VideoProbeResult r) {
        if (r.isSuccess()) {
            double fps = r.getFrameRate() != null && r.getFrameRate() > 0 ? Math.min(60.0, r.getFrameRate()) : 0.0;
            double signal = 62.0 + (fps / 60.0) * 28.0;
            if (r.getWidth() != null && r.getWidth() >= 1920) {
                signal += 6.0;
            }
            device.setSignalStrength(Math.min(100.0, signal));
            device.setLastHeartbeatAt(LocalDateTime.now());
            if (r.getWidth() != null && r.getHeight() != null && r.getWidth() > 0) {
                device.setResolution(r.getWidth() + "x" + r.getHeight());
            }
            int fpsInt = 0;
            if (r.getFrameRate() != null && r.getFrameRate() > 0) {
                fpsInt = (int) Math.round(r.getFrameRate());
                device.setFrameRate(fpsInt);
            }
            boolean degraded = fpsInt > 0 && fpsInt < 12;
            if (device.getSignalStrength() != null && device.getSignalStrength() < 45.0) {
                degraded = true;
            }
            if (r.getWidth() != null && r.getHeight() != null && (r.getWidth() < 640 || r.getHeight() < 480)) {
                degraded = true;
            }
            device.setStatus(degraded ? "降级" : "在线");
        } else {
            device.setStatus("离线");
            device.setSignalStrength(0.0);
        }
    }
}
