package com.softmax.convo.controller;

import com.softmax.convo.websocket.ChatWebSocketHandler;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Ultra-fast HTTP fallback endpoint used by the Android FCM background isolate
 * when a device has internet ON and receives a push notification while the app
 * is backgrounded/killed (even if a WebSocket handshake times out under Doze).
 */
@RestController
@RequestMapping("/messages")
public class MessageAckController {

    private final ChatWebSocketHandler wsHandler;

    public MessageAckController(ChatWebSocketHandler wsHandler) {
        this.wsHandler = wsHandler;
    }

    @PostMapping("/ack-delivered")
    public ResponseEntity<Map<String, Object>> ackDelivered(
            @RequestBody Map<String, Object> body
    ) {
        boolean ok = wsHandler.processExternalAckDelivered(body);
        return ResponseEntity.ok(Map.of("ok", ok));
    }

    @PostMapping("/ack-seen-notification")
    public ResponseEntity<Map<String, Object>> ackSeenNotification(
            @RequestBody Map<String, Object> body
    ) {
        boolean ok = wsHandler.processExternalAckSeenNotification(body);
        return ResponseEntity.ok(Map.of("ok", ok));
    }

    @PostMapping("/send")
    public ResponseEntity<Map<String, Object>> sendFromNotification(
            @RequestBody Map<String, Object> body
    ) {
        boolean ok = wsHandler.processExternalMessage(body);
        return ResponseEntity.ok(Map.of("ok", ok));
    }
}
