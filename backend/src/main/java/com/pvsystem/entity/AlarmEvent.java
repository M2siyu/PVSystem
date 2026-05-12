package com.pvsystem.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.Transient;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 外部告警事件（RF-IFA3 WebSocket / REST）。
 */
@Data
@Entity
@Table(name = "alarm_event")
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AlarmEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 128)
    private String alarmType;

    @Column(length = 64)
    private String alarmLevel;

    /** 局部视场智能识别 / 消防 / 空调节能控制 等 */
    @Column(length = 128)
    private String alarmSource;

    private Double positionX;

    private Double positionY;

    /** 归一化空间位置，用于全景叠加（优先） */
    private Double normX;

    private Double normY;

    @Column(length = 256)
    private String spaceLabel;

    @Column(length = 128)
    private String associatedDeviceId;

    @Column(length = 4000)
    private String alarmContent;

    @Column(length = 32)
    private String status;

    private LocalDateTime alarmTime;

    private LocalDateTime confirmTime;

    @Column(length = 128)
    private String confirmUser;

    @Column(length = 2000)
    private String handleResult;

    private LocalDateTime createTime;

    @Column(length = 1024)
    private String remark;

    /** 推送方可选：图标键名 */
    @Column(length = 64)
    private String iconHint;

    /** 推送方可选：自定义展示色 */
    @Column(length = 32)
    private String displayColor;

    /** 不持久化：广播给前端时的样式扩展（告警级别联动样式） */
    @Transient
    private Map<String, Object> displayStyle;
}
