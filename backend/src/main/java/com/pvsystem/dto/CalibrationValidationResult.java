package com.pvsystem.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CalibrationValidationResult {

    private boolean valid;

    private String message;

    /** 规范化后的参数 JSON，用于持久化与下游模块读取 */
    private String normalizedParamsJson;
}
