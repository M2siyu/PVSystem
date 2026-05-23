package com.pvsystem.dto;

import lombok.Data;

/**
 * 融合方案切换外部 REST 对接说明（管理员界面展示，不含令牌明文）。
 */
@Data
public class FusionSwitchExternalIntegrationDTO {

    /** 管理服务是否已配置令牌 */
    private boolean apiEnabled;

    /** 后端对外 Base URL（来自 pv.video.public-base-url） */
    private String apiBaseUrl;

    /** 外部调用完整 URL 路径（不含主机），如 /api/v1/mgmt/fusion/plan/switch */
    private String switchEndpointPath;

    /** 鉴权请求头名称 */
    private String tokenHeaderName;

    /** 可选：调用方标识请求头 */
    private String callerIdHeaderName;

    /** 请求体 JSON 示例说明 */
    private String requestBodyExample;

    /** 配置项说明 */
    private String tokenConfigHint;
}
