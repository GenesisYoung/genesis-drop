package com.genesis_young.genesis_drop.transfer.service;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.service.DeviceService;

/**
 * Accepts the WebSocket upgrade only with a valid one-time ticket
 * ({@link WsTicketService}); the ticket already proves user and device. A bare
 * {@code deviceId} or {@code token} query parameter is no longer accepted.
 */
@Component
public class AuthHandshakeInterceptor implements HandshakeInterceptor {

    private final WsTicketService ticketService;
    private final DeviceService deviceService;

    public AuthHandshakeInterceptor(WsTicketService ticketService, DeviceService deviceService) {
        this.ticketService = ticketService;
        this.deviceService = deviceService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
            Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return false;
        }
        String ticket = servletRequest.getServletRequest().getParameter("ticket");
        var claimed = ticketService.consume(ticket);
        if (claimed.isEmpty()) {
            return false;
        }
        try {
            Device device = deviceService.requireOwnedDevice(claimed.get().deviceId(), claimed.get().userId());
            attributes.put("userId", device.getUserId());
            attributes.put("deviceId", device.getId());
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
            @Nullable Exception exception) {
    }
}
