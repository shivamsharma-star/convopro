package com.softmax.convo.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.service.FcmService;
import com.softmax.convo.service.GroupService;
import com.softmax.convo.service.LastSeenService;
import com.softmax.convo.service.TempMessageService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.Instant;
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
    private final GroupService groupService;
    private final com.softmax.convo.service.WorkspaceService workspaceService;
    private final com.softmax.convo.repository.UserRepository userRepository;

    public ChatWebSocketHandler(
            ObjectMapper mapper,
            TempMessageService tempService,
            LastSeenService lastSeenService,
            FcmService fcmService,
            GroupService groupService,
            com.softmax.convo.service.WorkspaceService workspaceService,
            com.softmax.convo.repository.UserRepository userRepository
    ) {
        this.mapper = mapper;
        this.tempService = tempService;
        this.lastSeenService = lastSeenService;
        this.fcmService = fcmService;
        this.groupService = groupService;
        this.workspaceService = workspaceService;
        this.userRepository = userRepository;
    }

    /** Returns live snapshot of all connected foreground & background WS sessions. */
    public static List<Map<String, Object>> getActiveSessionsSnapshot() {
        List<Map<String, Object>> list = new ArrayList<>();
        ONLINE_USERS.forEach((uid, s) -> {
            if (s != null && s.isOpen()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("userId", uid);
                m.put("mode", "foreground");
                m.put("sessionId", s.getId());
                list.add(m);
            }
        });
        BG_SESSIONS.forEach((uid, s) -> {
            if (s != null && s.isOpen()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("userId", uid);
                m.put("mode", "background");
                m.put("sessionId", s.getId());
                list.add(m);
            }
        });
        return list;
    }

    public static Set<Long> getOnlineForegroundUserIds() {
        Set<Long> ids = new LinkedHashSet<>();
        ONLINE_USERS.forEach((uid, s) -> {
            if (s != null && s.isOpen()) ids.add(uid);
        });
        return ids;
    }

    public static int getOnlineForegroundCount() {
        int count = 0;
        for (WebSocketSession s : ONLINE_USERS.values()) {
            if (s != null && s.isOpen()) count++;
        }
        return count;
    }

    public static int getBackgroundSessionCount() {
        int count = 0;
        for (WebSocketSession s : BG_SESSIONS.values()) {
            if (s != null && s.isOpen()) count++;
        }
        return count;
    }

    /** Immediately disconnects a user's live sockets (e.g. when banned by Admin). */
    public void kickUser(Long userId, String reason) {
        if (userId == null) return;
        WebSocketSession fg = ONLINE_USERS.remove(userId);
        if (fg != null && fg.isOpen()) {
            try {
                sendSafe(fg, toJson(new WsPayload("ACCOUNT_STATUS", Map.of(
                        "status", "BANNED",
                        "reason", reason == null ? "Your account has been banned." : reason
                ))));
            } catch (Exception ignored) {
            }
            closeQuietly(fg, CloseStatus.POLICY_VIOLATION);
        }
        WebSocketSession bg = BG_SESSIONS.remove(userId);
        if (bg != null && bg.isOpen()) {
            closeQuietly(bg, CloseStatus.POLICY_VIOLATION);
        }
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

        // Reject banned users immediately on WebSocket connect.
        if (userId > 0) {
            var userOpt = userRepository.findById(userId);
            if (userOpt.isPresent() && "BANNED".equalsIgnoreCase(userOpt.get().getStatus())) {
                try {
                    sendSafe(session, toJson(new WsPayload("ACCOUNT_STATUS", Map.of(
                            "status", "BANNED",
                            "reason", "Your account has been banned by an administrator."
                    ))));
                } catch (Exception ignored) {
                }
                closeQuietly(session, CloseStatus.POLICY_VIOLATION);
                return;
            }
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

        // CRITICAL: Replay guaranteed pending direct AND group events WITHOUT deleting them!
        // Direct events stay in temp_messages until ACK_EVENT / ACK_DELIVERED.
        // Group events stay in temp_messages until EVERY group member sends ACK_GROUP_EVENT / ACK_EVENT.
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

        // Inject verified website guest / Convo-ID ticket identity so external platforms
        // use the exact same WS protocol without spoofing senderId or polluting DB!
        if (Boolean.TRUE.equals(session.getAttributes().get("isGuest"))) {
            payload.put("senderId", sessionUserId);
            payload.put("isGuest", true);
            String displayName = (String) session.getAttributes().get("displayName");
            if (displayName != null) {
                payload.put("guestName", displayName);
                payload.putIfAbsent("senderName", displayName);
            }
            Object gs = session.getAttributes().get("guestSessionId");
            if (gs != null) payload.put("guestSessionId", gs.toString());
            Object boundWs = session.getAttributes().get("boundWorkspaceId");
            if (boundWs != null) payload.putIfAbsent("workspaceId", boundWs);
            if (action == WsActionType.WORKSPACE_MESSAGE) {
                payload.put("customerId", sessionUserId);
            }
        } else if (session.getAttributes().get("verifiedUserId") != null) {
            payload.put("senderId", sessionUserId);
            Object convoUsername = session.getAttributes().get("convoUsername");
            if (convoUsername != null) payload.putIfAbsent("senderUsername", convoUsername.toString());
            Object displayName = session.getAttributes().get("displayName");
            if (displayName != null) payload.putIfAbsent("senderName", displayName.toString());
            Object boundWs = session.getAttributes().get("boundWorkspaceId");
            if (boundWs != null) payload.putIfAbsent("workspaceId", boundWs);
        }

        // -------- Presence Snapshot Query --------
        if (action == WsActionType.PRESENCE_QUERY) {
            List<Long> requested = getLongList(payload, "userIds");
            List<Long> online = new ArrayList<>();
            for (Long uid : requested) {
                WebSocketSession s = ONLINE_USERS.get(uid);
                if (s != null && s.isOpen()) {
                    online.add(uid);
                }
            }
            WsPayload snapshot = new WsPayload(
                    WsActionType.PRESENCE_SNAPSHOT.name(),
                    Map.of("onlineUserIds", online)
            );
            sendSafe(session, toJson(snapshot));
            return;
        }

        // -------- Explicit Group-Event ACK (deletes parent temp_messages row only when ALL members ACK) --------
        if (action == WsActionType.ACK_GROUP_EVENT) {
            String eventId = getString(payload, "eventId");
            Long groupId = getLong(payload, "groupId");
            String messageId = getString(payload, "messageId");
            if (eventId != null && !eventId.isBlank()) {
                tempService.acknowledgeGroupEvent(sessionUserId, eventId);
            } else if (groupId != null && messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeGroupMessageDelivered(sessionUserId, groupId, messageId);
            }
            return;
        }

        // -------- Explicit Guaranteed-Event ACK (deletes from temp_messages) --------
        if (action == WsActionType.ACK_EVENT) {
            String eventId = getString(payload, "eventId");
            String messageId = getString(payload, "messageId");
            Long groupId = getLong(payload, "groupId");
            // CRITICAL: Always try deleting a direct row targeting sessionUserId FIRST
            // (forwarded group ACK_DELIVERED / ACK_SEEN envelopes are stored as direct rows!).
            if (eventId != null && !eventId.isBlank()) {
                boolean clearedDirect = tempService.acknowledgeEvent(sessionUserId, eventId);
                if (!clearedDirect && groupId != null) {
                    tempService.acknowledgeGroupEvent(sessionUserId, eventId);
                }
            } else if (groupId != null && messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeGroupMessageDelivered(sessionUserId, groupId, messageId);
            } else if (messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeNewMessageDelivered(sessionUserId, messageId);
            }
            return;
        }

        // ================= GROUP EPHEMERAL TYPING =================
        if (action == WsActionType.GROUP_TYPING) {
            Long groupId = getLong(payload, "groupId");
            if (groupId == null || !groupService.isMember(groupId, sessionUserId)) return;
            payload.put("senderId", sessionUserId);
            ws.setPayload(payload);
            String json = toJson(ws);
            for (Long memberId : groupService.getMemberUserIds(groupId)) {
                if (memberId.equals(sessionUserId)) continue;
                WebSocketSession target = ONLINE_USERS.get(memberId);
                if (target != null && target.isOpen()) {
                    if (!sendSafe(target, json)) {
                        evictBrokenSession(memberId, target);
                    }
                }
            }
            return;
        }

        // ================= GROUP GUARANTEED EVENTS =================
        // Stored ONCE in temp_messages under groupId; deleted ONLY when ALL group members ACK!
        if (isGroupGuaranteedAction(action)) {
            Long groupId = getLong(payload, "groupId");
            if (groupId == null || !groupService.isMember(groupId, sessionUserId)) return;
            payload.put("senderId", sessionUserId);
            List<Long> recipients = new ArrayList<>();
            for (Long memberId : groupService.getMemberUserIds(groupId)) {
                if (!memberId.equals(sessionUserId)) {
                    recipients.add(memberId);
                }
            }
            if (action == WsActionType.GROUP_EVENT) {
                // Also include any explicit extra recipients (e.g. a just-removed member to notify them).
                for (Long extraId : getLongList(payload, "extraRecipientIds")) {
                    if (extraId != null && !extraId.equals(sessionUserId) && !recipients.contains(extraId)) {
                        recipients.add(extraId);
                    }
                }
            }
            if (action == WsActionType.GROUP_MESSAGE) {
                groupService.touchUpdatedAt(groupId);
            }
            persistAndDeliverGroup(session, ws, payload, groupId, sessionUserId, recipients);
            return;
        }

        // ================= WORKSPACE EVENTS & MESSAGES =================
        // Stored per-recipient using direct temp_messages rows (zero collision with groupId!).
        // - Customer -> Workspace: delivered to ALL workspace admins.
        // - Admin -> Customer inside Workspace: delivered to customer + synced to other admins.
        if (action == WsActionType.WORKSPACE_TYPING) {
            Long workspaceId = getLong(payload, "workspaceId");
            if (workspaceId == null) return;
            List<Long> adminIds = workspaceService.getAdminIds(workspaceId);
            boolean senderIsAdmin = adminIds.contains(sessionUserId);
            Long customerId = getLong(payload, "customerId");
            if (customerId == null || customerId <= 0) {
                customerId = senderIsAdmin ? getLong(payload, "receiverId") : sessionUserId;
            }
            if (customerId == null || customerId <= 0) return;
            payload.put("senderId", sessionUserId);
            payload.put("workspaceId", workspaceId);
            payload.put("customerId", customerId);
            payload.put("fromAdmin", senderIsAdmin);
            ws.setPayload(payload);
            String json = toJson(ws);
            Set<Long> targets = new LinkedHashSet<>(adminIds);
            targets.add(customerId);
            targets.remove(sessionUserId);
            for (Long rid : targets) {
                WebSocketSession target = ONLINE_USERS.get(rid);
                if (target != null && target.isOpen()) {
                    if (!sendSafe(target, json)) {
                        evictBrokenSession(rid, target);
                    }
                }
            }
            return;
        }

        if (isWorkspaceGuaranteedAction(action) || action == WsActionType.WORKSPACE_EVENT) {
            Long workspaceId = getLong(payload, "workspaceId");
            if (workspaceId == null) return;
            List<Long> adminIds = workspaceService.getAdminIds(workspaceId);
            boolean senderIsAdmin = adminIds.contains(sessionUserId);
            payload.put("senderId", sessionUserId);
            payload.put("workspaceId", workspaceId);

            if (action == WsActionType.WORKSPACE_EVENT) {
                if (!senderIsAdmin) return;
                Set<Long> targets = new LinkedHashSet<>(adminIds);
                for (Long extraId : getLongList(payload, "extraRecipientIds")) {
                    if (extraId != null) targets.add(extraId);
                }
                targets.remove(sessionUserId);
                for (Long rid : targets) {
                    Map<String, Object> copy = new HashMap<>(payload);
                    copy.remove("eventId");
                    copy.put("receiverId", rid);
                    WebSocketSession s = ONLINE_USERS.get(rid);
                    boolean online = s != null && s.isOpen();
                    persistAndDeliver(null, new WsPayload(action.name(), copy), copy, rid, s, online, true);
                }
                return;
            }

            // WORKSPACE_MESSAGE / EDIT / DELETE / REACTION / SCREENSHOT_TAKEN
            Long customerId = getLong(payload, "customerId");
            if (customerId == null || customerId <= 0) {
                customerId = senderIsAdmin ? getLong(payload, "receiverId") : sessionUserId;
            }
            if (customerId == null || customerId <= 0) return;
            payload.put("customerId", customerId);
            payload.put("fromAdmin", senderIsAdmin);
            if (action == WsActionType.WORKSPACE_MESSAGE) {
                workspaceService.touchUpdatedAt(workspaceId);
            }

            Set<Long> targets = new LinkedHashSet<>();
            if (senderIsAdmin) {
                targets.add(customerId);
                targets.addAll(adminIds);
            } else {
                targets.addAll(adminIds);
            }
            targets.remove(sessionUserId);

            String messageId = getString(payload, "messageId");
            // Immediately confirm ACK_SENT to sender (1 grey tick!)
            if (action == WsActionType.WORKSPACE_MESSAGE && messageId != null && !messageId.isBlank()) {
                Map<String, Object> ackPayload = new LinkedHashMap<>();
                ackPayload.put("messageId", messageId);
                ackPayload.put("workspaceId", workspaceId);
                ackPayload.put("customerId", customerId);
                ackPayload.put("serverTimestamp", Instant.now().toString());
                sendSafe(session, toJson(new WsPayload(WsActionType.ACK_SENT.name(), ackPayload)));
            }

            for (Long rid : targets) {
                Map<String, Object> copy = new HashMap<>(payload);
                copy.remove("eventId");
                copy.put("receiverId", rid);
                WebSocketSession s = ONLINE_USERS.get(rid);
                boolean online = s != null && s.isOpen();
                boolean allowFcm = action == WsActionType.WORKSPACE_MESSAGE
                        || action == WsActionType.WORKSPACE_DELETE_MESSAGE
                        || action == WsActionType.WORKSPACE_REACTION
                        || action == WsActionType.WORKSPACE_SCREENSHOT_TAKEN;
                persistAndDeliver(null, new WsPayload(action.name(), copy), copy, rid, s, online, allowFcm);
            }
            return;
        }

        Long receiverId = getLong(payload, "receiverId");
        WebSocketSession receiver = receiverId != null ? ONLINE_USERS.get(receiverId) : null;
        boolean receiverOnline = receiver != null && receiver.isOpen();

        // ================= PRESENCE EVENTS =================
        if (action == WsActionType.USER_ONLINE || action == WsActionType.USER_OFFLINE) {
            payload.put("senderId", sessionUserId);
            ws.setPayload(payload);
            String json = toJson(ws);
            List<Long> targets = getLongList(payload, "receiverIds");
            if (!targets.isEmpty()) {
                for (Long tid : targets) {
                    WebSocketSession s = ONLINE_USERS.get(tid);
                    if (s != null && s.isOpen()) {
                        sendSafe(s, json);
                    }
                }
            } else if (receiverOnline) {
                sendSafe(receiver, json);
            }
            return;
        }

        // ================= CALLING EVENTS =================
        if (isCallAction(action)) {
            if (action == WsActionType.CALL_MISSED) {
                // Guaranteed missed-call notification (persist-before-deliver).
                persistAndDeliver(session, ws, payload, receiverId, receiver, receiverOnline, true);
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

        // ================= ACK_DELIVERED / ACK_SEEN_NOTIFICATION / ACK_SEEN =================
        if (action == WsActionType.ACK_DELIVERED
                || action == WsActionType.ACK_SEEN_NOTIFICATION
                || action == WsActionType.ACK_SEEN) {
            String messageId = getString(payload, "messageId");
            String ackedEventId = getString(payload, "eventId");
            Long groupId = getLong(payload, "groupId");
            Long workspaceId = getLong(payload, "workspaceId");
            Long targetSenderId = receiverId;

            if (groupId != null && (targetSenderId == null || targetSenderId <= 0)) {
                targetSenderId = tempService.findGroupMessageSenderId(ackedEventId, groupId, messageId);
            }

            // Confirm receipt for the acknowledging user FIRST so their pending row is cleared.
            if (groupId != null) {
                if (ackedEventId != null && !ackedEventId.isBlank()) {
                    tempService.acknowledgeGroupEvent(sessionUserId, ackedEventId);
                } else if (messageId != null && !messageId.isBlank()) {
                    tempService.acknowledgeGroupMessageDelivered(sessionUserId, groupId, messageId);
                }
            } else {
                if (ackedEventId != null && !ackedEventId.isBlank()) {
                    tempService.acknowledgeEvent(sessionUserId, ackedEventId);
                }
                if (messageId != null && !messageId.isBlank()) {
                    tempService.acknowledgeNewMessageDelivered(sessionUserId, messageId);
                }
            }

            // Stamp authoritative server UTC timestamp so both devices show consistent times.
            String serverNow = Instant.now().toString();
            payload.put("senderId", sessionUserId);
            payload.put("serverTimestamp", serverNow);
            if (!payload.containsKey("timestamp") || payload.get("timestamp") == null) {
                payload.put("timestamp", serverNow);
            }

            // For workspace ACKs, fan out to original sender + all workspace admins (except acking user)
            if (workspaceId != null) {
                Set<Long> ackTargets = new LinkedHashSet<>(workspaceService.getAdminIds(workspaceId));
                if (targetSenderId != null && targetSenderId > 0) {
                    ackTargets.add(targetSenderId);
                }
                ackTargets.remove(sessionUserId);
                for (Long tid : ackTargets) {
                    Map<String, Object> copy = new HashMap<>(payload);
                    copy.remove("eventId");
                    copy.put("receiverId", tid);
                    WebSocketSession ts = ONLINE_USERS.get(tid);
                    boolean online = ts != null && ts.isOpen();
                    persistAndDeliver(null, new WsPayload(action.name(), copy), copy, tid, ts, online, true);
                }
                return;
            }

            if (targetSenderId == null || targetSenderId <= 0 || targetSenderId.equals(sessionUserId)) {
                return;
            }

            payload.put("receiverId", targetSenderId);

            // Forward the ACK reliably to the original sender (persisted until sender sends ACK_EVENT).
            payload.remove("eventId"); // assign fresh eventId for the forwarded ACK envelope
            ws.setPayload(payload);
            WebSocketSession targetSenderSession = ONLINE_USERS.get(targetSenderId);
            boolean targetSenderOnline = targetSenderSession != null && targetSenderSession.isOpen();
            // allowFcm=true so even a backgrounded sender receives a silent tick-update wake!
            persistAndDeliver(null, ws, payload, targetSenderId, targetSenderSession, targetSenderOnline, true);
            return;
        }

        // ================= GUARANTEED 1-TO-1 CHAT & PROTOCOL EVENTS =================
        // NEW_MESSAGE, EDIT_MESSAGE, DELETE_MESSAGE, DELETE_CHAT,
        // ADVANCE_PRIVACY, BLOCK_USER, UNBLOCK_USER, REACTION
        // (Zero server-side block list or privacy state — pure store-and-forward protocol!)
        payload.put("senderId", sessionUserId);
        persistAndDeliver(session, ws, payload, receiverId, receiver, receiverOnline, true);
    }

    /**
     * Handles an ultra-fast HTTP delivery ACK from the Android FCM background isolate
     * when a message push arrived while the app was backgrounded/killed (even if WS
     * handshake timed out). Guarantees accurate double ticks like WhatsApp!
     */
    public boolean processExternalAckDelivered(Map<String, Object> body) {
        if (body == null) return false;
        Long ackUserId = getLong(body, "receiverId");
        String messageId = getString(body, "messageId");
        String ackedEventId = getString(body, "eventId");
        Long groupId = getLong(body, "groupId");
        Long workspaceId = getLong(body, "workspaceId");
        Long customerId = getLong(body, "customerId");
        Long originalSenderId = getLong(body, "senderId");

        if (ackUserId == null || ackUserId <= 0) return false;
        if ((messageId == null || messageId.isBlank())
                && (ackedEventId == null || ackedEventId.isBlank())) {
            return false;
        }

        if (groupId != null && (originalSenderId == null || originalSenderId <= 0)) {
            originalSenderId = tempService.findGroupMessageSenderId(ackedEventId, groupId, messageId);
        }

        // Clear the acknowledging user's pending row ONLY for the specific message/event.
        if (groupId != null) {
            if (ackedEventId != null && !ackedEventId.isBlank()) {
                tempService.acknowledgeGroupEvent(ackUserId, ackedEventId);
            } else if (messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeGroupMessageDelivered(ackUserId, groupId, messageId);
            }
        } else {
            if (ackedEventId != null && !ackedEventId.isBlank()) {
                tempService.acknowledgeEvent(ackUserId, ackedEventId);
            }
            if (messageId != null && !messageId.isBlank()) {
                tempService.acknowledgeNewMessageDelivered(ackUserId, messageId);
            }
        }

        String serverNow = Instant.now().toString();
        Map<String, Object> ackPayload = new LinkedHashMap<>();
        ackPayload.put("senderId", ackUserId);
        ackPayload.put("messageId", messageId);
        ackPayload.put("serverTimestamp", serverNow);
        ackPayload.put("timestamp", serverNow);
        if (groupId != null) ackPayload.put("groupId", groupId);
        if (workspaceId != null) ackPayload.put("workspaceId", workspaceId);
        if (customerId != null) ackPayload.put("customerId", customerId);

        if (workspaceId != null) {
            Set<Long> ackTargets = new LinkedHashSet<>(workspaceService.getAdminIds(workspaceId));
            if (originalSenderId != null && originalSenderId > 0) {
                ackTargets.add(originalSenderId);
            }
            ackTargets.remove(ackUserId);
            for (Long tid : ackTargets) {
                Map<String, Object> copy = new HashMap<>(ackPayload);
                copy.put("receiverId", tid);
                WebSocketSession ts = ONLINE_USERS.get(tid);
                boolean online = ts != null && ts.isOpen();
                persistAndDeliver(
                        null,
                        new WsPayload(WsActionType.ACK_DELIVERED.name(), copy),
                        copy,
                        tid,
                        ts,
                        online,
                        true
                );
            }
            return true;
        }

        if (originalSenderId == null || originalSenderId <= 0 || originalSenderId.equals(ackUserId)) {
            return false;
        }
        ackPayload.put("receiverId", originalSenderId);
        WebSocketSession targetSenderSession = ONLINE_USERS.get(originalSenderId);
        boolean targetSenderOnline = targetSenderSession != null && targetSenderSession.isOpen();
        persistAndDeliver(
                null,
                new WsPayload(WsActionType.ACK_DELIVERED.name(), ackPayload),
                ackPayload,
                originalSenderId,
                targetSenderSession,
                targetSenderOnline,
                true
        );
        return true;
    }

    /**
     * Ultra-fast HTTP endpoint for notification inline replies & call declines/replies
     * from native Android BroadcastReceivers (works in <150ms even when the Flutter
     * engine is 100% killed!).
     */
    @SuppressWarnings("unchecked")
    public boolean processExternalMessage(Map<String, Object> body) {
        if (body == null) return false;
        String actionStr = getString(body, "action");
        if (actionStr == null || actionStr.isBlank()) return false;

        WsActionType action;
        try {
            action = WsActionType.valueOf(actionStr);
        } catch (IllegalArgumentException e) {
            return false;
        }

        Object rawPayload = body.get("payload");
        Map<String, Object> payload = (rawPayload instanceof Map)
                ? new HashMap<>((Map<String, Object>) rawPayload)
                : new HashMap<>(body);

        Long senderId = getLong(payload, "senderId");
        if (senderId == null || senderId <= 0) return false;

        if (action == WsActionType.CALL_REJECTED) {
            Long receiverId = getLong(payload, "receiverId");
            if (receiverId == null || receiverId <= 0) return false;
            WebSocketSession receiver = ONLINE_USERS.get(receiverId);
            boolean online = receiver != null && receiver.isOpen();
            if (online) {
                sendSafe(receiver, toJson(new WsPayload(action.name(), payload)));
            }
            fcmService.sendIfRequired(action, payload, online);
            return true;
        }

        if (action == WsActionType.NEW_MESSAGE) {
            Long receiverId = getLong(payload, "receiverId");
            if (receiverId == null || receiverId <= 0) return false;
            payload.put("senderId", senderId);
            WebSocketSession receiver = ONLINE_USERS.get(receiverId);
            boolean online = receiver != null && receiver.isOpen();
            persistAndDeliver(null, new WsPayload(action.name(), payload), payload, receiverId, receiver, online, true);
            return true;
        }

        if (action == WsActionType.GROUP_MESSAGE) {
            Long groupId = getLong(payload, "groupId");
            if (groupId == null || !groupService.isMember(groupId, senderId)) return false;
            payload.put("senderId", senderId);
            List<Long> recipients = new ArrayList<>();
            for (Long memberId : groupService.getMemberUserIds(groupId)) {
                if (!memberId.equals(senderId)) recipients.add(memberId);
            }
            groupService.touchUpdatedAt(groupId);
            persistAndDeliverGroup(null, new WsPayload(action.name(), payload), payload, groupId, senderId, recipients);
            return true;
        }

        if (action == WsActionType.WORKSPACE_MESSAGE) {
            Long workspaceId = getLong(payload, "workspaceId");
            Long customerId = getLong(payload, "customerId");
            if (workspaceId == null || customerId == null || customerId == 0L) return false;
            List<Long> adminIds = workspaceService.getAdminIds(workspaceId);
            boolean senderIsAdmin = senderId > 0 && adminIds.contains(senderId);
            payload.put("senderId", senderId);
            payload.put("workspaceId", workspaceId);
            payload.put("customerId", customerId);
            payload.put("fromAdmin", senderIsAdmin);
            workspaceService.touchUpdatedAt(workspaceId);
            Set<Long> targets = new LinkedHashSet<>();
            if (senderIsAdmin) {
                targets.add(customerId);
                targets.addAll(adminIds);
            } else {
                targets.addAll(adminIds);
            }
            targets.remove(senderId);
            for (Long rid : targets) {
                Map<String, Object> copy = new HashMap<>(payload);
                copy.remove("eventId");
                copy.put("receiverId", rid);
                WebSocketSession s = ONLINE_USERS.get(rid);
                boolean online = s != null && s.isOpen();
                persistAndDeliver(null, new WsPayload(action.name(), copy), copy, rid, s, online, true);
            }
            return true;
        }

        return false;
    }

    /**
     * Routes WebRTC audio/video call signaling (CALL_OFFER, CALL_ANSWER, ICE_CANDIDATE, CALL_END, CALL_REJECTED)
     * from Website/API straight through the EXACT same WebSocket + FCM pipeline as Flutter-to-Flutter calls!
     */
    public boolean processExternalCallSignal(WsActionType action, Map<String, Object> payload) {
        if (action == null || payload == null || !isCallAction(action)) return false;
        Long receiverId = getLong(payload, "receiverId");
        if (receiverId == null || receiverId == 0L) return false;
        WebSocketSession receiver = ONLINE_USERS.get(receiverId);
        boolean online = receiver != null && receiver.isOpen();
        if (online) {
            boolean sent = sendSafe(receiver, toJson(new WsPayload(action.name(), payload)));
            if (!sent) {
                evictBrokenSession(receiverId, receiver);
                online = false;
            }
        }
        // Only send mobile FCM push for real positive Convo users (never ephemeral website guests).
        if (receiverId > 0) {
            fcmService.sendIfRequired(action, payload, online);
        }
        return true;
    }

    /**
     * Ultra-fast HTTP endpoint for notification Mark-as-Read / Reply yellow tick (`ACK_SEEN_NOTIFICATION`).
     */
    public boolean processExternalAckSeenNotification(Map<String, Object> body) {
        if (body == null) return false;
        Long ackUserId = getLong(body, "senderId");
        Long originalSenderId = getLong(body, "receiverId");
        String messageId = getString(body, "messageId");
        Long groupId = getLong(body, "groupId");
        Long workspaceId = getLong(body, "workspaceId");
        Long customerId = getLong(body, "customerId");
        if (ackUserId == null || ackUserId <= 0 || messageId == null || messageId.isBlank()) {
            return false;
        }

        String serverNow = Instant.now().toString();
        Map<String, Object> ackPayload = new LinkedHashMap<>();
        ackPayload.put("senderId", ackUserId);
        ackPayload.put("messageId", messageId);
        ackPayload.put("serverTimestamp", serverNow);
        ackPayload.put("timestamp", serverNow);
        if (groupId != null) ackPayload.put("groupId", groupId);
        if (workspaceId != null) ackPayload.put("workspaceId", workspaceId);
        if (customerId != null) ackPayload.put("customerId", customerId);

        if (workspaceId != null) {
            Set<Long> ackTargets = new LinkedHashSet<>(workspaceService.getAdminIds(workspaceId));
            if (originalSenderId != null && originalSenderId > 0) ackTargets.add(originalSenderId);
            ackTargets.remove(ackUserId);
            for (Long tid : ackTargets) {
                Map<String, Object> copy = new HashMap<>(ackPayload);
                copy.put("receiverId", tid);
                WebSocketSession ts = ONLINE_USERS.get(tid);
                boolean online = ts != null && ts.isOpen();
                persistAndDeliver(null, new WsPayload(WsActionType.ACK_SEEN_NOTIFICATION.name(), copy), copy, tid, ts, online, true);
            }
            return true;
        }

        if (groupId != null && (originalSenderId == null || originalSenderId <= 0)) {
            originalSenderId = tempService.findGroupMessageSenderId(null, groupId, messageId);
        }
        if (originalSenderId == null || originalSenderId <= 0 || originalSenderId.equals(ackUserId)) {
            return false;
        }
        ackPayload.put("receiverId", originalSenderId);
        WebSocketSession ts = ONLINE_USERS.get(originalSenderId);
        boolean online = ts != null && ts.isOpen();
        persistAndDeliver(null, new WsPayload(WsActionType.ACK_SEEN_NOTIFICATION.name(), ackPayload), ackPayload, originalSenderId, ts, online, true);
        return true;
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

    // ================= GUARANTEED STORE-AND-FORWARD (1-to-1) =================

    private void persistAndDeliver(
            WebSocketSession senderSession,
            WsPayload ws,
            Map<String, Object> payload,
            Long receiverId,
            WebSocketSession receiver,
            boolean receiverOnline,
            boolean allowFcm
    ) {
        Long senderId = getLong(payload, "senderId");
        if (senderId == null || receiverId == null) return;

        // Ephemeral website guest receivers (negative synthetic IDs) receive LIVE over WebSocket ONLY —
        // zero rows stored in temp_messages so the database stays razor-clean!
        if (receiverId < 0) {
            if (receiverOnline && receiver != null) {
                if (!sendSafe(receiver, toJson(ws))) {
                    evictBrokenSession(receiverId, receiver);
                }
            }
            return;
        }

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

        WsActionType action = WsActionType.valueOf(ws.getAction());

        // 1b. Immediately confirm server receipt to sender (1 grey tick like WhatsApp!)
        if (action == WsActionType.NEW_MESSAGE && senderSession != null && messageId != null && !messageId.isBlank()) {
            Map<String, Object> ackPayload = new LinkedHashMap<>();
            ackPayload.put("messageId", messageId);
            ackPayload.put("receiverId", receiverId);
            ackPayload.put("eventId", storedEventId);
            ackPayload.put("serverTimestamp", Instant.now().toString());
            sendSafe(senderSession, toJson(new WsPayload(WsActionType.ACK_SENT.name(), ackPayload)));
        }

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

        Map<String, Object> fcmPayload = new HashMap<>(payload);
        fcmPayload.put("eventId", storedEventId);

        if (!deliveredToSocket) {
            // Receiver WS is not connected — send FCM to wake background sync / notify.
            // DB record stays intact until mobile connects WS and sends ACK_EVENT!
            fcmService.sendIfRequired(action, fcmPayload, false);
        } else if (action == WsActionType.NEW_MESSAGE
                || action == WsActionType.WORKSPACE_MESSAGE
                || action == WsActionType.DELETE_MESSAGE
                || action == WsActionType.DELETE_CHAT
                || action == WsActionType.ADVANCE_PRIVACY
                || action == WsActionType.DISAPPEARING_TIMER
                || action == WsActionType.SCREENSHOT_TAKEN
                || action == WsActionType.WORKSPACE_SCREENSHOT_TAKEN
                || action == WsActionType.BLOCK_USER
                || action == WsActionType.UNBLOCK_USER) {
            // Watchdog for half-open/zombie mobile sockets:
            // If the client hasn't ACKed within 3s, fire FCM wake-up automatically!
            fcmFallbackScheduler.schedule(() -> {
                try {
                    if (tempService.isEventPending(receiverId, storedEventId)) {
                        log.debug(
                                "Unacked {} {} for user {} after 3s — sending FCM wake-up",
                                action,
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

    // ================= GUARANTEED STORE-ONCE-DELIVER-ALL (GROUPS) =================

    private void persistAndDeliverGroup(
            WebSocketSession senderSession,
            WsPayload ws,
            Map<String, Object> payload,
            Long groupId,
            Long senderId,
            List<Long> recipients
    ) {
        WsActionType action = WsActionType.valueOf(ws.getAction());
        String messageId = getString(payload, "messageId");

        if (recipients.isEmpty()) {
            // Solo group: still confirm server receipt so sender gets 1 grey tick.
            if (action == WsActionType.GROUP_MESSAGE && senderSession != null && messageId != null && !messageId.isBlank()) {
                Map<String, Object> ackPayload = new LinkedHashMap<>();
                ackPayload.put("messageId", messageId);
                ackPayload.put("groupId", groupId);
                ackPayload.put("recipientIds", List.of());
                ackPayload.put("serverTimestamp", Instant.now().toString());
                sendSafe(senderSession, toJson(new WsPayload(WsActionType.ACK_SENT.name(), ackPayload)));
            }
            return;
        }

        String existingEventId = getString(payload, "eventId");
        String eventId = (existingEventId != null && !existingEventId.isBlank())
                ? existingEventId
                : UUID.randomUUID().toString();
        payload.put("eventId", eventId);
        payload.put("groupId", groupId);
        ws.setPayload(payload);

        String json = toJson(ws);

        TempMessageEntity entity = new TempMessageEntity();
        entity.setEventId(eventId);
        entity.setAction(ws.getAction());
        entity.setMessageId(messageId);
        entity.setSenderId(senderId);
        entity.setReceiverId(null); // group message stored ONCE under groupId
        entity.setGroupId(groupId);
        entity.setPayloadJson(json);
        entity.setCreatedAt(LocalDateTime.now());

        // 1. PERSIST ONE row in temp_messages + delivery rows per member
        TempMessageEntity stored = tempService.saveGroupEvent(entity, recipients);
        String storedEventId = stored.getEventId();
        String storedJson = stored.getPayloadJson();

        // 1b. Immediately confirm server receipt to sender (1 grey tick like WhatsApp!)
        if (action == WsActionType.GROUP_MESSAGE && senderSession != null && messageId != null && !messageId.isBlank()) {
            Map<String, Object> ackPayload = new LinkedHashMap<>();
            ackPayload.put("messageId", messageId);
            ackPayload.put("groupId", groupId);
            ackPayload.put("eventId", storedEventId);
            ackPayload.put("recipientIds", recipients);
            ackPayload.put("serverTimestamp", Instant.now().toString());
            sendSafe(senderSession, toJson(new WsPayload(WsActionType.ACK_SENT.name(), ackPayload)));
        }

        // 2. Deliver to every member (live WS if online, else FCM wake-up).
        // Parent row stays in temp_messages until EVERY member sends ACK_GROUP_EVENT!
        for (Long recipientId : recipients) {
            WebSocketSession target = ONLINE_USERS.get(recipientId);
            boolean online = target != null && target.isOpen();
            boolean deliveredToSocket = false;
            if (online) {
                deliveredToSocket = sendSafe(target, storedJson);
                if (!deliveredToSocket) {
                    evictBrokenSession(recipientId, target);
                }
            }

            Map<String, Object> fcmPayload = new HashMap<>(payload);
            fcmPayload.put("receiverId", recipientId);
            fcmPayload.put("eventId", storedEventId);

            if (!deliveredToSocket) {
                fcmService.sendIfRequired(action, fcmPayload, false);
            } else if (action == WsActionType.GROUP_MESSAGE
                    || action == WsActionType.GROUP_SCREENSHOT_TAKEN) {
                fcmFallbackScheduler.schedule(() -> {
                    try {
                        if (tempService.isGroupEventPendingForUser(recipientId, storedEventId)) {
                            fcmService.sendIfRequired(action, fcmPayload, false);
                        }
                    } catch (Exception e) {
                        log.debug("Group FCM fallback error: {}", e.getMessage());
                    }
                }, 3, TimeUnit.SECONDS);
            }
        }
        tempService.markAttempted(stored.getId());
    }

    private void replayPending(Long userId, WebSocketSession session) {
        List<TempMessageEntity> directPending = tempService.getPendingForUser(userId);
        for (TempMessageEntity m : directPending) {
            if (!session.isOpen()) return;
            if (sendSafe(session, m.getPayloadJson())) {
                tempService.markAttempted(m.getId());
            } else {
                return;
            }
        }

        List<TempMessageEntity> groupPending = tempService.getPendingGroupEventsForUser(userId);
        for (TempMessageEntity m : groupPending) {
            if (!session.isOpen()) return;
            if (sendSafe(session, m.getPayloadJson())) {
                tempService.markAttempted(m.getId());
            } else {
                return;
            }
        }
    }

    private void evictBrokenSession(Long userId, WebSocketSession session) {
        if (userId != null && ONLINE_USERS.remove(userId, session)) {
            lastSeenService.updateLastSeen(userId);
        }
        closeQuietly(session, CloseStatus.GOING_AWAY);
    }

    // ================= ACTION CLASSIFICATION HELPERS =================

    private boolean isWorkspaceGuaranteedAction(WsActionType action) {
        return action == WsActionType.WORKSPACE_MESSAGE
                || action == WsActionType.WORKSPACE_EDIT_MESSAGE
                || action == WsActionType.WORKSPACE_DELETE_MESSAGE
                || action == WsActionType.WORKSPACE_REACTION
                || action == WsActionType.WORKSPACE_SCREENSHOT_TAKEN;
    }

    private boolean isGroupGuaranteedAction(WsActionType action) {
        return action == WsActionType.GROUP_MESSAGE
                || action == WsActionType.GROUP_EDIT_MESSAGE
                || action == WsActionType.GROUP_DELETE_MESSAGE
                || action == WsActionType.GROUP_REACTION
                || action == WsActionType.GROUP_EVENT
                || action == WsActionType.GROUP_SCREENSHOT_TAKEN;
    }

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
            Object verified = session.getAttributes().get("verifiedUserId");
            if (verified instanceof Long l) return l;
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

    private List<Long> getLongList(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof List<?> list)) return List.of();
        List<Long> out = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item == null) continue;
            try {
                out.add(Long.valueOf(item.toString()));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }
}
