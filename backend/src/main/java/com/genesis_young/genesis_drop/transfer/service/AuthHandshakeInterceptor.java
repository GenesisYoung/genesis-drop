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
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;
import com.genesis_young.genesis_drop.user.service.DeviceService;

@Component
public class AuthHandshakeInterceptor implements HandshakeInterceptor {

    private final AuthenticationService authenticationService;
    private final DeviceService deviceService;

    public AuthHandshakeInterceptor(AuthenticationService authenticationService, DeviceService deviceService) {
        this.authenticationService = authenticationService;
        this.deviceService = deviceService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
            Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return false;
        }
        String token = servletRequest.getServletRequest().getParameter("token");
        String deviceId = servletRequest.getServletRequest().getParameter("deviceId");
        if (token == null || token.isBlank() || deviceId == null || deviceId.isBlank()) {
            return false;
        }
        try {
            User user = authenticationService.authenticate(token.trim());
            Device device = deviceService.requireOwnedDevice(deviceId.trim(), user.getId());
            attributes.put("userId", user.getId());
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
