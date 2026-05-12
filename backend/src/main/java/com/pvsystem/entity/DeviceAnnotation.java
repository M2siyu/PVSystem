package com.pvsystem.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * 全景画面设备标注（RX-FR3.2）。
 */
@Data
@Entity
@Table(name = "device_annotation")
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceAnnotation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 256)
    private String annotationName;

    @Column(length = 64)
    private String annotationType;

    /** 兼容早期 Demo：像素坐标（相对标注画布逻辑分辨率） */
    private Double positionX;

    private Double positionY;

    /** 归一化坐标 0~1，用于随视频容器缩放叠加 */
    private Double normX;

    private Double normY;

    @Column(length = 128)
    private String associatedDeviceId;

    @Column(length = 128)
    private String associatedSensorType;

    /** 设备型号、安装位置等静态说明（可与 staticInfoJson 二选一或并存） */
    @Column(length = 512)
    private String deviceModel;

    @Column(length = 512)
    private String installLocation;

    /** JSON：扩展静态属性 */
    @Column(length = 4000)
    private String staticInfoJson;

    /** 动态数据源标识（外部订阅键 / Demo 模拟键） */
    @Column(length = 256)
    private String dataSource;

    /** JSON：最近一次动态快照（演示用） */
    @Column(length = 4000)
    private String dynamicDataJson;

    @Column(length = 512)
    private String displayStyle;

    private Integer isVisible;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @Column(length = 1024)
    private String remark;
}
