package com.softmax.convo.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.service.FcmService;
import com.softmax.convo.service.LastSeenService;
import com.softmax.convo.service.TempMessageService;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final Map<Long, WebSocketSession> ONLINE_USERS =
            new ConcurrentHashMap<>();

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

    // ================= CONNECT =================
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {

        Long userId = extractUserIdSafe(session);
        if (userId == null) {
            close(session);
            return;
        }

        ONLINE_USERS.put(userId, session);

        // OPTIONAL: tell others this user is online (presence)
        // broadcastPresence(userId, true);

        // replay guaranteed pending events
        tempService.getForUser(userId).forEach(m -> send(session, m));
        tempService.deleteForUser(userId);
    }

    // ================= MESSAGE =================
    @Override
    protected void handleTextMessage(
            WebSocketSession session,
            TextMessage message
    ) throws Exception {

        WsPayload ws = mapper.readValue(message.getPayload(), WsPayload.class);
        if (ws.getAction() == null || !(ws.getPayload() instanceof Map)) return;

        WsActionType action = WsActionType.valueOf(ws.getAction());
        Map<String, Object> payload = (Map<String, Object>) ws.getPayload();

        Long senderId = getLong(payload, "senderId");
        Long receiverId = getLong(payload, "receiverId");

        WebSocketSession receiver =
                receiverId != null ? ONLINE_USERS.get(receiverId) : null;

        boolean receiverOnline =
                receiver != null && receiver.isOpen();

        // ================= PRESENCE EVENTS =================
        // if you want client to update online/offline UI
        if (action == WsActionType.USER_ONLINE || action == WsActionType.USER_OFFLINE) {
            if (receiverOnline) {
                send(receiver, ws);
            } else {
                // no temp store for presence
            }
            return;
        }

        // ================= CALLING EVENTS =================
        // WebRTC signaling should be realtime (WS preferred)
        // If WS not connected -> FCM should wake app (callId based)
//        if (isCallAction(action)) {
//
//            if (receiverOnline) {
//                send(receiver, ws);
//            }
//
//            // No temp store for call signaling
//            // FCM fallback should be done (especially for CALL_OFFER)
//            fcmService.sendIfRequired(action, payload, receiverOnline);
//            return;
//        }
        if (isCallAction(action)) {

            if (receiverOnline) {
                send(receiver, ws);
            } else {
                // ✅ ONLY missed call should be stored (guaranteed)
                if (action == WsActionType.CALL_MISSED) {
                    saveToTemp(ws, payload);
                }
            }

            // FCM fallback (especially CALL_OFFER)
            fcmService.sendIfRequired(action, payload, receiverOnline);
            return;
        }


        // ================= LIVE EVENTS =================
        if (action == WsActionType.TYPING
                || action == WsActionType.LIVE_REACTION) {

            if (receiverOnline) {
                send(receiver, ws);
            }

            // silent FCM (your design)
            fcmService.sendIfRequired(action, payload, receiverOnline);
            return;
        }

        // ================= ACK EVENTS =================
        if (action == WsActionType.ACK_DELIVERED
                || action == WsActionType.ACK_SEEN) {

            if (receiverOnline) {
                send(receiver, ws);
            } else {
                saveToTemp(ws, payload);
            }
            return;
        }

        // ================= GUARANTEED EVENTS =================
        // NEW_MESSAGE, EDIT_MESSAGE, DELETE_MESSAGE, DELETE_CHAT, REACTION

        if (receiverOnline) {
            send(receiver, ws);
        } else {
            saveToTemp(ws, payload);
        }

        // FCM fallback (offline handled internally)
        fcmService.sendIfRequired(action, payload, receiverOnline);
    }

    // ================= DISCONNECT =================
    @Override
    public void afterConnectionClosed(
            WebSocketSession session,
            CloseStatus status
    ) {
        Long userId = extractUserIdSafe(session);
        if (userId != null) {
            ONLINE_USERS.remove(userId);
            lastSeenService.updateLastSeen(userId);

            // OPTIONAL: tell others this user is offline (presence)
            // broadcastPresence(userId, false);
        }
    }

    // ================= TEMP STORAGE =================

    private void saveToTemp(WsPayload ws, Map<String, Object> payload) {

        Long senderId = getLong(payload, "senderId");
        Long receiverId = getLong(payload, "receiverId");

        if (senderId == null || receiverId == null) return;

        TempMessageEntity entity = new TempMessageEntity();
        entity.setAction(ws.getAction());
        entity.setMessageId(getString(payload, "messageId"));
        entity.setSenderId(senderId);
        entity.setReceiverId(receiverId);
        entity.setPayloadJson(toJson(ws));
        entity.setCreatedAt(LocalDateTime.now());

        tempService.save(entity);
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

    // OPTIONAL presence broadcast (only if you want)
    // private void broadcastPresence(Long userId, boolean online) {
    //     WsPayload p = new WsPayload();
    //     p.setAction(online ? WsActionType.USER_ONLINE.name() : WsActionType.USER_OFFLINE.name());
    //     p.setPayload(Map.of("userId", userId, "online", online));
    //
    //     ONLINE_USERS.forEach((uid, sess) -> {
    //         if (!uid.equals(userId) && sess != null && sess.isOpen()) {
    //             send(sess, p);
    //         }
    //     });
    // }

    // ================= HELPERS =================

    private void send(WebSocketSession session, WsPayload ws) {
        try {
            session.sendMessage(
                    new TextMessage(mapper.writeValueAsString(ws))
            );
        } catch (Exception ignored) {}
    }

    private void send(WebSocketSession session, TempMessageEntity m) {
        try {
            session.sendMessage(new TextMessage(m.getPayloadJson()));
        } catch (Exception ignored) {}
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
            String q = session.getUri().getQuery(); // userId=1
            if (q == null || !q.startsWith("userId=")) return null;
            return Long.parseLong(q.split("=")[1]);
        } catch (Exception e) {
            return null;
        }
    }

    private void close(WebSocketSession s) {
        try {
            s.close(CloseStatus.BAD_DATA);
        } catch (Exception ignored) {}
    }

    // ===== SAFE MAP GETTERS =====

    private Long getLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : Long.valueOf(v.toString());
    }

    private String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }
}




