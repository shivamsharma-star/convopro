package com.softmax.convo.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory short-lived ticket store for Website -> Convo WebSocket connections.
 * ZERO database storage: tickets expire automatically after 15 minutes and allow
 * both Website Guests (negative ephemeral session IDs) and logged-in Convo ID users
 * to use the EXACT SAME WebSocket protocol for chat & audio/video calls.
 */
@Service
public class WsTicketService {

    private static final long TTL_SECONDS = 15 * 60; // 15 minutes
    private final SecureRandom random = new SecureRandom();
    private final Map<String, WsTicket> tickets = new ConcurrentHashMap<>();

    public record WsTicket(
            String ticket,
            Long apiKeyId,
            Long workspaceId,
            Long virtualUserId,
            String displayName,
            String convoUsername,
            boolean isGuest,
            String guestSessionId,
            Instant expiresAt
    ) {
        public boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    public WsTicket issueTicket(
            Long apiKeyId,
            Long workspaceId,
            Long realUserId,
            String realUsername,
            String realDisplayName,
            String guestName,
            String guestSessionId
    ) {
        cleanupExpired();
        boolean isGuest = (realUserId == null || realUserId <= 0);
        String cleanGuestSession = (guestSessionId == null || guestSessionId.isBlank())
                ? "g_" + randomHex(8)
                : guestSessionId.trim();
        Long virtualUserId = isGuest
                ? computeGuestSyntheticId(apiKeyId, workspaceId, cleanGuestSession)
                : realUserId;
        String displayName = isGuest
                ? ("Guest • " + ((guestName == null || guestName.isBlank()) ? "Visitor" : guestName.trim()))
                : ((realDisplayName == null || realDisplayName.isBlank()) ? realUsername : realDisplayName.trim());

        String token = "wst_" + randomHex(20);
        WsTicket ticket = new WsTicket(
                token,
                apiKeyId,
                workspaceId,
                virtualUserId,
                displayName,
                isGuest ? null : realUsername,
                isGuest,
                isGuest ? cleanGuestSession : null,
                Instant.now().plusSeconds(TTL_SECONDS)
        );
        tickets.put(token, ticket);
        return ticket;
    }

    public WsTicket validateTicket(String token) {
        if (token == null || token.isBlank()) return null;
        WsTicket t = tickets.get(token.trim());
        if (t == null) return null;
        if (t.isExpired()) {
            tickets.remove(token.trim());
            return null;
        }
        return t;
    }

    /**
     * Deterministic negative ID for an ephemeral guest session so guests NEVER
     * pollute the `users` table or `temp_messages` table, yet can send/receive
     * real-time messages and WebRTC audio/video calls over the same WebSocket!
     */
    public long computeGuestSyntheticId(Long apiKeyId, Long workspaceId, String guestSessionId) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String seed = (apiKeyId == null ? 0 : apiKeyId) + ":" + (workspaceId == null ? 0 : workspaceId) + ":" + guestSessionId;
            byte[] h = md.digest(seed.getBytes(StandardCharsets.UTF_8));
            long v = ((h[0] & 0x7FL) << 24) | ((h[1] & 0xFFL) << 16) | ((h[2] & 0xFFL) << 8) | (h[3] & 0xFFL);
            return -(1_000_000L + (v % 900_000_000L));
        } catch (Exception e) {
            return -(1_000_000L + Math.abs(guestSessionId.hashCode() % 900_000_000L));
        }
    }

    private void cleanupExpired() {
        if (tickets.size() > 500) {
            tickets.entrySet().removeIf(e -> e.getValue().isExpired());
        }
    }

    private String randomHex(int byteLen) {
        byte[] b = new byte[byteLen];
        random.nextBytes(b);
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
