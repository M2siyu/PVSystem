package com.pvsystem.service;

import com.pvsystem.dto.CalibrationValidationResult;

/**
 * 标定参数文件格式与数值范围校验（径向 k1–k3、切向 p1–p2、内参矩阵）
 */
public interface CalibrationParameterValidationService {

    /**
     * @param rawContent   文件 UTF-8 文本
     * @param originalName 原始文件名（扩展名提示）
     */
    CalibrationValidationResult validate(String rawContent, String originalName);
}
