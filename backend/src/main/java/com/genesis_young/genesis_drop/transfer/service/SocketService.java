package com.genesis_young.genesis_drop.transfer.service;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.genesis_young.genesis_drop.transfer.dto.WsMessage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

@Service
@Slf4j
@RequiredArgsConstructor
public class SocketService extends BinaryWebSocketHandler {
    private final ObjectMapper objectMapper;
    public static final ConcurrentHashMap<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    public static final ConcurrentHashMap<String, String> deviceIdToSessionIdMap = new ConcurrentHashMap<>();
    private static final int SEND_TIME_LIMIT = 10 * 1000;
    private static final int BUFFER_SIZE_LIMIT = 512 * 1024;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        super.afterConnectionEstablished(session);
        String deviceId = (String) session.getAttributes().get("deviceId");
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT, BUFFER_SIZE_LIMIT);
        sessions.put(session.getId(), safeSession);
        deviceIdToSessionIdMap.put(deviceId, session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        super.afterConnectionClosed(session, status);
        sessions.remove(session.getAttributes().get("deviceId"));
        deviceIdToSessionIdMap.remove(session.getAttributes().get("deviceId"));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            WsMessage wsMessage = objectMapper.readValue(message.getPayload(), WsMessage.class);
            log.info("Received message from device {}: {}", session.getAttributes().get("deviceId"), wsMessage);
        } catch (Exception e) {
            log.error("Failed to parse message from device {}: {}", session.getAttributes().get("deviceId"),
                    message.getPayload(), e);
        }
    }

    public boolean sendToUser(String userId, WsMessage message) {
        WebSocketSession session = sessions.get(userId);

        if (session != null && session.isOpen()) {
            try {
                String json = objectMapper.writeValueAsString(message);
                session.sendMessage(new TextMessage(json));
                return true;
            } catch (IOException e) {
                log.error("向用户 {} 发送消息失败", userId, e);
            }
        }
        return false;
    }

    /** 广播消息给所有在线用户 */
    public void broadcast(WsMessage message) {
        sessions.keySet().forEach(userId -> sendToUser(userId, message));
    }

}
