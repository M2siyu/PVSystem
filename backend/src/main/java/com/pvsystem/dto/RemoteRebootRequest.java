package com.pvsystem.dto;

import lombok.Data;

/**
 * 远程重启须校验管理员密码（与登录口令一致，Demo 环境）
 */
@Data
public class RemoteRebootRequest {

    private String confirmPassword;
}
