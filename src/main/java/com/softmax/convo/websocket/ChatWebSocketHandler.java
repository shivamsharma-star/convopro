package com.softmax.convo.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.service.FcmService;
import com.softmax.convo.service.LastSeenService;
import com.softmax.convo.service.TempMessageService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    /** Active foreground WebSocket sessions (one active socket per user). */
    private static final Map<Long, WebSocketSession> ONLINE_USERS =
            new ConcurrentHashMap<>();

    /** Short-lived background FCM sync sessions (never evict foreground sessions). */
    private static final Map<Long, WebSocketSession> BG_SESSIONS =
            new ConcurrentHashMap<>();

    /** Lightweight watchdog to trigger FCM fallback if a live WS frame goes un-ACKed. */
    private final ScheduledExecutorService fcmFallbackScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "convo-fcm-ack-watchdog");
                t.setDaemon(true);
                return t;
            });

    private final ObjectMapper mapper;
    private final TempMessageService tempService;
    private final LastSeenService lastSeenService;
    private final FcmService fcmService;

    public ChatWebSocketHandler(
            ObjectMapper mapper,
            TempMessageService tempService,
            LastSeenService lastSeenService,
            FcmService fcmService
    ) {
        this.mapper = mapper;
        this.tempService = tempService;
        this.lastSeenService = lastSeenService;
        this.fcmService = fcmService;
    }

    @PreDestroy
    public void shutdown() {
        fcmFallbackScheduler.shutdownNow();
    }

    // ================= CONNECT =================
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = extractUserIdSafe(session);
        if (userId == null) {
            closeQuietly(session, CloseStatus.BAD_DATA);
            return;
        }

        boolean isBg = isBackgroundSession(session);
        if (isBg) {
            WebSocketSession prevBg = BG_SESSIONS.put(userId, session);
            if (prevBg != null && prevBg != session && prevBg.isOpen()) {
                closeQuietly(prevBg, CloseStatus.NORMAL);
            }
        } else {
            WebSocketSession prev = ONLINE_USERS.put(userId, session);
            if (prev != null && prev != session && prev.isOpen()) {
                closeQuietly(prev, CloseStatus.NORMAL);
            }
        }

        // CRITICAL: Replay guaranteed pending events WITHOUT deleting them!
        // Each event stays in temp_messages until the client explicitly sends
        // ACK_EVENT (with eventId) or ACK_DELIVERED (with messageId).
        replayPending(userId, session);
    }

    // ================= MESSAGE =================
    @Override
    @SuppressWarnings("unchecked")
    protected void handleTextMessage(
            WebSocketSession session,
            TextMessage message
    ) throws Exception {
        Long sessionUserId = extractUserIdSafe(session);
        if (sessionUserId == null) {
            closeQuietly(session, CloseStatus.BAD_DATA);
            return;
        }

        WsPayload ws;
        try {
            ws = mapper.readValue(message.getPayload(), WsPayload.class);
        } catch (Exception e) {
            log.debug("Ignoring malformed WS frame from user {}", sessionUserId);
            return;
        }

        if (ws.getAction() == null) return;

        WsActionType action;
        try {
            action = WsActionType.valueOf(ws.getAction());
        } catch (IllegalArgumentException e) {
            return;
        }

        // -------- Keepalive PING / PONG --------
        if (action == WsActionType.PING) {
            WsPayload pong = new WsPayload(
                    WsActionType.PONG.name(),
                    Map.of("ts", System.currentTimeMillis())
            );
            sendSafe(session, toJson(pong));
            return;
        }
        if (action == WsActionType.PONG) {
            return;
        }

        // -------- Explicit Replay Request --------
        if (action == WsActionType.SYNC_PENDING) {
            replayPending(sessionUserId, session);
            return;
        }

        if (!(ws.getPayload() instanceof Map)) return;
        Map<String, Object> rawPayload = (Map<String, Object>) ws.getPayload();
        Map<String, Object> payload = new HashMap<>(rawPayload);

        // -------- Explicit Guaranteed-Event ACK (deletes from temp_messages) --------
        if (action == WsActionType.ACK_EVENT) {
            String eventId = getString(payload, "eventId");
            String messageId = getString(payload, "messageId");
            if (eventId != null && !eventId.isBlank()) {
                tempService.acknowledgeEvent(sessionUserId, eventId);
            } else if (messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeNewMessageDelivered(sessionUserId, messageId);
            }
            return;
        }

        Long receiverId = getLong(payload, "receiverId");
        WebSocketSession receiver = receiverId != null ? ONLINE_USERS.get(receiverId) : null;
        boolean receiverOnline = receiver != null && receiver.isOpen();

        // ================= PRESENCE EVENTS =================
        if (action == WsActionType.USER_ONLINE || action == WsActionType.USER_OFFLINE) {
            if (receiverOnline) {
                sendSafe(receiver, toJson(ws));
            }
            return;
        }

        // ================= CALLING EVENTS =================
        if (isCallAction(action)) {
            if (action == WsActionType.CALL_MISSED) {
                // Guaranteed missed-call notification (persist-before-deliver).
                persistAndDeliver(ws, payload, receiverId, receiver, receiverOnline, true);
                return;
            }

            if (receiverOnline) {
                boolean sent = sendSafe(receiver, toJson(ws));
                if (!sent) {
                    evictBrokenSession(receiverId, receiver);
                    receiverOnline = false;
                }
            }

            // FCM fallback (always wake callee for CALL_OFFER if WS isn't healthy/open)
            fcmService.sendIfRequired(action, payload, receiverOnline);
            return;
        }

        // ================= LIVE EVENTS (ephemeral) =================
        if (action == WsActionType.TYPING || action == WsActionType.LIVE_REACTION) {
            if (receiverOnline) {
                if (!sendSafe(receiver, toJson(ws))) {
                    evictBrokenSession(receiverId, receiver);
                }
            }
            return;
        }

        // ================= ACK_DELIVERED / ACK_SEEN =================
        if (action == WsActionType.ACK_DELIVERED || action == WsActionType.ACK_SEEN) {
            String messageId = getString(payload, "messageId");
            String ackedEventId = getString(payload, "eventId");

            // Confirm receipt for the acknowledging user FIRST so their pending row is cleared.
            if (action == WsActionType.ACK_DELIVERED) {
                if (ackedEventId != null && !ackedEventId.isBlank()) {
                    tempService.acknowledgeEvent(sessionUserId, ackedEventId);
                }
                if (messageId != null && !messageId.isBlank()) {
                    tempService.acknowledgeNewMessageDelivered(sessionUserId, messageId);
                }
            }

            // Forward the ACK reliably to the original sender (persisted until sender sends ACK_EVENT).
            payload.remove("eventId"); // assign fresh eventId for the forwarded ACK envelope
            ws.setPayload(payload);
            persistAndDeliver(ws, payload, receiverId, receiver, receiverOnline, false);
            return;
        }

        // ================= GUARANTEED CHAT EVENTS =================
        // NEW_MESSAGE, EDIT_MESSAGE, DELETE_MESSAGE, DELETE_CHAT, REACTION
        persistAndDeliver(ws, payload, receiverId, receiver, receiverOnline, true);
    }

    // ================= DISCONNECT =================
    @Override
    public void afterConnectionClosed(
            WebSocketSession session,
            CloseStatus status
    ) {
        Long userId = extractUserIdSafe(session);
        if (userId == null) return;

        if (isBackgroundSession(session)) {
            BG_SESSIONS.remove(userId, session);
            return;
        }

        // Atomic remove: only update last_seen if this exact session was the active one.
        boolean removed = ONLINE_USERS.remove(userId, session);
        if (removed) {
            lastSeenService.updateLastSeen(userId);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        Long userId = extractUserIdSafe(session);
        if (userId != null) {
            if (isBackgroundSession(session)) {
                BG_SESSIONS.remove(userId, session);
            } else if (ONLINE_USERS.remove(userId, session)) {
                lastSeenService.updateLastSeen(userId);
            }
        }
        closeQuietly(session, CloseStatus.SERVER_ERROR);
    }

    // ================= GUARANTEED STORE-AND-FORWARD =================

    private void persistAndDeliver(
            WsPayload ws,
            Map<String, Object> payload,
            Long receiverId,
            WebSocketSession receiver,
            boolean receiverOnline,
            boolean allowFcm
    ) {
        Long senderId = getLong(payload, "senderId");
        if (senderId == null || receiverId == null) return;

        String existingEventId = getString(payload, "eventId");
        String eventId = (existingEventId != null && !existingEventId.isBlank())
                ? existingEventId
                : UUID.randomUUID().toString();
        payload.put("eventId", eventId);
        ws.setPayload(payload);

        String messageId = getString(payload, "messageId");
        String json = toJson(ws);

        TempMessageEntity entity = new TempMessageEntity();
        entity.setEventId(eventId);
        entity.setAction(ws.getAction());
        entity.setMessageId(messageId);
        entity.setSenderId(senderId);
        entity.setReceiverId(receiverId);
        entity.setPayloadJson(json);
        entity.setCreatedAt(LocalDateTime.now());

        // 1. PERSIST FIRST (zero-loss guarantee)
        TempMessageEntity stored = tempService.saveOrGetExisting(entity);
        String storedEventId = stored.getEventId();
        String storedJson = stored.getPayloadJson();

        // 2. Try live foreground WS delivery (never delete until client ACKs!)
        boolean deliveredToSocket = false;
        if (receiverOnline && receiver != null) {
            deliveredToSocket = sendSafe(receiver, storedJson);
            if (deliveredToSocket) {
                tempService.markAttempted(stored.getId());
            } else {
                evictBrokenSession(receiverId, receiver);
            }
        }

        if (!allowFcm) return;

        WsActionType action = WsActionType.valueOf(ws.getAction());
        Map<String, Object> fcmPayload = new HashMap<>(payload);
        fcmPayload.put("eventId", storedEventId);

        if (!deliveredToSocket) {
            // Receiver WS is not connected — send FCM to wake background sync / notify.
            // DB record stays intact until mobile connects WS and sends ACK_EVENT!
            fcmService.sendIfRequired(action, fcmPayload, false);
        } else if (action == WsActionType.NEW_MESSAGE) {
            // Watchdog for half-open/zombie mobile sockets:
            // If the client hasn't ACKed within 3s, fire FCM wake-up automatically!
            fcmFallbackScheduler.schedule(() -> {
                try {
                    if (tempService.isEventPending(receiverId, storedEventId)) {
                        log.debug(
                                "Unacked NEW_MESSAGE {} for user {} after 3s — sending FCM wake-up",
                                storedEventId,
                                receiverId
                        );
                        fcmService.sendIfRequired(action, fcmPayload, false);
                    }
                } catch (Exception e) {
                    log.debug("FCM fallback check error: {}", e.getMessage());
                }
            }, 3, TimeUnit.SECONDS);
        }
    }

    private void replayPending(Long userId, WebSocketSession session) {
        List<TempMessageEntity> pending = tempService.getPendingForUser(userId);
        if (pending.isEmpty()) return;

        for (TempMessageEntity m : pending) {
            if (!session.isOpen()) break;
            if (sendSafe(session, m.getPayloadJson())) {
                tempService.markAttempted(m.getId());
            } else {
                break;
            }
        }
    }

    private void evictBrokenSession(Long userId, WebSocketSession session) {
        if (userId != null && ONLINE_USERS.remove(userId, session)) {
            lastSeenService.updateLastSeen(userId);
        }
        closeQuietly(session, CloseStatus.GOING_AWAY);
    }

    // ================= CALL HELPERS =================

    private boolean isCallAction(WsActionType action) {
        return action == WsActionType.CALL_OFFER
                || action == WsActionType.CALL_ANSWER
                || action == WsActionType.CALL_ICE
                || action == WsActionType.CALL_RINGING
                || action == WsActionType.CALL_ACCEPTED
                || action == WsActionType.CALL_REJECTED
                || action == WsActionType.CALL_ENDED
                || action == WsActionType.CALL_MISSED
                || action == WsActionType.CALL_BUSY;
    }

    // ================= THREAD-SAFE SEND HELPERS =================

    private boolean sendSafe(WebSocketSession session, String json) {
        if (session == null || !session.isOpen() || json == null) return false;
        try {
            synchronized (session) {
                if (!session.isOpen()) return false;
                session.sendMessage(new TextMessage(json));
            }
            return true;
        } catch (Exception e) {
            log.debug("WS send failed: {}", e.getMessage());
            return false;
        }
    }

    private String toJson(WsPayload ws) {
        try {
            return mapper.writeValueAsString(ws);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Long extractUserIdSafe(WebSocketSession session) {
        try {
            if (session.getUri() == null) return null;
            String q = session.getUri().getQuery();
            if (q == null) return null;
            for (String param : q.split("&")) {
                if (param.startsWith("userId=")) {
                    return Long.parseLong(param.substring("userId=".length()));
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isBackgroundSession(WebSocketSession session) {
        try {
            Object attrMode = session.getAttributes().get("sessionMode");
            if ("bg".equals(attrMode)) return true;
            if (session.getUri() == null) return false;
            String q = session.getUri().getQuery();
            if (q == null) return false;
            for (String param : q.split("&")) {
                if (param.equals("mode=bg")) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private void closeQuietly(WebSocketSession s, CloseStatus status) {
        try {
            if (s != null && s.isOpen()) {
                s.close(status);
            }
        } catch (Exception ignored) {}
    }

    // ===== SAFE MAP GETTERS =====

    private Long getLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        try {
            return Long.valueOf(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }
}
