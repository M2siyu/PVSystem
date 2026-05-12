package com.pvsystem.config.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.entity.AlarmEvent;
import com.pvsystem.security.JwtTokenProvider;
import com.pvsystem.service.AnnotationAlarmService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * RF-IFA3：外部系统经 {@code ws://[主机]/ws/external-alarm} 推送告警。
 * 连接可在查询串附带 {@code token}（与登录 JWT 一致），用于判定角色；「融合摄像机故障降级」「融合拼接运行故障」仅向管理员会话推送。
 */
@Component
public class ExternalAlarmWebSocketHandler extends TextWebSocketHandler {

    static final String SESSION_ATTR_ROLE = "wsClientRole";

    private final ObjectMapper objectMapper;
    private final AnnotationAlarmService annotationAlarmService;
    private final JwtTokenProvider jwtTokenProvider;

    private final CopyOnWriteArraySet<WebSocketSession> sessions = new CopyOnWriteArraySet<>();

    public ExternalAlarmWebSocketHandler(ObjectMapper objectMapper,
                                         @Lazy AnnotationAlarmService annotationAlarmService,
                                         JwtTokenProvider jwtTokenProvider) {
        this.objectMapper = objectMapper;
        this.annotationAlarmService = annotationAlarmService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String role = resolveRoleFromSession(session);
        session.getAttributes().put(SESSION_ATTR_ROLE, role);
        sessions.add(session);
    }

    private String resolveRoleFromSession(WebSocketSession session) {
        try {
            URI uri = session.getUri();
            if (uri == null || uri.getRawQuery() == null || uri.getRawQuery().isEmpty()) {
                return "user";
            }
            for (String part : uri.getRawQuery().split("&")) {
                int eq = part.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = part.substring(0, eq);
                if (!"token".equals(key)) {
                    continue;
                }
                String raw = part.substring(eq + 1);
                String token = java.net.URLDecoder.decode(raw, StandardCharsets.UTF_8);
                String jwtRole = jwtTokenProvider.getRole("Bearer " + token);
                return jwtRole != null ? jwtRole : "user";
            }
        } catch (Exception ignored) {
            /* 解析失败按非管理员处理 */
        }
        return "user";
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String payload = message.getPayload();
        if (payload == null || payload.isBlank()) {
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(payload);
            AlarmEvent alarm;
            if (root.hasNonNull("alarm")) {
                alarm = objectMapper.treeToValue(root.get("alarm"), AlarmEvent.class);
            } else {
                alarm = objectMapper.readValue(payload, AlarmEvent.class);
            }
            annotationAlarmService.receiveExternalAlarm(alarm);
        } catch (Exception e) {
            session.sendMessage(new TextMessage("{\"ok\":false,\"error\":\"invalid_alarm_json\"}"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }

    /** 服务端向已连接客户端广播告警（如画中画叠加端） */
    public void broadcast(String jsonMessage) {
        TextMessage tm = new TextMessage(jsonMessage);
        for (WebSocketSession s : sessions) {
            if (s.isOpen()) {
                try {
                    s.sendMessage(tm);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** 仅向握手时已携带有效 JWT 且角色为 admin 的会话推送（融合自动降级等） */
    public void broadcastToAdmins(String jsonMessage) {
        TextMessage tm = new TextMessage(jsonMessage);
        for (WebSocketSession s : sessions) {
            if (!s.isOpen()) {
                continue;
            }
            Object r = s.getAttributes().get(SESSION_ATTR_ROLE);
            if (!"admin".equals(r)) {
                continue;
            }
            try {
                s.sendMessage(tm);
            } catch (IOException ignored) {
            }
        }
    }
}
