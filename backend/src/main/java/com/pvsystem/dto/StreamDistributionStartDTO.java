package com.pvsystem.dto;

import lombok.Data;

/**
 * 启动视频流分发：须指定当前已在「视频融合拼接」中成功输出的一路全景（融合方案 ID）。
 */
@Data
public class StreamDistributionStartDTO {

    /**
     * 融合方案 ID，与视频融合拼接输出目录 fusion-plan-{id} 对应；须该方案下拼接进程正在运行。
     */
    private Long fusionPlanId;
}
