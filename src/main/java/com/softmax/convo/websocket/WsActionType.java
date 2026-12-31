package com.softmax.convo.websocket;

public enum WsActionType {

    // ===================== CHAT =====================
    NEW_MESSAGE,      // new message send A -> B
    EDIT_MESSAGE,     // user edits a message
    DELETE_MESSAGE,   // delete for everyone
    DELETE_CHAT,      // delete chat on both devices
    ADVANCE_PRIVACY,  // toggle advance chat privacy symmetrically on both devices (no server list)
    DISAPPEARING_TIMER, // toggle disappearing messages timer (off / after_seen / 24h / 7d / 30d)
    SCREENSHOT_TAKEN, // notify peer when screenshot is taken while advance privacy is OFF
    BLOCK_USER,       // block peer symmetrically via protocol (NO block list on server)
    UNBLOCK_USER,     // unblock peer via protocol (NO block list on server)
    REACTION,         // normal reaction on message
    LIVE_REACTION,    // live AI/manual floating reaction
    TYPING,           // typing indicator
    ACK_SENT,         // server persisted message (1 grey tick like WhatsApp)
    ACK_DELIVERED,    // receiver persisted message via WS/FCM/bg sync (2 grey ticks)
    ACK_SEEN_NOTIFICATION, // receiver read/replied from notification (2 yellow ticks)
    ACK_SEEN,         // receiver read message in chat (2 blue ticks)
    ACK_EVENT,        // receiver explicitly persisted a guaranteed WS envelope (deletes from temp_messages)
    SYNC_PENDING,     // client requests replay of unacked temp_messages
    PING,             // keepalive ping
    PONG,             // keepalive pong

    // ===================== GROUPS =====================
    GROUP_MESSAGE,          // new group message stored once in temp_messages under groupId
    GROUP_EDIT_MESSAGE,     // edit group message
    GROUP_DELETE_MESSAGE,   // delete group message for everyone
    GROUP_REACTION,         // reaction on group message
    GROUP_EVENT,            // group created / member added / removed / updated / admin changed
    GROUP_SCREENSHOT_TAKEN, // notify group when a member takes a screenshot
    GROUP_TYPING,           // ephemeral typing indicator in group
    ACK_GROUP_EVENT,        // member persisted a group envelope (row deleted when ALL members ACK)

    // ===================== WORKSPACES =====================
    WORKSPACE_MESSAGE,      // customer <-> workspace multi-admin inbox message
    WORKSPACE_EDIT_MESSAGE, // edit workspace message
    WORKSPACE_DELETE_MESSAGE, // delete workspace message for everyone
    WORKSPACE_REACTION,     // reaction on workspace message
    WORKSPACE_TYPING,       // ephemeral typing indicator in workspace
    WORKSPACE_SCREENSHOT_TAKEN, // screenshot notice in workspace
    WORKSPACE_EVENT,        // workspace updated / admin added / removed / deleted

    // ===================== PRESENCE =====================
    USER_ONLINE,
    USER_OFFLINE,
    PRESENCE_QUERY,
    PRESENCE_SNAPSHOT,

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
