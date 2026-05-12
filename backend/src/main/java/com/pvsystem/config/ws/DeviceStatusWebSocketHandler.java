package com.pvsystem.config.ws;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * RF-IFA5：{@code ws://[主机]/ws/device-status}
 */
@Component
public class DeviceStatusWebSocketHandler extends TextWebSocketHandler {

    private final CopyOnWriteArraySet<WebSocketSession> sessions = new CopyOnWriteArraySet<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // 订阅方可发送 ping；此处不做业务解析
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }

    public void broadcast(String message) {
        TextMessage tm = new TextMessage(message);
        for (WebSocketSession s : sessions) {
            if (s.isOpen()) {
                try {
                    s.sendMessage(tm);
                } catch (IOException e) {
                    // ignore single session failure
                }
            }
        }
    }

    public int getActiveConnections() {
        return (int) sessions.stream().filter(WebSocketSession::isOpen).count();
    }
}
