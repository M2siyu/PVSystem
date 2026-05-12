package com.pvsystem.service;

import com.pvsystem.dto.PageResult;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.entity.AnnotationAlarmOperationLog;
import com.pvsystem.entity.DeviceAnnotation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 设备标注与外部告警集成（RX-FR3.2 / RF-IFA3）。
 */
public interface AnnotationAlarmService {

    List<DeviceAnnotation> getAnnotationList();

    DeviceAnnotation getAnnotationById(Long id);

    boolean addAnnotation(DeviceAnnotation annotation, String operatorUsername);

    boolean updateAnnotation(DeviceAnnotation annotation, String operatorUsername);

    boolean deleteAnnotation(Long id, String operatorUsername);

    boolean batchImportAnnotations(List<DeviceAnnotation> annotations, String operatorUsername);

    int batchDeleteAnnotations(List<Long> ids, String operatorUsername);

    Map<String, Object> refreshAnnotationDynamicDemo(Long annotationId);

    boolean receiveExternalAlarm(AlarmEvent alarm);

    /**
     * @param adminViewer 为 true 时包含「融合摄像机故障降级」等仅管理员可见的告警
     */
    List<AlarmEvent> getActiveAlarms(boolean adminViewer);

    PageResult<AlarmEvent> pageAlarms(int page, int size, String status, String alarmType,
                                      String alarmSource, String keyword,
                                      LocalDateTime timeFrom, LocalDateTime timeTo,
                                      boolean adminViewer);

    boolean confirmAlarm(Long alarmId, String user, String handleResult);

    void pushAlarmToWebSocket(AlarmEvent alarm);

    byte[] exportAnnotationsCsv();

    int importAnnotationsCsv(byte[] fileBytes, String operatorUsername);

    byte[] exportAnnotationsExcel();

    int importAnnotationsExcel(byte[] fileBytes, String operatorUsername);

    PageResult<AnnotationAlarmOperationLog> pageLogs(int page, int size, String logCategory,
                                                     String actionType, String operatorName,
                                                     String keyword, LocalDateTime timeFrom,
                                                     LocalDateTime timeTo);

    AnnotationAlarmOperationLog createOperationLog(AnnotationAlarmOperationLog row);

    AnnotationAlarmOperationLog updateOperationLog(AnnotationAlarmOperationLog row);

    boolean deleteOperationLog(Long id);

    byte[] exportOperationLogsCsv(String logCategory, String actionType, String operatorName,
                                  String keyword, LocalDateTime timeFrom, LocalDateTime timeTo);

    int importOperationLogsCsv(byte[] fileBytes, String operatorUsername);
}
