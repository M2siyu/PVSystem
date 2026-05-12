package com.pvsystem.dto;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
public class BatchImportResult {
    private int totalRows;
    private int successCount;
    private int failureCount;

    @Builder.Default
    private List<BatchImportRowResult> failures = new ArrayList<>();
}
