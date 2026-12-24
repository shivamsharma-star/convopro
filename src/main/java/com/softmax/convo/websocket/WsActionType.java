package com.softmax.convo.websocket;

public enum WsActionType {

    // ===================== CHAT =====================
    NEW_MESSAGE,
    EDIT_MESSAGE,
    DELETE_MESSAGE,
    DELETE_CHAT,
    REACTION,
    LIVE_REACTION,
    TYPING,
    ACK_DELIVERED,
    ACK_SEEN,

    // ===================== PRESENCE =====================
    USER_ONLINE,
    USER_OFFLINE,

    // ===================== CALLING / WEBRTC SIGNALING =====================
    CALL_OFFER,        // A -> B : offer SDP
    CALL_ANSWER,       // B -> A : answer SDP
    CALL_ICE,          // A <-> B : ICE candidates
    CALL_RINGING,      // B side ringing started
    CALL_ACCEPTED,     // B accepted the call
    CALL_REJECTED,     // B rejected the call
    CALL_ENDED,        // call ended by anyone
    CALL_MISSED,       // timeout no answer
    CALL_BUSY          // user already in another call
}
