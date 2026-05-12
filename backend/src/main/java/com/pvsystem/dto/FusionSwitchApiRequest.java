package com.pvsystem.dto;

import lombok.Data;

/**
 * 管理服务 REST：外部系统触发融合方案切换请求体（RX-FR2.2 API）。
 */
@Data
public class FusionSwitchApiRequest {

    /** 目标融合方案 ID */
    private Long planId;

    /**
     * 切换模式：0 立即切换，1 平滑切换（与前端、内部接口约定一致）。
     */
    private Integer switchMode;

    /**
     * 平滑切换过渡时长（秒），可选；省略时使用方案配置中的 {@code switchDuration}，再回落默认 3 秒。
     */
    private Integer smoothDurationSeconds;
}
