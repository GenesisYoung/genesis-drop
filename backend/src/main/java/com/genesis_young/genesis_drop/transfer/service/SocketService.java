package com.genesis_young.genesis_drop.transfer.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.transfer.dto.TransferResponse;
import com.genesis_young.genesis_drop.transfer.dto.WsMessage;
import com.genesis_young.genesis_drop.user.event.DeviceRevokedEvent;
import com.genesis_young.genesis_drop.user.service.DeviceService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

@Service
@Slf4j
@RequiredArgsConstructor
public class SocketService extends AbstractWebSocketHandler {
    private final ObjectMapper objectMapper;
    private final DeviceService deviceService;
    private final TransferDeliveryNotifier transferDeliveryNotifier;

    /** deviceId -> concurrent-safe session */
    public static final ConcurrentHashMap<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    private static final int SEND_TIME_LIMIT = 10 * 1000;
    private static final int BUFFER_SIZE_LIMIT = 512 * 1024;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String deviceId = (String) session.getAttributes().get("deviceId");
        Long userId = (Long) session.getAttributes().get("userId");
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT, BUFFER_SIZE_LIMIT);
        sessions.put(deviceId, safeSession);
        deviceService.setOnline(deviceId, true);
        log.info("Device {} online (user {})", deviceId, userId);
        broadcastPresence(userId, deviceId, true);
        transferDeliveryNotifier.notifyPendingTransfers(deviceId);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String deviceId = (String) session.getAttributes().get("deviceId");
        Long userId = (Long) session.getAttributes().get("userId");
        if (deviceId == null) {
            return;
        }
        WebSocketSession current = sessions.get(deviceId);
        // Ignore stale closes when a newer socket already replaced this device session.
        if (current != null && !sameUnderlyingSession(current, session)) {
            return;
        }
        sessions.remove(deviceId, current);
        deviceService.setOnline(deviceId, false);
        log.info("Device {} offline", deviceId);
        if (userId != null) {
            broadcastPresence(userId, deviceId, false);
        }
    }

    private static boolean sameUnderlyingSession(WebSocketSession registered, WebSocketSession closed) {
        if (registered.getId().equals(closed.getId())) {
            return true;
        }
        if (registered instanceof ConcurrentWebSocketSessionDecorator decorator) {
            return decorator.getDelegate().getId().equals(closed.getId());
        }
        return false;
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            WsMessage wsMessage = objectMapper.readValue(message.getPayload(), WsMessage.class);
            if ("PING".equalsIgnoreCase(wsMessage.getType())) {
                sendToDevice((String) session.getAttributes().get("deviceId"), WsMessage.of("PONG", Map.of()));
            } else {
                log.debug("Received {} from device {}", wsMessage.getType(), session.getAttributes().get("deviceId"));
            }
        } catch (Exception e) {
            log.error("Failed to parse message from device {}: {}", session.getAttributes().get("deviceId"),
                    message.getPayload(), e);
        }
    }

    /** Close the live socket of a device that was just revoked. */
    @EventListener
    public void onDeviceRevoked(DeviceRevokedEvent event) {
        WebSocketSession session = sessions.remove(event.deviceId());
        if (session != null) {
            try {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("Device revoked"));
            } catch (IOException e) {
                log.debug("Closing socket of revoked device {} failed", event.deviceId(), e);
            }
        }
    }

    public boolean isOnline(String deviceId) {
        WebSocketSession session = sessions.get(deviceId);
        return session != null && session.isOpen();
    }

    public boolean sendToDevice(String deviceId, WsMessage message) {
        WebSocketSession session = sessions.get(deviceId);
        if (session != null && session.isOpen()) {
            try {
                String json = objectMapper.writeValueAsString(message);
                session.sendMessage(new TextMessage(json));
                return true;
            } catch (IOException e) {
                log.error("Failed to send message to device {}", deviceId, e);
            }
        }
        return false;
    }

    public boolean sendBinaryToDevice(String deviceId, byte[] payload) {
        WebSocketSession session = sessions.get(deviceId);
        if (session != null && session.isOpen()) {
            try {
                session.sendMessage(new BinaryMessage(ByteBuffer.wrap(payload)));
                return true;
            } catch (IOException e) {
                log.error("Failed to send binary to device {}", deviceId, e);
            }
        }
        return false;
    }

    public void sendPendingTransfers(String deviceId, List<IncommingTransfer> pending) {
        List<TransferResponse> payload = pending.stream().map(TransferResponse::pending).toList();
        sendToDevice(deviceId, WsMessage.of("PENDING_TRANSFERS", payload));
    }

    private void broadcastPresence(Long userId, String deviceId, boolean online) {
        WsMessage message = WsMessage.of("DEVICE_PRESENCE", Map.of(
                "deviceId", deviceId,
                "online", online));
        sessions.forEach((id, session) -> {
            Object sessionUserId = session.getAttributes().get("userId");
            if (userId.equals(sessionUserId) && !id.equals(deviceId)) {
                sendToDevice(id, message);
            }
        });
    }
}
