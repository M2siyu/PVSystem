package com.pvsystem.service;

import com.pvsystem.dto.CoordinateMappingDTO;
import com.pvsystem.dto.WorldCoordinateDTO;
import com.pvsystem.entity.FusionPlan;

/**
 * 融合点坐标查询服务接口
 * 对应RX-FR2.4 融合点坐标查询
 */
public interface CoordinateQueryService {

    /**
     * 构建坐标映射数据（调用方已校验：Token、方案存在且为当前激活方案）。
     */
    CoordinateMappingDTO buildCoordinateMapping(FusionPlan activePlan);

    /**
     * 像素 → 世界坐标（毫米）；与 {@link #buildCoordinateMapping} 中 DEMO 映射规则一致。
     */
    WorldCoordinateDTO queryWorldFromPixel(FusionPlan activePlan, double pixelX, double pixelY);

    /**
     * Mask 图完整访问 URL；方案不存在返回 null
     */
    String getPublicMaskImageUrl(Long configId);
}
