package com.pvsystem.dto;

import lombok.Data;

/**
 * 管理服务 REST：外部系统触发融合方案切换请求体（RX-FR2.2 API）。
 * <p>
 * 推荐仅传 {@code planId} + {@code smoothDurationSeconds}（1～120），系统自动按平滑生效执行；
 * 也可显式传 {@code switchMode}（0 立即 / 1 平滑）。
 */
@Data
public class FusionSwitchApiRequest {

    /** 目标融合方案 ID（必填） */
    private Long planId;

    /**
     * 切换模式：0 立即生效，1 平滑生效。可省略：若已传 {@code smoothDurationSeconds} 则按平滑处理。
     */
    private Integer switchMode;

    /**
     * 平滑过渡时长（秒）。外部系统常用参数：与 planId 一并传入即可自动平滑生效；
     * 省略且未指定 switchMode 时，回落为立即生效。
     */
    private Integer smoothDurationSeconds;
}