//package com.softmax.convo.websocket;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.softmax.convo.model.TempMessageEntity;
//import com.softmax.convo.service.FcmService;
//import com.softmax.convo.service.LastSeenService;
//import com.softmax.convo.service.TempMessageService;
//import org.springframework.stereotype.Component;
//import org.springframework.web.socket.*;
//import org.springframework.web.socket.handler.TextWebSocketHandler;
//
//import java.time.LocalDateTime;
//import java.util.Map;
//import java.util.concurrent.ConcurrentHashMap;
//
//@Component
//public class ChatWebSocketHandler extends TextWebSocketHandler {
//
//    private static final Map<Long, WebSocketSession> ONLINE_USERS =
//            new ConcurrentHashMap<>();
//
//    private final ObjectMapper mapper;
//    private final TempMessageService tempService;
//    private final LastSeenService lastSeenService;
//    private final FcmService fcmService;
//
//    public ChatWebSocketHandler(
//            ObjectMapper mapper,
//            TempMessageService tempService,
//            LastSeenService lastSeenService,
//            FcmService fcmService
//    ) {
//        this.mapper = mapper;
//        this.tempService = tempService;
//        this.lastSeenService = lastSeenService;
//        this.fcmService = fcmService;
//    }
//
//    // ================= CONNECT =================
//    @Override
//    public void afterConnectionEstablished(WebSocketSession session) {
//
//        Long userId = extractUserIdSafe(session);
//        if (userId == null) {
//            close(session);
//            return;
//        }
//
//        ONLINE_USERS.put(userId, session);
//
//        // replay guaranteed pending events
//        tempService.getForUser(userId).forEach(m -> send(session, m));
//        tempService.deleteForUser(userId);
//    }
//
//    // ================= MESSAGE =================
//    @Override
//    protected void handleTextMessage(
//            WebSocketSession session,
//            TextMessage message
//    ) throws Exception {
//
//        WsPayload ws = mapper.readValue(message.getPayload(), WsPayload.class);
//        if (ws.getAction() == null || !(ws.getPayload() instanceof Map)) return;
//
//        WsActionType action = WsActionType.valueOf(ws.getAction());
//        Map<String, Object> payload = (Map<String, Object>) ws.getPayload();
//
//        Long senderId = getLong(payload, "senderId");
//        Long receiverId = getLong(payload, "receiverId");
//
//        WebSocketSession receiver =
//                receiverId != null ? ONLINE_USERS.get(receiverId) : null;
//
//        boolean receiverOnline =
//                receiver != null && receiver.isOpen();
//
//        // ================= LIVE EVENTS =================
//        if (action == WsActionType.TYPING
//                || action == WsActionType.LIVE_REACTION) {
//
//            if (receiverOnline) {
//                send(receiver, ws);
//            }
//
//            // silent FCM (your design)
//            fcmService.sendIfRequired(action, payload, receiverOnline);
//            return;
//        }
//
//        // ================= ACK EVENTS =================
//        if (action == WsActionType.ACK_DELIVERED
//                || action == WsActionType.ACK_SEEN) {
//
//            if (receiverOnline) {
//                send(receiver, ws);
//            } else {
//                saveToTemp(ws, payload);
//            }
//            return;
//        }
//
//        // ================= GUARANTEED EVENTS =================
//        // NEW_MESSAGE, EDIT_MESSAGE, DELETE_MESSAGE, DELETE_CHAT, REACTION
//
//        if (receiverOnline) {
//            send(receiver, ws);
//        } else {
//            saveToTemp(ws, payload);
//        }
//
//        // FCM fallback (offline handled internally)
//        fcmService.sendIfRequired(action, payload, receiverOnline);
//    }
//
//    // ================= DISCONNECT =================
//    @Override
//    public void afterConnectionClosed(
//            WebSocketSession session,
//            CloseStatus status
//    ) {
//        Long userId = extractUserIdSafe(session);
//        if (userId != null) {
//            ONLINE_USERS.remove(userId);
//            lastSeenService.updateLastSeen(userId);
//        }
//    }
//
//    // ================= TEMP STORAGE =================
//
//    private void saveToTemp(WsPayload ws, Map<String, Object> payload) {
//
//        Long senderId = getLong(payload, "senderId");
//        Long receiverId = getLong(payload, "receiverId");
//
//        if (senderId == null || receiverId == null) return;
//
//        TempMessageEntity entity = new TempMessageEntity();
//        entity.setAction(ws.getAction());
//        entity.setMessageId(getString(payload, "messageId"));
//        entity.setSenderId(senderId);
//        entity.setReceiverId(receiverId);
//        entity.setPayloadJson(toJson(ws));
//        entity.setCreatedAt(LocalDateTime.now());
//
//        tempService.save(entity);
//    }
//
//    // ================= HELPERS =================
//
//    private void send(WebSocketSession session, WsPayload ws) {
//        try {
//            session.sendMessage(
//                    new TextMessage(mapper.writeValueAsString(ws))
//            );
//        } catch (Exception ignored) {}
//    }
//
//    private void send(WebSocketSession session, TempMessageEntity m) {
//        try {
//            session.sendMessage(new TextMessage(m.getPayloadJson()));
//        } catch (Exception ignored) {}
//    }
//
//    private String toJson(WsPayload ws) {
//        try {
//            return mapper.writeValueAsString(ws);
//        } catch (Exception e) {
//            return "{}";
//        }
//    }
//
//    private Long extractUserIdSafe(WebSocketSession session) {
//        try {
//            if (session.getUri() == null) return null;
//            String q = session.getUri().getQuery(); // userId=1
//            if (q == null || !q.startsWith("userId=")) return null;
//            return Long.parseLong(q.split("=")[1]);
//        } catch (Exception e) {
//            return null;
//        }
//    }
//
//    private void close(WebSocketSession s) {
//        try {
//            s.close(CloseStatus.BAD_DATA);
//        } catch (Exception ignored) {}
//    }
//
//    // ===== SAFE MAP GETTERS =====
//
//    private Long getLong(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        return v == null ? null : Long.valueOf(v.toString());
//    }
//
//    private String getString(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        return v == null ? null : v.toString();
//    }
//}
//
//
//
//
//
////package com.softmax.convo.websocket;
////
////import com.fasterxml.jackson.databind.ObjectMapper;
////import com.softmax.convo.model.TempMessageEntity;
////import com.softmax.convo.service.FcmService;
////import com.softmax.convo.service.LastSeenService;
////import com.softmax.convo.service.TempMessageService;
////import org.springframework.stereotype.Component;
////import org.springframework.web.socket.*;
////import org.springframework.web.socket.handler.TextWebSocketHandler;
////
////import java.time.LocalDateTime;
////import java.util.Map;
////import java.util.concurrent.ConcurrentHashMap;
////
////@Component
////public class ChatWebSocketHandler extends TextWebSocketHandler {
////
////    private static final Map<Long, WebSocketSession> ONLINE_USERS =
////            new ConcurrentHashMap<>();
////
////    private final ObjectMapper mapper;
////    private final TempMessageService tempService;
////    private final LastSeenService lastSeenService;
////    private final FcmService fcmService;
////
////    public ChatWebSocketHandler(
////            ObjectMapper mapper,
////            TempMessageService tempService,
////            LastSeenService lastSeenService,
////            FcmService fcmService
////    ) {
////        this.mapper = mapper;
////        this.tempService = tempService;
////        this.lastSeenService = lastSeenService;
////        this.fcmService = fcmService;
////    }
////
////    // ================= CONNECT =================
////    @Override
////    public void afterConnectionEstablished(WebSocketSession session) {
////        Long userId = extractUserId(session);
////        ONLINE_USERS.put(userId, session);
////
////        // replay pending guaranteed events
////        tempService.getForUser(userId).forEach(m -> send(session, m));
////        tempService.deleteForUser(userId);
////    }
////
////    // ================= MESSAGE =================
////    @Override
////    protected void handleTextMessage(WebSocketSession session,
////                                     TextMessage message) throws Exception {
////
////        WsPayload ws = mapper.readValue(message.getPayload(), WsPayload.class);
////        WsActionType action = WsActionType.valueOf(ws.getAction());
////
////        if (!(ws.getPayload() instanceof Map)) return;
////
////        Map<String, Object> payload = (Map<String, Object>) ws.getPayload();
////
////        Long senderId =
////                Long.valueOf(payload.get("senderId").toString());
////        Long receiverId =
////                Long.valueOf(payload.get("receiverId").toString());
////
////        WebSocketSession receiver = ONLINE_USERS.get(receiverId);
////        boolean receiverOnline = receiver != null && receiver.isOpen();
////
////        // ================= LIVE EVENTS =================
////        if (action == WsActionType.TYPING
////                || action == WsActionType.LIVE_REACTION) {
////
////            if (receiverOnline) {
////                receiver.sendMessage(
////                        new TextMessage(mapper.writeValueAsString(ws))
////                );
////            }
////
////            // silent FCM (always)
////            fcmService.sendIfRequired(action, payload, receiverOnline);
////            return;
////        }
////
////        // ================= ACK EVENTS =================
////        if (action == WsActionType.ACK_DELIVERED
////                || action == WsActionType.ACK_SEEN) {
////
////            if (receiverOnline) {
////                receiver.sendMessage(
////                        new TextMessage(mapper.writeValueAsString(ws))
////                );
////            } else {
////                saveToTemp(ws, payload);
////            }
////            return;
////        }
////
////        // ================= GUARANTEED EVENTS =================
////        // NEW_MESSAGE, EDIT_MESSAGE, DELETE_MESSAGE, DELETE_CHAT, REACTION
////        if (receiverOnline) {
////            receiver.sendMessage(
////                    new TextMessage(mapper.writeValueAsString(ws))
////            );
////        } else {
////            saveToTemp(ws, payload);
////        }
////
////        // FCM decision (offline / silent handled inside)
////        fcmService.sendIfRequired(action, payload, receiverOnline);
////    }
////
////    // ================= DISCONNECT =================
////    @Override
////    public void afterConnectionClosed(WebSocketSession session,
////                                      CloseStatus status) {
////        Long userId = extractUserId(session);
////        ONLINE_USERS.remove(userId);
////        lastSeenService.updateLastSeen(userId);
////    }
////
////    // ================= HELPERS =================
////
////    private void saveToTemp(WsPayload ws, Map<String, Object> payload) {
////        TempMessageEntity entity = new TempMessageEntity();
////        entity.setAction(ws.getAction());
////        entity.setMessageId((String) payload.get("messageId"));
////        entity.setSenderId(Long.valueOf(payload.get("senderId").toString()));
////        entity.setReceiverId(Long.valueOf(payload.get("receiverId").toString()));
////        entity.setPayloadJson(safeJson(ws));
////        entity.setCreatedAt(LocalDateTime.now());
////        tempService.save(entity);
////    }
////
////    private String safeJson(WsPayload ws) {
////        try {
////            return mapper.writeValueAsString(ws);
////        } catch (Exception e) {
////            return "{}";
////        }
////    }
////
////    private Long extractUserId(WebSocketSession session) {
////        String q = session.getUri().getQuery(); // userId=1
////        return Long.parseLong(q.split("=")[1]);
////    }
////
////    private void send(WebSocketSession s, TempMessageEntity m) {
////        try {
////            s.sendMessage(new TextMessage(m.getPayloadJson()));
////        } catch (Exception ignored) {}
////    }
////}
////
////
////
////
//////package com.softmax.convo.websocket;
//////
//////import com.fasterxml.jackson.databind.ObjectMapper;
//////import com.softmax.convo.model.TempMessageEntity;
//////import com.softmax.convo.service.LastSeenService;
//////import com.softmax.convo.service.TempMessageService;
//////import org.springframework.stereotype.Component;
//////import org.springframework.web.socket.*;
//////import org.springframework.web.socket.handler.TextWebSocketHandler;
//////
//////import java.time.LocalDateTime;
//////import java.util.Map;
//////import java.util.concurrent.ConcurrentHashMap;
//////
//////@Component
//////public class ChatWebSocketHandler extends TextWebSocketHandler {
//////
//////    private static final Map<Long, WebSocketSession> ONLINE_USERS =
//////            new ConcurrentHashMap<>();
//////
//////    private final ObjectMapper mapper;
//////    private final TempMessageService tempService;
//////    private final LastSeenService lastSeenService;
//////
//////    public ChatWebSocketHandler(
//////            ObjectMapper mapper,
//////            TempMessageService tempService,
//////            LastSeenService lastSeenService
//////    ) {
//////        this.mapper = mapper;
//////        this.tempService = tempService;
//////        this.lastSeenService = lastSeenService;
//////    }
//////
//////    // ================= CONNECT =================
//////    @Override
//////    public void afterConnectionEstablished(WebSocketSession session) {
//////        Long userId = extractUserId(session);
//////        ONLINE_USERS.put(userId, session);
//////
//////        tempService.getForUser(userId).forEach(m -> send(session, m));
//////        tempService.deleteForUser(userId);
//////    }
//////
//////    // ================= MESSAGE =================
//////    @Override
//////    protected void handleTextMessage(WebSocketSession session,
//////                                     TextMessage message) throws Exception {
//////
//////        WsPayload ws = mapper.readValue(message.getPayload(), WsPayload.class);
//////        Map payload = mapper.convertValue(ws.getPayload(), Map.class);
//////
//////        TempMessageEntity entity = new TempMessageEntity();
//////        entity.setAction(ws.getAction());
//////        entity.setMessageId((String) payload.get("messageId"));
//////        entity.setSenderId(Long.valueOf(payload.get("senderId").toString()));
//////        entity.setReceiverId(Long.valueOf(payload.get("receiverId").toString()));
//////        entity.setPayloadJson(mapper.writeValueAsString(payload));
//////        entity.setCreatedAt(LocalDateTime.now());
//////
//////        WebSocketSession receiver =
//////                ONLINE_USERS.get(entity.getReceiverId());
//////
//////        if (receiver != null && receiver.isOpen()) {
//////            receiver.sendMessage(
//////                    new TextMessage(mapper.writeValueAsString(ws))
//////            );
//////        } else {
//////            tempService.save(entity);
//////        }
//////    }
//////
//////    // ================= DISCONNECT =================
//////    @Override
//////    public void afterConnectionClosed(WebSocketSession session,
//////                                      CloseStatus status) {
//////        Long userId = extractUserId(session);
//////        ONLINE_USERS.remove(userId);
//////        lastSeenService.updateLastSeen(userId);
//////    }
//////
//////    // ================= UTILS =================
//////    private Long extractUserId(WebSocketSession session) {
//////        String q = session.getUri().getQuery(); // userId=1
//////        return Long.parseLong(q.split("=")[1]);
//////    }
//////
//////    private void send(WebSocketSession s, TempMessageEntity m) {
//////        try {
//////            s.sendMessage(new TextMessage(m.getPayloadJson()));
//////        } catch (Exception ignored) {}
//////    }
//////}
