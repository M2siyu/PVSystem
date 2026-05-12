package com.pvsystem.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 管理服务 REST（外部业务系统触发融合方案切换等）访问凭据。
 * 请求头：X-PV-Mgmt-Token，值与本配置一致视为已授权。
 */
@Data
@ConfigurationProperties(prefix = "pv.management")
public class PvManagementProperties {

    /**
     * 管理服务令牌；未配置或为空则拒绝管理服务切换接口（Demo 默认提供占位值，可通过环境变量覆盖）。
     */
    private String apiToken = "";
}
