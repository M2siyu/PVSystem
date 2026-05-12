package com.pvsystem.service;

import com.pvsystem.entity.FusionPlan;

/**
 * 融合区域 Mask 图（PNG 灰度）生成。
 */
public interface MaskImageService {

    byte[] generateGrayscaleMaskPng(FusionPlan plan);
}
