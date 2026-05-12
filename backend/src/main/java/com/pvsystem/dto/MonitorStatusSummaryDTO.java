package com.pvsystem.dto;

import lombok.Data;

@Data
public class MonitorStatusSummaryDTO {

    private int total;

    private int online;

    private int degrade;

    private int offline;

    private int openAlarmCount;
}
