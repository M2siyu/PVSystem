package com.pvsystem.security;

import com.pvsystem.config.JwtConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * JWT 签发与校验（融合点坐标查询等接口鉴权，RX-FR2.4）。
 */
@Component
public class JwtTokenProvider {

    private final JwtConfig jwtConfig;

    public JwtTokenProvider(JwtConfig jwtConfig) {
        this.jwtConfig = jwtConfig;
    }

    public String createToken(String username, String role) {
        long exp = jwtConfig.getExpiration() != null ? jwtConfig.getExpiration() : 86400000L;
        Date now = new Date();
        return Jwts.builder()
                .setSubject(username)
                .claim("role", role != null ? role : "user")
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + exp))
                .signWith(SignatureAlgorithm.HS256, jwtConfig.getSecret())
                .compact();
    }

    public boolean validateToken(String authorizationHeader) {
        String token = stripBearer(authorizationHeader);
        if (token == null || token.isEmpty()) {
            return false;
        }
        try {
            Claims claims = Jwts.parser().setSigningKey(jwtConfig.getSecret()).parseClaimsJws(token).getBody();
            return claims.getExpiration() != null && claims.getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 从 Bearer Token 解析角色（无效则返回 null）。
     */
    public String getRole(String authorizationHeader) {
        String token = stripBearer(authorizationHeader);
        if (token == null || token.isEmpty()) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().setSigningKey(jwtConfig.getSecret()).parseClaimsJws(token).getBody();
            if (claims.getExpiration() == null || !claims.getExpiration().after(new Date())) {
                return null;
            }
            Object r = claims.get("role");
            return r != null ? r.toString() : "user";
        } catch (Exception e) {
            return null;
        }
    }

    public static String stripBearer(String authorizationHeader) {
        if (authorizationHeader == null) {
            return null;
        }
        String t = authorizationHeader.trim();
        if (t.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return t.substring(7).trim();
        }
        return t.isEmpty() ? null : t;
    }

    /**
     * 从 Bearer Token 解析用户名（无效则返回 null）。
     */
    public String getUsername(String authorizationHeader) {
        String token = stripBearer(authorizationHeader);
        if (token == null || token.isEmpty()) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().setSigningKey(jwtConfig.getSecret()).parseClaimsJws(token).getBody();
            if (claims.getExpiration() == null || !claims.getExpiration().after(new Date())) {
                return null;
            }
            return claims.getSubject();
        } catch (Exception e) {
            return null;
        }
    }
}
