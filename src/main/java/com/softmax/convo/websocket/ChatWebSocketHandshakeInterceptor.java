package com.softmax.convo.websocket;

import com.softmax.convo.security.AppClientAuthFilter;
import com.softmax.convo.security.ConvoSecurityProperties;
import com.softmax.convo.service.WsTicketService;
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

    // Allows normal app: userId=123 OR userId=123&mode=fg OR userId=123&mode=bg
    private static final Pattern VALID_QUERY =
            Pattern.compile("^userId=[1-9]\\d{0,18}(&mode=(fg|bg))?$");

    // Allows website/API WS session: wsTicket=wst_<hex>
    private static final Pattern VALID_TICKET_QUERY =
            Pattern.compile("^wsTicket=wst_[0-9a-f]{16,64}$");

    private final ConvoSecurityProperties securityProperties;
    private final WsTicketService wsTicketService;

    public ChatWebSocketHandshakeInterceptor(
            ConvoSecurityProperties securityProperties,
            WsTicketService wsTicketService
    ) {
        this.securityProperties = securityProperties;
        this.wsTicketService = wsTicketService;
    }

    @Override
    public boolean beforeHandshake(
            @NonNull ServerHttpRequest request,
            @NonNull ServerHttpResponse response,
            @NonNull WebSocketHandler wsHandler,
            @NonNull Map<String, Object> attributes
    ) {
        String query = request.getURI().getQuery();

        // Mode 1: Website / External Platform WebSocket via short-lived wsTicket (guest OR Convo ID user)
        if (query != null && VALID_TICKET_QUERY.matcher(query).matches()) {
            String token = query.substring("wsTicket=".length());
            WsTicketService.WsTicket ticket = wsTicketService.validateTicket(token);
            if (ticket == null) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            attributes.put("sessionMode", "fg");
            attributes.put("verifiedUserId", ticket.virtualUserId());
            attributes.put("isGuest", ticket.isGuest());
            attributes.put("displayName", ticket.displayName());
            if (ticket.convoUsername() != null) attributes.put("convoUsername", ticket.convoUsername());
            if (ticket.workspaceId() != null) attributes.put("boundWorkspaceId", ticket.workspaceId());
            if (ticket.guestSessionId() != null) attributes.put("guestSessionId", ticket.guestSessionId());
            return true;
        }

        // Mode 2: Official Convo Mobile App WebSocket (requires Origin + X-Convo-App-Key)
        if (securityProperties.isEnabled()) {
            String origin = request.getHeaders().getFirst(AppClientAuthFilter.HEADER_ORIGIN);
            String appKey = request.getHeaders().getFirst(AppClientAuthFilter.HEADER_APP_KEY);
            if (!securityProperties.isValidClient(origin, appKey)) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
        }

        if (query == null || !VALID_QUERY.matcher(query).matches()) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }

        // Support session mode via header (works behind strict Nginx query regex)
        // or optional query param (&mode=fg|bg).
        String mode = "fg";
        String modeHeader = request.getHeaders().getFirst("X-Convo-Session-Mode");
        if ("bg".equalsIgnoreCase(modeHeader) || query.contains("mode=bg")) {
            mode = "bg";
        }
        attributes.put("sessionMode", mode);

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
