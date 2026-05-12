package com.pvsystem.util;

import com.pvsystem.security.JwtTokenProvider;

/**
 * Token 脱敏（日志审计用）。
 */
public final class TokenMaskUtil {

    private TokenMaskUtil() {
    }

    public static String maskAuthorizationHeader(String authorizationHeader) {
        String raw = JwtTokenProvider.stripBearer(authorizationHeader);
        if (raw == null || raw.isEmpty()) {
            return "(empty)";
        }
        if (raw.length() <= 8) {
            return "***";
        }
        return raw.substring(0, 4) + "****" + raw.substring(raw.length() - 4);
    }
}
