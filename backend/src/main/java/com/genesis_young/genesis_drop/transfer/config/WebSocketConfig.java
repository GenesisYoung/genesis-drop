package com.genesis_young.genesis_drop.transfer.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.genesis_young.genesis_drop.config.WebAuthnProperties;
import com.genesis_young.genesis_drop.transfer.service.AuthHandshakeInterceptor;
import com.genesis_young.genesis_drop.transfer.service.SocketService;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final SocketService socketService;
    private final AuthHandshakeInterceptor authHandshakeInterceptor;

    private final WebAuthnProperties webAuthnProperties;

    public WebSocketConfig(SocketService socketService, AuthHandshakeInterceptor authHandshakeInterceptor,
            WebAuthnProperties webAuthnProperties) {
        this.socketService = socketService;
        this.authHandshakeInterceptor = authHandshakeInterceptor;
        this.webAuthnProperties = webAuthnProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(socketService, "/ws")
                .addInterceptors(authHandshakeInterceptor)
                // Same allow-list as WebAuthn/CORS instead of "*".
                .setAllowedOrigins(webAuthnProperties.originSet().toArray(String[]::new));
    }
}
