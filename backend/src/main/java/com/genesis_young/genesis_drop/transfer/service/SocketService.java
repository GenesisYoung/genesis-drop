package com.genesis_young.genesis_drop.transfer.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.stereotype.Service;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

@Service
public class SocketService extends BinaryWebSocketHandler {
    public static final CopyOnWriteArrayList<WebSocketSession> sessions = new CopyOnWriteArrayList<>();
    public static final ConcurrentHashMap<String, String> deviceIdToSessionIdMap = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        super.afterConnectionEstablished(session);
        String deviceId = (String) session.getAttributes().get("deviceId");
        sessions.add(session);
        deviceIdToSessionIdMap.put(deviceId, session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        super.afterConnectionClosed(session, status);
        sessions.remove(session);
        deviceIdToSessionIdMap.remove(session.getAttributes().get("deviceId"));
    }

}
