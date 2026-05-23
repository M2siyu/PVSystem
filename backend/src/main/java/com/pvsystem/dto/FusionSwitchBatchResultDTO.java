package com.pvsystem.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量融合方案生效 / 失效结果。
 */
@Data
public class FusionSwitchBatchResultDTO {

    private boolean success;

    private String message;

    private int appliedCount;

    private int skippedCount;

    private int failedCount;

    private List<String> appliedPlanNames = new ArrayList<>();

    private List<String> skippedPlanNames = new ArrayList<>();

    private List<String> failedDetails = new ArrayList<>();
}
