package com.pvsystem.config;

import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.repository.AlarmEventRepository;
import com.pvsystem.service.AnnotationAlarmService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 插入一条「融合摄像机故障降级」演示告警，便于管理员在「设备标注与告警」页核对展示位置。
 * 通过 {@link AnnotationAlarmService#receiveExternalAlarm} 入库，与真实告警一致（含管理员 WebSocket 推送）。
 */
@Component
@Order(1000)
public class FusionDegradationDemoAlarmSeed implements ApplicationRunner {

    /** 用于幂等：库中已存在则不再插入 */
    public static final String DEMO_REMARK = "pv-demo-fusion-degradation-alarm";

    private final PvDemoProperties pvDemoProperties;
    private final AlarmEventRepository alarmEventRepository;
    private final AnnotationAlarmService annotationAlarmService;

    public FusionDegradationDemoAlarmSeed(PvDemoProperties pvDemoProperties,
                                         AlarmEventRepository alarmEventRepository,
                                         AnnotationAlarmService annotationAlarmService) {
        this.pvDemoProperties = pvDemoProperties;
        this.alarmEventRepository = alarmEventRepository;
        this.annotationAlarmService = annotationAlarmService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!pvDemoProperties.isFusionDegradationDemoAlarmSeed()) {
            return;
        }
        if (alarmEventRepository.existsByRemark(DEMO_REMARK)) {
            return;
        }
        AlarmEvent alarm = new AlarmEvent();
        alarm.setAlarmType("融合摄像机故障降级");
        alarm.setAlarmLevel("WARN");
        alarm.setAlarmSource("视频融合拼接");
        alarm.setAssociatedDeviceId("0");
        alarm.setAlarmTime(LocalDateTime.now());
        alarm.setStatus("未确认");
        alarm.setRemark(DEMO_REMARK);
        alarm.setNormX(0.72);
        alarm.setNormY(0.18);
        alarm.setSpaceLabel("演示叠加位");
        alarm.setAlarmContent(String.format(Locale.SIMPLIFIED_CHINESE,
                "【演示假数据】融合方案「演示方案」(方案ID=0) 中摄像机「演示摄像机」(设备ID=0) 无法正常实时监控，已从本次融合输出中剔除；"
                        + "系统将使用方案内其余正常摄像机继续拼接。原因：联调占位。"
                        + " 管理员请在侧栏「设备标注与告警」中打开「告警事件」查看列表，或在「全景画面」查看画面右上角附近的告警角标。"));
        annotationAlarmService.receiveExternalAlarm(alarm);
    }
}
