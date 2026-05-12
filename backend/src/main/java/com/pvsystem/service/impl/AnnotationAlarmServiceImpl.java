package com.pvsystem.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pvsystem.config.ws.ExternalAlarmWebSocketHandler;
import com.pvsystem.dto.PageResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.AnnotationAlarmOperationLog;
import com.pvsystem.entity.DeviceAnnotation;
import com.pvsystem.repository.AlarmEventRepository;
import com.pvsystem.repository.AnnotationAlarmOperationLogRepository;
import com.pvsystem.repository.DeviceAnnotationRepository;
import com.pvsystem.service.AnnotationAlarmService;
import com.pvsystem.util.AlarmDisplayStyleUtil;
import com.pvsystem.util.SimpleCsvLine;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.criteria.Predicate;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 标注持久化（H2）、外部告警入库与广播、操作日志与批量导入导出。
 */
@Service
public class AnnotationAlarmServiceImpl implements AnnotationAlarmService {

    private static final DataFormatter XLS_FMT = new DataFormatter();

    /** 与 FusionStitchPlanServiceImpl 推送的告警类型一致；仅管理员可经 API/WS 收到。 */
    private static final String FUSION_STITCH_DEGRADATION_ALARM_TYPE = "融合摄像机故障降级";

    /** 与 FusionStitchPreviewServiceImpl 在 FFmpeg 异常退出时推送的类型一致；仅管理员可经 API/WS 收到。 */
    private static final String FUSION_STITCH_RUNTIME_FAULT_ALARM_TYPE = "融合拼接运行故障";

    private static final double REF_CANVAS_W = 800d;
    private static final double REF_CANVAS_H = 400d;
    private static final DateTimeFormatter ISO_DT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ObjectMapper objectMapper;
    private final ExternalAlarmWebSocketHandler externalAlarmWebSocketHandler;
    private final DeviceAnnotationRepository deviceAnnotationRepository;
    private final AlarmEventRepository alarmEventRepository;
    private final AnnotationAlarmOperationLogRepository operationLogRepository;

    public AnnotationAlarmServiceImpl(ObjectMapper objectMapper,
                                      ExternalAlarmWebSocketHandler externalAlarmWebSocketHandler,
                                      DeviceAnnotationRepository deviceAnnotationRepository,
                                      AlarmEventRepository alarmEventRepository,
                                      AnnotationAlarmOperationLogRepository operationLogRepository) {
        this.objectMapper = objectMapper;
        this.externalAlarmWebSocketHandler = externalAlarmWebSocketHandler;
        this.deviceAnnotationRepository = deviceAnnotationRepository;
        this.alarmEventRepository = alarmEventRepository;
        this.operationLogRepository = operationLogRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeviceAnnotation> getAnnotationList() {
        List<DeviceAnnotation> list = deviceAnnotationRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        list.forEach(this::hydrateNorms);
        return list;
    }

    @Override
    @Transactional(readOnly = true)
    public DeviceAnnotation getAnnotationById(Long id) {
        return deviceAnnotationRepository.findById(id).map(a -> {
            hydrateNorms(a);
            return a;
        }).orElse(null);
    }

    @Override
    @Transactional
    public boolean addAnnotation(DeviceAnnotation annotation, String operatorUsername) {
        annotation.setId(null);
        LocalDateTime now = LocalDateTime.now();
        annotation.setCreateTime(now);
        annotation.setUpdateTime(now);
        fillNormsFromLegacy(annotation);
        DeviceAnnotation saved = deviceAnnotationRepository.save(annotation);
        appendLog("ANNOTATION", "CREATE", operatorUsername, "annotation:" + saved.getId(),
                "创建标注 " + saved.getAnnotationName(), safeJson(saved));
        return true;
    }

    @Override
    @Transactional
    public boolean updateAnnotation(DeviceAnnotation annotation, String operatorUsername) {
        if (annotation.getId() == null || !deviceAnnotationRepository.existsById(annotation.getId())) {
            return false;
        }
        annotation.setUpdateTime(LocalDateTime.now());
        fillNormsFromLegacy(annotation);
        DeviceAnnotation saved = deviceAnnotationRepository.save(annotation);
        appendLog("ANNOTATION", "UPDATE", operatorUsername, "annotation:" + saved.getId(),
                "更新标注 " + saved.getAnnotationName(), safeJson(saved));
        return true;
    }

    @Override
    @Transactional
    public boolean deleteAnnotation(Long id, String operatorUsername) {
        return deviceAnnotationRepository.findById(id).map(row -> {
            deviceAnnotationRepository.deleteById(id);
            appendLog("ANNOTATION", "DELETE", operatorUsername, "annotation:" + id,
                    "删除标注 " + row.getAnnotationName(), safeJson(row));
            return true;
        }).orElse(false);
    }

    @Override
    @Transactional
    public boolean batchImportAnnotations(List<DeviceAnnotation> annotations, String operatorUsername) {
        if (annotations == null || annotations.isEmpty()) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        int n = 0;
        for (DeviceAnnotation a : annotations) {
            a.setId(null);
            a.setCreateTime(now);
            a.setUpdateTime(now);
            fillNormsFromLegacy(a);
            deviceAnnotationRepository.save(a);
            n++;
        }
        appendLog("ANNOTATION", "BATCH_IMPORT", operatorUsername, null,
                "JSON 批量导入标注 " + n + " 条", null);
        return true;
    }

    @Override
    @Transactional
    public int batchDeleteAnnotations(List<Long> ids, String operatorUsername) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        int c = 0;
        for (Long id : ids) {
            if (id != null && deviceAnnotationRepository.existsById(id)) {
                deviceAnnotationRepository.deleteById(id);
                c++;
            }
        }
        appendLog("ANNOTATION", "BATCH_DELETE", operatorUsername, null,
                "批量删除标注 " + c + " 条", ids.toString());
        return c;
    }

