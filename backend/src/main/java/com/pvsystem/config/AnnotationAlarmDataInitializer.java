package com.pvsystem.config;

import com.pvsystem.entity.DeviceAnnotation;
import com.pvsystem.repository.DeviceAnnotationRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Demo 种子数据：首次启动写入示例标注（H2 持久化后可编辑）。
 */
@Component
@Order(40)
public class AnnotationAlarmDataInitializer implements ApplicationRunner {

    private final DeviceAnnotationRepository deviceAnnotationRepository;

    public AnnotationAlarmDataInitializer(DeviceAnnotationRepository deviceAnnotationRepository) {
        this.deviceAnnotationRepository = deviceAnnotationRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (deviceAnnotationRepository.count() > 0) {
            return;
        }
        DeviceAnnotation a1 = new DeviceAnnotation();
        a1.setAnnotationName("空调机组-01");
        a1.setAnnotationType("设备");
        a1.setPositionX(120d);
        a1.setPositionY(180d);
        a1.setNormX(0.15);
        a1.setNormY(0.45);
        a1.setAssociatedDeviceId("HVAC-01");
        a1.setAssociatedSensorType("温度传感器");
        a1.setDeviceModel("风机盘管 FP-51");
        a1.setInstallLocation("东区走廊吊顶");
        a1.setDataSource("sensor.demo.hvac01");
        a1.setIsVisible(1);
        a1.setCreateTime(LocalDateTime.now());
        a1.setUpdateTime(LocalDateTime.now());

        DeviceAnnotation a2 = new DeviceAnnotation();
        a2.setAnnotationName("消防栓-A1");
        a2.setAnnotationType("消防设施");
        a2.setPositionX(520d);
        a2.setPositionY(140d);
        a2.setNormX(0.65);
        a2.setNormY(0.35);
        a2.setAssociatedDeviceId("FIRE-A1");
        a2.setAssociatedSensorType("烟感");
        a2.setDeviceModel("室内消火栓 SN65");
        a2.setInstallLocation("主通道南侧");
        a2.setDataSource("sensor.demo.fireA1");
        a2.setIsVisible(1);
        a2.setCreateTime(LocalDateTime.now());
        a2.setUpdateTime(LocalDateTime.now());

        deviceAnnotationRepository.save(a1);
        deviceAnnotationRepository.save(a2);
    }
}
