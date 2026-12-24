package com.softmax.convo.service;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import com.softmax.convo.model.UserDevice;
import com.softmax.convo.websocket.WsActionType;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class FcmService {

    private final UserDeviceService userDeviceService;

    public FcmService(UserDeviceService userDeviceService) {
        this.userDeviceService = userDeviceService;
    }

    public void sendIfRequired(
            WsActionType action,
            Map<String, Object> payload,
            boolean receiverOnline
    ) {

        // 🔒 SAFE extraction
        Long receiverId = getLong(payload, "receiverId");
        if (receiverId == null) return;

        String senderName = getString(payload, "senderName");
        String messageText = getString(payload, "text");

        if (senderName == null) senderName = "Someone";

        // 🔥 message preview (max 40 chars)
        if (messageText != null && messageText.length() > 40) {
            messageText = messageText.substring(0, 40) + "...";
        }

        // 🔥 get ALL active devices of receiver
        List<UserDevice> devices =
                userDeviceService.getActiveDevices(receiverId);

        if (devices == null || devices.isEmpty()) {
            return;
        }

        // ================= PRESENCE EVENTS =================
        // USER_ONLINE / USER_OFFLINE => generally no need to send FCM
        if (action == WsActionType.USER_ONLINE || action == WsActionType.USER_OFFLINE) {
            return;
        }

        // ================= LIVE EVENTS =================
        if (action == WsActionType.TYPING
                || action == WsActionType.LIVE_REACTION) {

            for (UserDevice device : devices) {
                sendSilent(device.getFcmToken(), action.name());
            }
            return;
        }

        // ================= CALLING EVENTS =================
        // Call offer must ring even if app is killed / WS not connected
        if (isCallAction(action)) {

            for (UserDevice device : devices) {

                // Only CALL_OFFER should show full notification/ring UI
                if (action == WsActionType.CALL_OFFER) {

                    String callId = getString(payload, "callId");
                    String callType = getString(payload, "callType"); // audio/video

                    // FCM should contain only callId (NOT SDP)
                    sendCallIncoming(
                            device.getFcmToken(),
                            senderName,
                            callType != null ? callType : "call",
                            callId
                    );

                } else {
                    // other call signals -> silent data (optional)
                    sendCallSilent(device.getFcmToken(), action.name(), payload);
                }
            }

            return;
        }

        // ================= GUARANTEED EVENTS =================
        if (!receiverOnline) {

            for (UserDevice device : devices) {

                switch (action) {

                    case NEW_MESSAGE -> {
                        String body = messageText != null
                                ? messageText
                                : "New message received";
                        send(
                                device.getFcmToken(),
                                senderName,
                                body
                        );
                    }

                    case DELETE_MESSAGE ->
                            send(device.getFcmToken(),
                                    "Convo",
                                    senderName + " deleted a message");

                    case DELETE_CHAT ->
                            send(device.getFcmToken(),
                                    "Convo",
                                    senderName + " deleted the chat");

                    case REACTION ->
                            send(device.getFcmToken(),
                                    "Convo",
                                    senderName + " reacted to a message");

                    // ACKs → no FCM
                }
            }
        }
    }

    // ================= HELPERS =================

    private void send(String token, String title, String body) {
        try {
            Message message = Message.builder()
                    .setToken(token)
                    .setNotification(
                            Notification.builder()
                                    .setTitle(title)
                                    .setBody(body)
                                    .build()
                    )
                    .build();

            FirebaseMessaging.getInstance().send(message);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void sendSilent(String token, String type) {
        try {
            Message message = Message.builder()
                    .setToken(token)
                    .putData("type", type)
                    .build();

            FirebaseMessaging.getInstance().send(message);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Incoming call push (high priority data + optional notification title/body)
     * Flutter side: use flutter_callkit_incoming to show ringing screen
     */
    private void sendCallIncoming(
            String token,
            String callerName,
            String callType,
            String callId
    ) {
        try {
            Message.Builder b = Message.builder()
                    .setToken(token)
                    .putData("type", "INCOMING_CALL")
                    .putData("action", WsActionType.CALL_OFFER.name())
                    .putData("callId", callId == null ? "" : callId)
                    .putData("callerName", callerName == null ? "Someone" : callerName)
                    .putData("callType", callType == null ? "call" : callType)
                    // High priority is important for ringing
                    .setAndroidConfig(
                            AndroidConfig.builder()
                                    .setPriority(AndroidConfig.Priority.HIGH)
                                    .build()
                    );

            // Optional visible notification (some phones need it)
            // You can keep it silent only, but safe to keep small notification
            b.setNotification(
                    Notification.builder()
                            .setTitle(callerName)
                            .setBody("Incoming " + callType)
                            .build()
            );

            FirebaseMessaging.getInstance().send(b.build());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Silent call signalling updates
     */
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

            // Optional: pass callId if present
            String callId = getString(payload, "callId");
            if (callId != null) {
                b.putData("callId", callId);
            }

            FirebaseMessaging.getInstance().send(b.build());
        } catch (Exception e) {
            e.printStackTrace();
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

    // ================= SAFE GETTERS =================

    private Long getLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        return Long.valueOf(v.toString());
    }

    private String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }
}






//package com.softmax.convo.service;
//
//import com.google.firebase.messaging.FirebaseMessaging;
//import com.google.firebase.messaging.Message;
//import com.google.firebase.messaging.Notification;
//import com.softmax.convo.model.UserDevice;
//import com.softmax.convo.websocket.WsActionType;
//import org.springframework.stereotype.Service;
//
//import java.util.List;
//import java.util.Map;
//
//@Service
//public class FcmService {
//
//    private final UserDeviceService userDeviceService;
//
//    public FcmService(UserDeviceService userDeviceService) {
//        this.userDeviceService = userDeviceService;
//    }
//
//    public void sendIfRequired(
//            WsActionType action,
//            Map<String, Object> payload,
//            boolean receiverOnline
//    ) {
//
//        // 🔒 SAFE extraction
//        Long receiverId = getLong(payload, "receiverId");
//        if (receiverId == null) return;
//
//        String senderName = getString(payload, "senderName");
//        String messageText = getString(payload, "text");
//
//        if (senderName == null) senderName = "Someone";
//
//        // 🔥 message preview (max 40 chars)
//        if (messageText != null && messageText.length() > 40) {
//            messageText = messageText.substring(0, 40) + "...";
//        }
//
//        // 🔥 get ALL active devices of receiver
//        List<UserDevice> devices =
//                userDeviceService.getActiveDevices(receiverId);
//
//        if (devices == null || devices.isEmpty()) {
//            return;
//        }
//
//        // ================= LIVE EVENTS =================
//        if (action == WsActionType.TYPING
//                || action == WsActionType.LIVE_REACTION) {
//
//            for (UserDevice device : devices) {
//                sendSilent(device.getFcmToken(), action.name());
//            }
//            return;
//        }
//
//        // ================= GUARANTEED EVENTS =================
//        if (!receiverOnline) {
//
//            for (UserDevice device : devices) {
//
//                switch (action) {
//
//                    case NEW_MESSAGE -> {
//                        String body = messageText != null
//                                ? messageText
//                                : "New message received";
//                        send(
//                                device.getFcmToken(),
//                                senderName,
//                                body
//                        );
//                    }
//
//                    case DELETE_MESSAGE ->
//                            send(device.getFcmToken(),
//                                    "Convo",
//                                    senderName + " deleted a message");
//
//                    case DELETE_CHAT ->
//                            send(device.getFcmToken(),
//                                    "Convo",
//                                    senderName + " deleted the chat");
//
//                    case REACTION ->
//                            send(device.getFcmToken(),
//                                    "Convo",
//                                    senderName + " reacted to a message");
//
//                    // ACKs → no FCM
//                }
//            }
//        }
//    }
//
//    // ================= HELPERS =================
//
//    private void send(String token, String title, String body) {
//        try {
//            Message message = Message.builder()
//                    .setToken(token)
//                    .setNotification(
//                            Notification.builder()
//                                    .setTitle(title)
//                                    .setBody(body)
//                                    .build()
//                    )
//                    .build();
//
//            FirebaseMessaging.getInstance().send(message);
//        } catch (Exception e) {
//            e.printStackTrace();
//        }
//    }
//
//    private void sendSilent(String token, String type) {
//        try {
//            Message message = Message.builder()
//                    .setToken(token)
//                    .putData("type", type)
//                    .build();
//
//            FirebaseMessaging.getInstance().send(message);
//        } catch (Exception e) {
//            e.printStackTrace();
//        }
//    }
//
//    // ================= SAFE GETTERS =================
//
//    private Long getLong(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null) return null;
//        return Long.valueOf(v.toString());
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
////package com.softmax.convo.service;
////
////import com.google.firebase.messaging.FirebaseMessaging;
////import com.google.firebase.messaging.Message;
////import com.google.firebase.messaging.Notification;
////import com.softmax.convo.model.UserDevice;
////import com.softmax.convo.websocket.WsActionType;
////import org.springframework.stereotype.Service;
////
////import java.util.List;
////import java.util.Map;
////
////@Service
////public class FcmService {
////
////    private final UserDeviceService userDeviceService;
////
////    public FcmService(UserDeviceService userDeviceService) {
////        this.userDeviceService = userDeviceService;
////    }
////
////    public void sendIfRequired(
////            WsActionType action,
////            Map<String, Object> payload,
////            boolean receiverOnline
////    ) {
////
////        Long receiverId =
////                Long.valueOf(payload.get("receiverId").toString());
////
////        // 🔥 get ALL active devices of receiver
////        List<UserDevice> devices =
////                userDeviceService.getActiveDevices(receiverId);
////
////        if (devices == null || devices.isEmpty()) {
////            return;
////        }
////
////        // ================= LIVE EVENTS =================
////        if (action == WsActionType.TYPING
////                || action == WsActionType.LIVE_REACTION) {
////
////            for (UserDevice device : devices) {
////                sendSilent(device.getFcmToken(), action.name());
////            }
////            return;
////        }
////
////        // ================= GUARANTEED EVENTS =================
////        if (!receiverOnline) {
////
////            for (UserDevice device : devices) {
////
////                if (action == WsActionType.NEW_MESSAGE) {
////                    send(device.getFcmToken(), "New Message");
////
////                } else if (action == WsActionType.DELETE_MESSAGE) {
////                    send(device.getFcmToken(), "Message Deleted");
////
////                } else if (action == WsActionType.DELETE_CHAT) {
////                    send(device.getFcmToken(), "Chat Deleted");
////
////                } else if (action == WsActionType.REACTION) {
////                    send(device.getFcmToken(), "New reaction ");
////                }
////                // DELIVERED / SEEN → no FCM
////            }
////        }
////    }
////
////    // ================= HELPERS =================
////
////    private void send(String token, String body) {
////        try {
////            Message message = Message.builder()
////                    .setToken(token)
////                    .setNotification(
////                            Notification.builder()
////                                    .setTitle("Convo")
////                                    .setBody(body)
////                                    .build()
////                    )
////                    .build();
////
////            FirebaseMessaging.getInstance().send(message);
////        } catch (Exception e) {
////            e.printStackTrace();
////        }
////    }
////
////    private void sendSilent(String token, String type) {
////        try {
////            Message message = Message.builder()
////                    .setToken(token)
////                    .putData("type", type)
////                    .build();
////
////            FirebaseMessaging.getInstance().send(message);
////        } catch (Exception e) {
////            e.printStackTrace();
////        }
////    }
////}
