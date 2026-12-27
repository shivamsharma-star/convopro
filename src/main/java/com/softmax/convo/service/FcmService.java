package com.softmax.convo.service;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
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

@Service
public class FcmService {

    private static final Logger log = LoggerFactory.getLogger(FcmService.class);

    private final UserDeviceService userDeviceService;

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
            for (UserDevice device : devices) {
                if (action == WsActionType.CALL_OFFER) {
                    String callId = getString(payload, "callId");
                    String callType = getString(payload, "callType");
                    sendCallIncoming(
                            device.getFcmToken(),
                            senderName,
                            senderId,
                            senderUsername,
                            callType != null ? callType : "audio",
                            callId
                    );
                } else if (action == WsActionType.CALL_MISSED && !receiverOnline) {
                    sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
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
            for (UserDevice device : devices) {
                switch (action) {
                    case NEW_MESSAGE -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            preview != null && !preview.isBlank() ? preview : "New message",
                            true
                    );
                    case EDIT_MESSAGE -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            false
                    );
                    case DELETE_MESSAGE -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            senderName + " deleted a message",
                            true
                    );
                    case DELETE_CHAT -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            senderName + " deleted the chat",
                            true
                    );
                    case ADVANCE_PRIVACY, DISAPPEARING_TIMER, BLOCK_USER, UNBLOCK_USER -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            false
                    );
                    case SCREENSHOT_TAKEN -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            senderName + " took a screenshot",
                            true
                    );
                    case GROUP_SCREENSHOT_TAKEN -> {
                        String groupName = getString(payload, "groupName");
                        String title = (groupName != null && !groupName.isBlank())
                                ? groupName
                                : "Group";
                        sendSyncPush(
                                device.getFcmToken(),
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                senderName + " took a screenshot",
                                true
                        );
                    }
                    case GROUP_MESSAGE -> {
                        String groupName = getString(payload, "groupName");
                        String title = (groupName != null && !groupName.isBlank())
                                ? groupName
                                : "Group";
                        String body = senderName + ": " + (preview != null && !preview.isBlank() ? preview : "New message");
                        sendSyncPush(
                                device.getFcmToken(),
                                action.name(),
                                eventId,
                                messageId,
                                senderId,
                                title,
                                body,
                                true
                        );
                    }
                    case GROUP_EDIT_MESSAGE, GROUP_DELETE_MESSAGE, GROUP_REACTION, GROUP_EVENT -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            null,
                            false
                    );
                    case REACTION -> sendSyncPush(
                            device.getFcmToken(),
                            action.name(),
                            eventId,
                            messageId,
                            senderId,
                            senderName,
                            senderName + " reacted to a message",
                            true
                    );
                    default -> {
                        // ACKs do not need FCM
                    }
                }
            }
        }
    }

    // ================= HELPERS =================

    private void sendSyncPush(
            String token,
            String action,
            String eventId,
            String messageId,
            String senderId,
            String senderName,
            String body,
            boolean showNotification
    ) {
        try {
            Message.Builder builder = Message.builder()
                    .setToken(token)
                    .putData("type", "SYNC_PENDING")
                    .putData("action", action)
                    .putData("eventId", eventId == null ? "" : eventId)
                    .putData("messageId", messageId == null ? "" : messageId)
                    .putData("senderId", senderId == null ? "" : senderId)
                    .putData("senderName", senderName == null ? "Someone" : senderName)
                    .setAndroidConfig(
                            AndroidConfig.builder()
                                    .setPriority(AndroidConfig.Priority.HIGH)
                                    .build()
                    );

            if (showNotification && body != null && !body.isBlank()) {
                builder.setNotification(
                        Notification.builder()
                                .setTitle(senderName != null ? senderName : "Convo")
                                .setBody(body)
                                .build()
                ).setAndroidConfig(
                        AndroidConfig.builder()
                                .setPriority(AndroidConfig.Priority.HIGH)
                                .setNotification(
                                        AndroidNotification.builder()
                                                .setChannelId("convo_messages")
                                                .build()
                                )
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
            String callType,
            String callId
    ) {
        try {
            // Data-only high-priority push wakes Flutter background handler
            // which renders full-screen call notification + rings immediately
            // without duplicate OS notifications.
            Message message = Message.builder()
                    .setToken(token)
                    .putData("type", "INCOMING_CALL")
                    .putData("action", WsActionType.CALL_OFFER.name())
                    .putData("callId", callId == null ? "" : callId)
                    .putData("senderId", senderId == null ? "" : senderId)
                    .putData("senderUsername", senderUsername == null ? "" : senderUsername)
                    .putData("callerName", callerName == null ? "Someone" : callerName)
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
