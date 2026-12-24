package com.softmax.convo.websocket;

import com.softmax.convo.security.AppClientAuthFilter;
import com.softmax.convo.security.ConvoSecurityProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;
import java.util.regex.Pattern;

@Component
public class ChatWebSocketHandshakeInterceptor implements HandshakeInterceptor {

    private static final Pattern USER_ID_QUERY = Pattern.compile("^userId=[1-9]\\d{0,18}$");

    private final ConvoSecurityProperties securityProperties;

    public ChatWebSocketHandshakeInterceptor(ConvoSecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
    }

    @Override
    public boolean beforeHandshake(
            @NonNull ServerHttpRequest request,
            @NonNull ServerHttpResponse response,
            @NonNull WebSocketHandler wsHandler,
            @NonNull Map<String, Object> attributes
    ) {
        if (securityProperties.isEnabled()) {
            String origin = request.getHeaders().getFirst(AppClientAuthFilter.HEADER_ORIGIN);
            String appKey = request.getHeaders().getFirst(AppClientAuthFilter.HEADER_APP_KEY);
            if (!securityProperties.isValidClient(origin, appKey)) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
        }

        String query = request.getURI().getQuery();
        if (query == null || !USER_ID_QUERY.matcher(query).matches()) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }

        return true;
    }

    @Override
    public void afterHandshake(
            @NonNull ServerHttpRequest request,
            @NonNull ServerHttpResponse response,
            @NonNull WebSocketHandler wsHandler,
            Exception exception
    ) {
        // No-op
    }
}
