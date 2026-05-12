package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.LoginRequest;
import com.pvsystem.security.JwtTokenProvider;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 登录与访问令牌（文档 HTTPS REST 对接前的 HTTP 开发形态；令牌用于坐标查询等接口）。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final JwtTokenProvider jwtTokenProvider;

    public AuthController(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, String>> login(@RequestBody LoginRequest body) {
        if (body == null || body.getUsername() == null || body.getPassword() == null) {
            return ApiResponse.error(400, "用户名或密码不能为空");
        }
        if ("admin".equals(body.getUsername()) && "admin123".equals(body.getPassword())) {
            String token = jwtTokenProvider.createToken(body.getUsername(), "admin");
            Map<String, String> data = new HashMap<>();
            data.put("token", token);
            data.put("tokenType", "Bearer");
            data.put("username", body.getUsername());
            data.put("role", "admin");
            return ApiResponse.success(data);
        }
        if ("user".equals(body.getUsername()) && "user123".equals(body.getPassword())) {
            String token = jwtTokenProvider.createToken(body.getUsername(), "user");
            Map<String, String> data = new HashMap<>();
            data.put("token", token);
            data.put("tokenType", "Bearer");
            data.put("username", body.getUsername());
            data.put("role", "user");
            return ApiResponse.success(data);
        }
        return ApiResponse.error(401, "用户名或密码错误");
    }
}