    @Override
    @Transactional
    public Map<String, Object> refreshAnnotationDynamicDemo(Long annotationId) {
        DeviceAnnotation d = deviceAnnotationRepository.findById(annotationId)
                .orElseThrow(() -> new IllegalArgumentException("标注不存在"));
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("dataSourceKey", d.getDataSource());
        payload.put("temperatureC", Math.round((22d + r.nextDouble(-3, 5)) * 10d) / 10d);
        payload.put("humidityPct", Math.round((55d + r.nextDouble(-10, 15)) * 10d) / 10d);
        payload.put("updatedAt", LocalDateTime.now().toString());
        try {
            d.setDynamicDataJson(objectMapper.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        d.setUpdateTime(LocalDateTime.now());
        deviceAnnotationRepository.save(d);
        return payload;
    }

    @Override
    @Transactional
    public boolean receiveExternalAlarm(AlarmEvent alarm) {
        alarm.setId(null);
        LocalDateTime now = LocalDateTime.now();
        if (alarm.getAlarmTime() == null) {
            alarm.setAlarmTime(now);
        }
        alarm.setCreateTime(now);
        if (alarm.getStatus() == null || alarm.getStatus().isBlank()) {
            alarm.setStatus("未确认");
        }
        hydrateAlarmPositions(alarm);
        AlarmEvent saved = alarmEventRepository.save(alarm);
        appendLog("ALARM", "RECEIVE", alarm.getAlarmSource() != null ? alarm.getAlarmSource() : "EXTERNAL",
                "alarm:" + saved.getId(), "接收告警 " + saved.getAlarmType(), safeJson(saved));
        saved.setDisplayStyle(AlarmDisplayStyleUtil.buildStyle(saved));
        pushAlarmToWebSocket(saved);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AlarmEvent> getActiveAlarms(boolean adminViewer) {
        List<String> st = Arrays.asList("未确认", "处理中");
        List<AlarmEvent> list = alarmEventRepository.findByStatusInOrderByAlarmTimeDesc(st);
        if (adminViewer) {
            return list;
        }
        return list.stream()
                .filter(a -> !FUSION_STITCH_DEGRADATION_ALARM_TYPE.equals(a.getAlarmType())
                        && !FUSION_STITCH_RUNTIME_FAULT_ALARM_TYPE.equals(a.getAlarmType()))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<AlarmEvent> pageAlarms(int page, int size, String status, String alarmType,
                                             String alarmSource, String keyword,
                                             LocalDateTime timeFrom, LocalDateTime timeTo,
                                             boolean adminViewer) {
        Page<AlarmEvent> p = alarmEventRepository.findAll(
                alarmSpec(status, alarmType, alarmSource, keyword, timeFrom, timeTo, adminViewer),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                        Sort.by(Sort.Direction.DESC, "alarmTime")));
        return toPage(p);
    }

    @Override
    @Transactional
    public boolean confirmAlarm(Long alarmId, String user, String handleResult) {
        return alarmEventRepository.findById(alarmId).map(alarm -> {
            alarm.setStatus("已处置");
            alarm.setConfirmTime(LocalDateTime.now());
            alarm.setConfirmUser(user);
            alarm.setHandleResult(handleResult);
            alarmEventRepository.save(alarm);
            appendLog("ALARM", "DISPOSE", user, "alarm:" + alarmId,
                    "告警处置：" + alarm.getAlarmType(), handleResult);
            AlarmEvent broadcast = new AlarmEvent();
            broadcast.setId(alarm.getId());
            broadcast.setStatus(alarm.getStatus());
            broadcast.setAlarmType(alarm.getAlarmType());
            broadcastAlarm("ALARM_DISPOSED", broadcast);
            return true;
        }).orElse(false);
    }

    @Override
    public void pushAlarmToWebSocket(AlarmEvent alarm) {
        broadcastAlarm("ALARM_PUSH", alarm);
    }

    private void broadcastAlarm(String eventType, AlarmEvent alarm) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("eventType", eventType);
            root.set("alarm", objectMapper.valueToTree(alarm));
            String json = objectMapper.writeValueAsString(root);
            if (needAdminOnlyWebSocketPush(alarm)) {
                externalAlarmWebSocketHandler.broadcastToAdmins(json);
            } else {
                externalAlarmWebSocketHandler.broadcast(json);
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("告警序列化失败", e);
        }
    }

    private static boolean needAdminOnlyWebSocketPush(AlarmEvent alarm) {
        if (alarm == null || alarm.getAlarmType() == null) {
            return false;
        }
        String t = alarm.getAlarmType();
        return FUSION_STITCH_DEGRADATION_ALARM_TYPE.equals(t) || FUSION_STITCH_RUNTIME_FAULT_ALARM_TYPE.equals(t);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAnnotationsCsv() {
        List<DeviceAnnotation> list = deviceAnnotationRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        String header = "annotationName,annotationType,normX,normY,positionX,positionY,associatedDeviceId,associatedSensorType,deviceModel,installLocation,dataSource,staticInfoJson,isVisible,remark\n";
        StringBuilder sb = new StringBuilder(header);
        for (DeviceAnnotation a : list) {
            hydrateNorms(a);
            sb.append(SimpleCsvLine.escape(str(a.getAnnotationName()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getAnnotationType()))).append(',');
            sb.append(n(a.getNormX())).append(',');
            sb.append(n(a.getNormY())).append(',');
            sb.append(n(a.getPositionX())).append(',');
            sb.append(n(a.getPositionY())).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getAssociatedDeviceId()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getAssociatedSensorType()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getDeviceModel()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getInstallLocation()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getDataSource()))).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getStaticInfoJson()))).append(',');
            sb.append(a.getIsVisible() != null ? a.getIsVisible() : 1).append(',');
            sb.append(SimpleCsvLine.escape(str(a.getRemark())));
            sb.append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    @Transactional
    public int importAnnotationsCsv(byte[] fileBytes, String operatorUsername) {
        String text = new String(fileBytes, StandardCharsets.UTF_8).replace("\uFEFF", "");
        String[] lines = text.split("\\R");
        if (lines.length < 2) {
            return 0;
        }
        List<String> header = SimpleCsvLine.split(lines[0]);
        Map<String, Integer> idx = headerIndex(header);
        int n = 0;
        LocalDateTime now = LocalDateTime.now();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            List<String> cols = SimpleCsvLine.split(lines[i]);
            DeviceAnnotation a = rowToAnnotation(idx, cols);
            a.setId(null);
            a.setCreateTime(now);
            a.setUpdateTime(now);
            fillNormsFromLegacy(a);
            deviceAnnotationRepository.save(a);
            n++;
        }
        appendLog("ANNOTATION", "BATCH_IMPORT", operatorUsername, null, "CSV 导入标注 " + n + " 条", null);
        return n;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportAnnotationsExcel() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sh = wb.createSheet("annotations");
            int r = 0;
            Row head = sh.createRow(r++);
            String[] headers = {"annotationName", "annotationType", "normX", "normY", "positionX", "positionY",
                    "associatedDeviceId", "associatedSensorType", "deviceModel", "installLocation", "dataSource",
                    "staticInfoJson", "isVisible", "remark"};
            for (int i = 0; i < headers.length; i++) {
                head.createCell(i).setCellValue(headers[i]);
            }
            List<DeviceAnnotation> list = deviceAnnotationRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
            for (DeviceAnnotation a : list) {
                hydrateNorms(a);
                Row row = sh.createRow(r++);
                int c = 0;
                row.createCell(c++).setCellValue(str(a.getAnnotationName()));
                row.createCell(c++).setCellValue(str(a.getAnnotationType()));
                row.createCell(c++).setCellValue(a.getNormX() != null ? a.getNormX() : 0d);
                row.createCell(c++).setCellValue(a.getNormY() != null ? a.getNormY() : 0d);
                row.createCell(c++).setCellValue(a.getPositionX() != null ? a.getPositionX() : 0d);
                row.createCell(c++).setCellValue(a.getPositionY() != null ? a.getPositionY() : 0d);
                row.createCell(c++).setCellValue(str(a.getAssociatedDeviceId()));
                row.createCell(c++).setCellValue(str(a.getAssociatedSensorType()));
                row.createCell(c++).setCellValue(str(a.getDeviceModel()));
                row.createCell(c++).setCellValue(str(a.getInstallLocation()));
                row.createCell(c++).setCellValue(str(a.getDataSource()));
                row.createCell(c++).setCellValue(str(a.getStaticInfoJson()));
                row.createCell(c++).setCellValue(a.getIsVisible() != null ? a.getIsVisible() : 1);
                row.createCell(c).setCellValue(str(a.getRemark()));
            }
            wb.write(bos);
            return bos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("导出 Excel 失败", e);
        }
    }

    @Override
    @Transactional
    public int importAnnotationsExcel(byte[] fileBytes, String operatorUsername) {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(fileBytes))) {
            Sheet sh = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sh == null) {
                return 0;
            }
            Row headRow = sh.getRow(0);
            if (headRow == null) {
                return 0;
            }
            Map<String, Integer> idx = new LinkedHashMap<>();
            for (Cell cell : headRow) {
                if (cell != null) {
                    String h = XLS_FMT.formatCellValue(cell).trim();
                    if (!h.isEmpty()) {
                        idx.put(h.toLowerCase(Locale.ROOT), cell.getColumnIndex());
                    }
                }
            }
            int n = 0;
            LocalDateTime now = LocalDateTime.now();
            for (int ri = 1; ri <= sh.getLastRowNum(); ri++) {
                Row row = sh.getRow(ri);
                if (row == null) {
                    continue;
                }
                DeviceAnnotation a = new DeviceAnnotation();
                a.setAnnotationName(cellStr(row, idx, "annotationname"));
                if (a.getAnnotationName() == null || a.getAnnotationName().isBlank()) {
                    continue;
                }
                a.setAnnotationType(cellStr(row, idx, "annotationtype"));
                a.setNormX(cellDouble(row, idx, "normx"));
                a.setNormY(cellDouble(row, idx, "normy"));
                a.setPositionX(cellDouble(row, idx, "positionx"));
                a.setPositionY(cellDouble(row, idx, "positiony"));
                a.setAssociatedDeviceId(cellStr(row, idx, "associateddeviceid"));
                a.setAssociatedSensorType(cellStr(row, idx, "associatedsensortype"));
                a.setDeviceModel(cellStr(row, idx, "devicemodel"));
                a.setInstallLocation(cellStr(row, idx, "installlocation"));
                a.setDataSource(cellStr(row, idx, "datasource"));
                a.setStaticInfoJson(cellStr(row, idx, "staticinfojson"));
                Integer vis = cellInt(row, idx, "isvisible");
                a.setIsVisible(vis != null ? vis : 1);
                a.setRemark(cellStr(row, idx, "remark"));
                a.setCreateTime(now);
                a.setUpdateTime(now);
                fillNormsFromLegacy(a);
                deviceAnnotationRepository.save(a);
                n++;
            }
            appendLog("ANNOTATION", "BATCH_IMPORT", operatorUsername, null, "Excel 导入标注 " + n + " 条", null);
            return n;
        } catch (Exception e) {
            throw new IllegalStateException("导入 Excel 失败", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<AnnotationAlarmOperationLog> pageLogs(int page, int size, String logCategory,
                                                            String actionType, String operatorName,
                                                            String keyword, LocalDateTime timeFrom,
                                                            LocalDateTime timeTo) {
        Page<AnnotationAlarmOperationLog> p = operationLogRepository.findAll(
                logSpec(logCategory, actionType, operatorName, keyword, timeFrom, timeTo),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200),
                        Sort.by(Sort.Direction.DESC, "createdAt")));
        return toPage(p);
    }

    @Override
    @Transactional
    public AnnotationAlarmOperationLog createOperationLog(AnnotationAlarmOperationLog row) {
        if (row.getCreatedAt() == null) {
            row.setCreatedAt(LocalDateTime.now());
        }
        return operationLogRepository.save(row);
    }

    @Override
    @Transactional
    public AnnotationAlarmOperationLog updateOperationLog(AnnotationAlarmOperationLog row) {
        if (row.getId() == null || !operationLogRepository.existsById(row.getId())) {
            throw new IllegalArgumentException("日志不存在");
        }
        return operationLogRepository.save(row);
    }

    @Override
    @Transactional
    public boolean deleteOperationLog(Long id) {
        if (!operationLogRepository.existsById(id)) {
            return false;
        }
        operationLogRepository.deleteById(id);
        appendLog("LOG_AUDIT", "LOG_DELETE", "system", "log:" + id, "删除操作日志", null);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportOperationLogsCsv(String logCategory, String actionType, String operatorName,
                                         String keyword, LocalDateTime timeFrom, LocalDateTime timeTo) {
        List<AnnotationAlarmOperationLog> list = operationLogRepository.findAll(
                logSpec(logCategory, actionType, operatorName, keyword, timeFrom, timeTo),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        String header = "id\tcreatedAt\tlogCategory\tactionType\toperatorName\tresourceRef\tsummary\tdetail\n";
        StringBuilder sb = new StringBuilder(header);
        for (AnnotationAlarmOperationLog l : list) {
            sb.append(l.getId()).append('\t');
            sb.append(l.getCreatedAt() != null ? ISO_DT.format(l.getCreatedAt()) : "").append('\t');
            sb.append(str(l.getLogCategory())).append('\t');
            sb.append(str(l.getActionType())).append('\t');
            sb.append(str(l.getOperatorName())).append('\t');
            sb.append(str(l.getResourceRef())).append('\t');
            sb.append(str(l.getSummary())).append('\t');
            sb.append(str(l.getDetail())).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    @Transactional
    public int importOperationLogsCsv(byte[] fileBytes, String operatorUsername) {
        String text = new String(fileBytes, StandardCharsets.UTF_8).replace("\uFEFF", "");
        String[] lines = text.split("\\R");
        if (lines.length < 2) {
            return 0;
        }
        int n = 0;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            String[] cols = lines[i].split("\t", -1);
            if (cols.length < 7) {
                continue;
            }
            AnnotationAlarmOperationLog l = new AnnotationAlarmOperationLog();
            try {
                if (!cols[0].isBlank()) {
                    l.setId(Long.parseLong(cols[0].trim()));
                }
            } catch (NumberFormatException ignored) {
                l.setId(null);
            }
            l.setCreatedAt(parseDt(cols[1]));
            l.setLogCategory(emptyToDefault(cols[2], "LOG_AUDIT"));
            l.setActionType(emptyToDefault(cols[3], "IMPORT"));
            l.setOperatorName(emptyToDefault(cols[4], operatorUsername));
            l.setResourceRef(cols[5]);
            l.setSummary(cols[6]);
            l.setDetail(cols.length > 7 ? cols[7] : null);
            if (l.getCreatedAt() == null) {
                l.setCreatedAt(LocalDateTime.now());
            }
            if (l.getId() != null && operationLogRepository.existsById(l.getId())) {
                l.setId(null);
            }
            operationLogRepository.save(l);
            n++;
        }
        appendLog("LOG_AUDIT", "LOG_IMPORT", operatorUsername, null, "导入操作日志 " + n + " 条", null);
        return n;
    }

    private void appendLog(String category, String action, String operator, String resourceRef, String summary, String detail) {
        AnnotationAlarmOperationLog log = new AnnotationAlarmOperationLog();
        log.setLogCategory(category);
        log.setActionType(action);
        log.setOperatorName(operator != null ? operator : "system");
        log.setResourceRef(resourceRef);
        log.setSummary(summary);
        log.setDetail(detail);
        log.setCreatedAt(LocalDateTime.now());
        operationLogRepository.save(log);
    }

    private void hydrateNorms(DeviceAnnotation a) {
        if (a.getNormX() == null && a.getPositionX() != null) {
            a.setNormX(clamp01(a.getPositionX() / REF_CANVAS_W));
        }
        if (a.getNormY() == null && a.getPositionY() != null) {
            a.setNormY(clamp01(a.getPositionY() / REF_CANVAS_H));
        }
    }

    private void fillNormsFromLegacy(DeviceAnnotation a) {
        hydrateNorms(a);
        if (a.getPositionX() == null && a.getNormX() != null) {
            a.setPositionX(a.getNormX() * REF_CANVAS_W);
        }
        if (a.getPositionY() == null && a.getNormY() != null) {
            a.setPositionY(a.getNormY() * REF_CANVAS_H);
        }
    }

    private void hydrateAlarmPositions(AlarmEvent alarm) {
        if (alarm.getNormX() == null && alarm.getPositionX() != null) {
            alarm.setNormX(clamp01(alarm.getPositionX() / REF_CANVAS_W));
        }
        if (alarm.getNormY() == null && alarm.getPositionY() != null) {
            alarm.setNormY(clamp01(alarm.getPositionY() / REF_CANVAS_H));
        }
        if (alarm.getPositionX() == null && alarm.getNormX() != null) {
            alarm.setPositionX(alarm.getNormX() * REF_CANVAS_W);
        }
        if (alarm.getPositionY() == null && alarm.getNormY() != null) {
            alarm.setPositionY(alarm.getNormY() * REF_CANVAS_H);
        }
    }

    private static double clamp01(Double v) {
        if (v == null) {
            return 0d;
        }
        return Math.max(0d, Math.min(1d, v));
    }

    private String safeJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            return String.valueOf(o);
        }
    }

    private Specification<AlarmEvent> alarmSpec(String status, String alarmType, String alarmSource,
                                                  String keyword, LocalDateTime timeFrom, LocalDateTime timeTo,
                                                  boolean adminViewer) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (status != null && !status.isBlank()) {
                ps.add(cb.equal(root.get("status"), status.trim()));
            }
            if (alarmType != null && !alarmType.isBlank()) {
                ps.add(cb.like(root.get("alarmType"), "%" + alarmType.trim() + "%"));
            }
            if (alarmSource != null && !alarmSource.isBlank()) {
                ps.add(cb.like(root.get("alarmSource"), "%" + alarmSource.trim() + "%"));
            }
            if (keyword != null && !keyword.isBlank()) {
                String k = "%" + keyword.trim() + "%";
                ps.add(cb.or(
                        cb.like(root.get("alarmContent"), k),
                        cb.like(root.get("alarmType"), k),
                        cb.like(root.get("spaceLabel"), k),
                        cb.like(root.get("associatedDeviceId"), k)
                ));
            }
            if (timeFrom != null) {
                ps.add(cb.greaterThanOrEqualTo(root.get("alarmTime"), timeFrom));
            }
            if (timeTo != null) {
                ps.add(cb.lessThanOrEqualTo(root.get("alarmTime"), timeTo));
            }
            if (!adminViewer) {
                ps.add(cb.or(
                        cb.isNull(root.get("alarmType")),
                        cb.and(
                                cb.notEqual(root.get("alarmType"), FUSION_STITCH_DEGRADATION_ALARM_TYPE),
                                cb.notEqual(root.get("alarmType"), FUSION_STITCH_RUNTIME_FAULT_ALARM_TYPE))));
            }
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };
    }

    private Specification<AnnotationAlarmOperationLog> logSpec(String logCategory, String actionType,
                                                             String operatorName, String keyword,
                                                             LocalDateTime timeFrom, LocalDateTime timeTo) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (logCategory != null && !logCategory.isBlank()) {
                ps.add(cb.equal(root.get("logCategory"), logCategory.trim()));
            }
            if (actionType != null && !actionType.isBlank()) {
                ps.add(cb.like(root.get("actionType"), "%" + actionType.trim() + "%"));
            }
            if (operatorName != null && !operatorName.isBlank()) {
                ps.add(cb.like(root.get("operatorName"), "%" + operatorName.trim() + "%"));
            }
            if (keyword != null && !keyword.isBlank()) {
                String k = "%" + keyword.trim() + "%";
                ps.add(cb.or(
                        cb.like(root.get("summary"), k),
                        cb.like(root.get("detail"), k),
                        cb.like(root.get("resourceRef"), k)
                ));
            }
            if (timeFrom != null) {
                ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), timeFrom));
            }
            if (timeTo != null) {
                ps.add(cb.lessThanOrEqualTo(root.get("createdAt"), timeTo));
            }
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };
    }

    private Map<String, Integer> headerIndex(List<String> header) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            m.put(header.get(i).trim().toLowerCase(Locale.ROOT), i);
        }
        return m;
    }

    private DeviceAnnotation rowToAnnotation(Map<String, Integer> idx, List<String> cols) {
        DeviceAnnotation a = new DeviceAnnotation();
        a.setAnnotationName(reqStr(idx, cols, "annotationname"));
        a.setAnnotationType(strVal(idx, cols, "annotationtype"));
        a.setNormX(reqDouble(idx, cols, "normx"));
        a.setNormY(reqDouble(idx, cols, "normy"));
        a.setPositionX(reqDouble(idx, cols, "positionx"));
        a.setPositionY(reqDouble(idx, cols, "positiony"));
        a.setAssociatedDeviceId(strVal(idx, cols, "associateddeviceid"));
        a.setAssociatedSensorType(strVal(idx, cols, "associatedsensortype"));
        a.setDeviceModel(strVal(idx, cols, "devicemodel"));
        a.setInstallLocation(strVal(idx, cols, "installlocation"));
        a.setDataSource(strVal(idx, cols, "datasource"));
        a.setStaticInfoJson(strVal(idx, cols, "staticinfojson"));
        String vis = strVal(idx, cols, "isvisible");
        int iv = 1;
        if (vis != null && !vis.isBlank()) {
            try {
                iv = Integer.parseInt(vis.trim());
            } catch (NumberFormatException ignored) {
                iv = 1;
            }
        }
        a.setIsVisible(iv);
        a.setRemark(strVal(idx, cols, "remark"));
        return a;
    }

    private static String reqStr(Map<String, Integer> idx, List<String> cols, String key) {
        Integer i = idx.get(key);
        if (i == null || i >= cols.size()) {
            return "";
        }
        return cols.get(i).trim();
    }

    private static String strVal(Map<String, Integer> idx, List<String> cols, String key) {
        Integer i = idx.get(key);
        if (i == null || i >= cols.size()) {
            return null;
        }
        String v = cols.get(i).trim();
        return v.isEmpty() ? null : v;
    }

    private static Double reqDouble(Map<String, Integer> idx, List<String> cols, String key) {
        String v = strVal(idx, cols, key);
        if (v == null) {
            return null;
        }
        try {
            return Double.parseDouble(v.replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String str(String s) {
        return s != null ? s : "";
    }

    private static String n(Double d) {
        return d != null ? Double.toString(d) : "";
    }

    private LocalDateTime parseDt(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.trim(), ISO_DT);
        } catch (Exception e) {
            return null;
        }
    }

    private static String emptyToDefault(String s, String dft) {
        return (s == null || s.isBlank()) ? dft : s.trim();
    }

    private static <T> PageResult<T> toPage(Page<T> p) {
        return new PageResult<>(p.getContent(), p.getTotalElements(), p.getTotalPages(), p.getNumber(), p.getSize());
    }

    private static String cellStr(Row row, Map<String, Integer> idx, String key) {
        Integer c = idx.get(key.toLowerCase(Locale.ROOT));
        if (c == null) {
            return null;
        }
        Cell cell = row.getCell(c);
        if (cell == null) {
            return null;
        }
        String v = XLS_FMT.formatCellValue(cell).trim();
        return v.isEmpty() ? null : v;
    }

    private static Double cellDouble(Row row, Map<String, Integer> idx, String key) {
        String v = cellStr(row, idx, key);
        if (v == null) {
            return null;
        }
        try {
            return Double.parseDouble(v.replace(',', '.'));
        } catch (Exception e) {
            return null;
        }
    }

    private static Integer cellInt(Row row, Map<String, Integer> idx, String key) {
        Double d = cellDouble(row, idx, key);
        return d != null ? (int) Math.round(d) : null;
    }
}
