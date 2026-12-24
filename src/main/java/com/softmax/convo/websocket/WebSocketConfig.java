package com.softmax.convo.websocket;

import com.softmax.convo.security.ConvoSecurityProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final ChatWebSocketHandler chatWebSocketHandler;
    private final ChatWebSocketHandshakeInterceptor handshakeInterceptor;
    private final ConvoSecurityProperties securityProperties;

    public WebSocketConfig(
            ChatWebSocketHandler chatWebSocketHandler,
            ChatWebSocketHandshakeInterceptor handshakeInterceptor,
            ConvoSecurityProperties securityProperties
    ) {
        this.chatWebSocketHandler = chatWebSocketHandler;
        this.handshakeInterceptor = handshakeInterceptor;
        this.securityProperties = securityProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] allowedOrigins = (securityProperties.isEnabled()
                && securityProperties.getAllowedOrigin() != null
                && !securityProperties.getAllowedOrigin().isBlank())
                ? new String[]{securityProperties.getAllowedOrigin().trim()}
                : new String[]{"*"};

        registry.addHandler(chatWebSocketHandler, "/ws/chat")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOrigins(allowedOrigins);
    }
}
