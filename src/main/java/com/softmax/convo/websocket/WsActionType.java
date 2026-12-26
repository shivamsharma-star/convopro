package com.softmax.convo.websocket;

public enum WsActionType {

    // ===================== CHAT =====================
    NEW_MESSAGE,      // new message send A -> B
    EDIT_MESSAGE,     // user edits a message
    DELETE_MESSAGE,   // delete for everyone
    DELETE_CHAT,      // delete chat on both devices
    REACTION,         // normal reaction on message
    LIVE_REACTION,    // live AI/manual floating reaction
    TYPING,           // typing indicator
    ACK_DELIVERED,    // receiver persisted message (1 tick in new UI)
    ACK_SEEN,         // receiver read message (2 ticks in new UI)
    ACK_EVENT,        // receiver explicitly persisted a guaranteed WS envelope (deletes from temp_messages)
    SYNC_PENDING,     // client requests replay of unacked temp_messages
    PING,             // keepalive ping
    PONG,             // keepalive pong

    // ===================== PRESENCE =====================
    USER_ONLINE,
    USER_OFFLINE,

    // ===================== CALLING / WEBRTC SIGNALING =====================
    CALL_OFFER,       // A -> B : offer SDP
    CALL_ANSWER,      // B -> A : answer SDP
    CALL_ICE,         // A <-> B : ICE candidates
    CALL_RINGING,     // B side ringing started
    CALL_ACCEPTED,    // B accepted the call
    CALL_REJECTED,    // B rejected the call
    CALL_ENDED,       // call ended by anyone
    CALL_MISSED,      // timeout no answer
    CALL_BUSY         // user already in another call
}
