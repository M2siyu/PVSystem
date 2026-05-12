package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class BatchImportRowResult {
    /** Excel/CSV 中的数据行号（含表头则为第几行，从 1 起） */
    private int rowNumber;
    private String deviceName;
    private String reason;
}
