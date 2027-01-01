package com.softmax.convo.service;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import com.softmax.convo.model.UserDevice;
import com.softmax.convo.websocket.WsActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class FcmService {

    private static final Logger log = LoggerFactory.getLogger(FcmService.class);
    private static final long CALL_PUSH_DEDUP_MS = 30_000L;

    private final UserDeviceService userDeviceService;
    private final ConcurrentHashMap<String, Long> recentCallOfferPushMs = new ConcurrentHashMap<>();

    public FcmService(UserDeviceService userDeviceService) {
        this.userDeviceService = userDeviceService;
    }

    public void sendIfRequired(
            WsActionType action,
            Map<String, Object> payload,
            boolean receiverOnline
    ) {
        Long receiverId = getLong(payload, "receiverId");
        if (receiverId == null) return;

        String senderName = getString(payload, "senderName");
        String senderId = getString(payload, "senderId");
        String senderUsername = getString(payload, "senderUsername");
        String messageId = getString(payload, "messageId");
        String eventId = getString(payload, "eventId");
        String messageText = getString(payload, "text");

        if (senderName == null || senderName.isBlank()) senderName = "Someone";

        // Message preview (max 60 chars)
        String preview = messageText;
        if (preview != null && preview.length() > 60) {
            preview = preview.substring(0, 60) + "...";
        }

        List<UserDevice> devices = userDeviceService.getActiveDevices(receiverId);
        if (devices == null || devices.isEmpty()) return;

        // ================= PRESENCE & LIVE EVENTS =================
        if (action == WsActionType.USER_ONLINE
                || action == WsActionType.USER_OFFLINE
                || action == WsActionType.PRESENCE_QUERY
                || action == WsActionType.PRESENCE_SNAPSHOT
                || action == WsActionType.TYPING
                || action == WsActionType.GROUP_TYPING
                || action == WsActionType.ACK_GROUP_EVENT
                || action == WsActionType.LIVE_REACTION) {
            return;
        }

        // ================= CALLING EVENTS =================
        if (isCallAction(action)) {
            if (action == WsActionType.CALL_OFFER) {
                String callId = getString(payload, "callId");
                String callType = getString(payload, "callType");
                long now = System.currentTimeMillis();
                // Prune expired dedup keys occasionally.
                recentCallOfferPushMs.entrySet().removeIf(e -> now - e.getValue() > CALL_PUSH_DEDUP_MS);
                // Prevent the caller's 4-second SDP retry loop from blasting repeated
                // FCM INCOMING_CALL pushes (which caused repeated ringing during calls!).
                if (callId != null && !callId.isBlank()) {
                    Long prev = recentCallOfferPushMs.putIfAbsent(callId, now);
                    if (prev != null && (now - prev) < CALL_PUSH_DEDUP_MS) {
                        return;
                    }
                }
                // If receiver already has a live foreground WebSocket, WS delivers CALL_OFFER
                // immediately — don't fire a competing outside FCM call notification!
                if (receiverOnline) {
                    return;
                }
                for (UserDevice device : devices) {
                    sendCallIncoming(
                            device.getFcmToken(),
                            senderName,
                            senderId,
                            senderUsername,
                            getString(payload, "senderPhotoUrl"),
                            getString(payload, "workspaceId"),
                            getString(payload, "workspaceName"),
                            getString(payload, "workspacePhotoUrl"),
                            Boolean.TRUE.equals(payload.get("fromWorkspaceAdmin")),
                            callType != null ? callType : "audio",
                            callId
                    );
                }
                return;
            }
            if (action == WsActionType.CALL_ENDED
                    || action == WsActionType.CALL_REJECTED
                    || action == WsActionType.CALL_MISSED
                    || action == WsActionType.CALL_BUSY
                    || action == WsActionType.CALL_ACCEPTED) {
                String callId = getString(payload, "callId");
                if (callId != null && !callId.isBlank()) {
                    recentCallOfferPushMs.remove(callId);
                }
            }
            for (UserDevice device : devices) {
                if (action == WsActionType.CALL_MISSED && !receiverOnline) {
                    sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            "Missed " + (getString(payload, "callType") != null
                                    ? getString(payload, "callType") : "voice") + " call",
                            true
                    );
                } else if (!receiverOnline) {
                    sendCallSilent(device.getFcmToken(), action.name(), payload);
                }
            }
            return;
        }

        // ================= GUARANTEED EVENTS =================
        // IMPORTANT: FCM only notifies / wakes the device to connect WS and pull
        // pending events from temp_messages. Backend NEVER deletes messages on FCM ACK!
        if (!receiverOnline) {
            String groupId = getString(payload, "groupId");
            String groupName = getString(payload, "groupName");
            for (UserDevice device : devices) {
                switch (action) {
                    case NEW_MESSAGE -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            preview != null && !preview.isBlank() ? preview : "New message",
                            true
                    );
                    case EDIT_MESSAGE -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            null,
                            false
                    );
                    case DELETE_MESSAGE -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            senderName + " deleted a message",
                            true
                    );
                    case DELETE_CHAT -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            senderName + " deleted the chat",
                            true
                    );
                    case ADVANCE_PRIVACY, DISAPPEARING_TIMER, BLOCK_USER, UNBLOCK_USER -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            null,
                            false
                    );
                    case SCREENSHOT_TAKEN -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            senderName + " took a screenshot",
                            true
                    );
                    case GROUP_SCREENSHOT_TAKEN -> {
                        String title = (groupName != null && !groupName.isBlank())
                                ? groupName
                                : "Group";
                        sendSyncPush(
                                device,
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                groupId,
                                title,
                                senderName + " took a screenshot",
                                true
                        );
                    }
                    case GROUP_MESSAGE -> {
                        String title = (groupName != null && !groupName.isBlank())
                                ? groupName
                                : "Group";
                        String body = senderName + ": " + (preview != null && !preview.isBlank() ? preview : "New message");
                        sendSyncPush(
                                device,
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                groupId,
                                title,
                                body,
                                true
                        );
                    }
                    case WORKSPACE_MESSAGE -> {
                        String wsName = getString(payload, "workspaceName");
                        String title = (wsName != null && !wsName.isBlank()) ? wsName : senderName;
                        boolean fromAdmin = Boolean.TRUE.equals(payload.get("fromAdmin"));
                        String body = fromAdmin
                                ? (preview != null && !preview.isBlank() ? preview : "New message")
                                : senderName + ": " + (preview != null && !preview.isBlank() ? preview : "New message");
                        sendSyncPush(
                                device,
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                null,
                                wsName,
                                getString(payload, "workspaceId"),
                                getString(payload, "customerId"),
                                fromAdmin,
                                body,
                                true
                        );
                    }
                    case WORKSPACE_SCREENSHOT_TAKEN -> {
                        String wsName = getString(payload, "workspaceName");
                        String title = (wsName != null && !wsName.isBlank()) ? wsName : senderName;
                        sendSyncPush(
                                device,
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                null,
                                wsName,
                                getString(payload, "workspaceId"),
                                getString(payload, "customerId"),
                                Boolean.TRUE.equals(payload.get("fromAdmin")),
                                senderName + " took a screenshot",
                                true
                        );
                    }
                    case WORKSPACE_EDIT_MESSAGE, WORKSPACE_DELETE_MESSAGE, WORKSPACE_REACTION, WORKSPACE_EVENT -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            getString(payload, "workspaceName"),
                            getString(payload, "workspaceId"),
                            getString(payload, "customerId"),
                            Boolean.TRUE.equals(payload.get("fromAdmin")),
                            null,
                            false
                    );
                    case GROUP_EDIT_MESSAGE, GROUP_DELETE_MESSAGE, GROUP_REACTION, GROUP_EVENT -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            groupId,
                            groupName,
                            null,
                            false
                    );
                    case REACTION -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            null,
                            senderName + " reacted to a message",
                            true
                    );
                    case ACK_DELIVERED, ACK_SEEN_NOTIFICATION, ACK_SEEN -> sendSyncPush(
                            device,
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            groupId,
                            groupName,
                            getString(payload, "workspaceId"),
                            getString(payload, "customerId"),
                            false,
                            null,
                            false
                    );
                    default -> {
                        // Other control frames do not need FCM
                    }
                }
            }
        }
    }

    // ================= HELPERS =================

    private void sendSyncPush(
            UserDevice device,
            String action,
            String eventId,
            String messageId,
            String senderId,
            String senderName,
            String groupId,
            String groupName,
            String body,
            boolean showNotification
    ) {
        sendSyncPush(
                device, action, eventId, messageId, senderId, senderName,
                groupId, groupName, null, null, false, body, showNotification
        );
    }

    private void sendSyncPush(
            UserDevice device,
            String action,
            String eventId,
            String messageId,
            String senderId,
            String senderName,
            String groupId,
            String groupName,
            String workspaceId,
            String customerId,
            boolean fromAdmin,
            String body,
            boolean showNotification
    ) {
        try {
            String token = device.getFcmToken();
            boolean isAndroid = device.getPlatform() == null
                    || device.getPlatform().isBlank()
                    || "android".equalsIgnoreCase(device.getPlatform());

            Message.Builder builder = Message.builder()
                    .setToken(token)
                    .putData("type", "SYNC_PENDING")
                    .putData("action", action)
                    .putData("eventId", eventId == null ? "" : eventId)
                    .putData("messageId", messageId == null ? "" : messageId)
                    .putData("senderId", senderId == null ? "" : senderId)
                    .putData("senderName", senderName == null ? "Someone" : senderName)
                    .putData("groupId", groupId == null ? "" : groupId)
                    .putData("groupName", groupName == null ? "" : groupName)
                    .putData("workspaceId", workspaceId == null ? "" : workspaceId)
                    .putData("customerId", customerId == null ? "" : customerId)
                    .putData("fromAdmin", fromAdmin ? "true" : "false")
                    .putData("title", senderName != null ? senderName : "Convo")
                    .putData("body", body == null ? "" : body)
                    .putData("showNotification", showNotification ? "true" : "false")
                    .setAndroidConfig(
                            AndroidConfig.builder()
                                    .setPriority(AndroidConfig.Priority.HIGH)
                                    .setTtl(14L * 24L * 60L * 60L * 1000L) // 14 days so sleeping devices always wake
                                    .build()
                    );

            // On Android, send HIGH-PRIORITY DATA-ONLY pushes so Flutter's background
            // handler ALWAYS executes (even when killed/backgrounded), persists the
            // message locally, sends ACK_DELIVERED (double tick like WhatsApp!), and
            // displays the clean local notification with zero duplicates.
            if (!isAndroid && showNotification && body != null && !body.isBlank()) {
                builder.setNotification(
                        Notification.builder()
                                .setTitle(senderName != null ? senderName : "Convo")
                                .setBody(body)
                                .build()
                );
            }

            FirebaseMessaging.getInstance().send(builder.build());
        } catch (Exception e) {
            log.warn("FCM sync push failed: {}", e.getMessage());
        }
    }

    private void sendCallIncoming(
            String token,
            String callerName,
            String senderId,
            String senderUsername,
            String senderPhotoUrl,
            String workspaceId,
            String workspaceName,
            String workspacePhotoUrl,
            boolean fromWorkspaceAdmin,
            String callType,
            String callId
    ) {
        try {
            String displayCaller = callerName == null ? "Someone" : callerName;
            if (workspaceName != null && !workspaceName.isBlank()) {
                displayCaller = fromWorkspaceAdmin
                        ? workspaceName
                        : displayCaller + " • " + workspaceName;
            }
            // Data-only high-priority push wakes Flutter background handler
            // which renders full-screen insistent call notification + rings immediately
            // over lock screen and all other apps.
            Message message = Message.builder()
                    .setToken(token)
                    .putData("type", "INCOMING_CALL")
                    .putData("action", WsActionType.CALL_OFFER.name())
                    .putData("callId", callId == null ? "" : callId)
                    .putData("senderId", senderId == null ? "" : senderId)
                    .putData("senderUsername", senderUsername == null ? "" : senderUsername)
                    .putData("senderPhotoUrl", senderPhotoUrl == null ? "" : senderPhotoUrl)
                    .putData("workspaceId", workspaceId == null ? "" : workspaceId)
                    .putData("workspaceName", workspaceName == null ? "" : workspaceName)
                    .putData("workspacePhotoUrl", workspacePhotoUrl == null ? "" : workspacePhotoUrl)
                    .putData("fromWorkspaceAdmin", fromWorkspaceAdmin ? "true" : "false")
                    .putData("callerName", displayCaller)
                    .putData("rawCallerName", callerName == null ? "Someone" : callerName)
                    .putData("callType", callType == null ? "audio" : callType)
                    .setAndroidConfig(
                            AndroidConfig.builder()
                                    .setPriority(AndroidConfig.Priority.HIGH)
                                    .setTtl(45_000L)
                                    .build()
                    )
                    .build();

            FirebaseMessaging.getInstance().send(message);
        } catch (Exception e) {
            log.warn("FCM incoming call push failed: {}", e.getMessage());
        }
    }

    private void sendCallSilent(
            String token,
            String action,
            Map<String, Object> payload
    ) {
        try {
            Message.Builder b = Message.builder()
                    .setToken(token)
                    .putData("type", "CALL_SIGNAL")
                    .putData("action", action)
                    .setAndroidConfig(
                            AndroidConfig.builder()
                                    .setPriority(AndroidConfig.Priority.HIGH)
                                    .setTtl(45_000L)
                                    .build()
                    );

            String callId = getString(payload, "callId");
            if (callId != null) {
                b.putData("callId", callId);
            }

            FirebaseMessaging.getInstance().send(b.build());
        } catch (Exception e) {
            log.warn("FCM call signal push failed: {}", e.getMessage());
        }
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
