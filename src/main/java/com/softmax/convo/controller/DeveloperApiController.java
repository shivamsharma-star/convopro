package com.softmax.convo.controller;

import com.softmax.convo.model.DeveloperApiKey;
import com.softmax.convo.model.User;
import com.softmax.convo.service.DeveloperApiService;
import com.softmax.convo.service.WorkspaceService;
import com.softmax.convo.service.WsTicketService;
import com.softmax.convo.websocket.ChatWebSocketHandler;
import com.softmax.convo.websocket.WsActionType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * Public Convo Developer API (`/api/v1/**`) + Console API Key endpoints (`/developer/**`).
 *
 * Uses the EXACT SAME WebSocket protocol & temporary store-until-delivered queue as
 * Flutter-to-Flutter messaging & WebRTC calls (zero permanent message bloat in DB!).
 *
 * Supports:
 * - Workspace -> User Convo ID (transactional message under Workspace name)
 * - Website Guest (no Convo account required!) OR Convo ID user -> Workspace msg + audio/video call
 * - Direct User A -> User B messaging & calling
 * - Short-lived WS tickets (`/api/v1/ws-ticket`) so websites connect directly to `wss://convopro.softmax.in/ws/chat?wsTicket=...`
 */
@RestController
public class DeveloperApiController {

    private final DeveloperApiService devService;
    private final WorkspaceService workspaceService;
    private final ChatWebSocketHandler wsHandler;
    private final WsTicketService wsTicketService;

    public DeveloperApiController(
            DeveloperApiService devService,
            WorkspaceService workspaceService,
            ChatWebSocketHandler wsHandler,
            WsTicketService wsTicketService
    ) {
        this.devService = devService;
        this.workspaceService = workspaceService;
        this.wsHandler = wsHandler;
        this.wsTicketService = wsTicketService;
    }

    // ==================== CONSOLE ENDPOINTS (/developer/**) ====================

    @GetMapping("/developer/packs")
    public List<Map<String, Object>> getPacks() {
        return devService.getPacks();
    }

    @PostMapping("/developer/keys/create")
    public ResponseEntity<?> createKey(@RequestBody Map<String, Object> body) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(
                    devService.createApiKey(
                            getLong(body, "ownerUserId"),
                            getString(body, "ownerConvoId"),
                            getString(body, "label"),
                            getLong(body, "workspaceId")
                    )
            );
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/developer/keys")
    public List<Map<String, Object>> listKeys(
            @RequestParam(required = false) Long ownerUserId,
            @RequestParam(required = false) String ownerConvoId
    ) {
        return devService.listKeysForOwner(ownerUserId, ownerConvoId);
    }

    @PostMapping("/developer/keys/revoke")
    public ResponseEntity<?> revokeKey(@RequestBody Map<String, Object> body) {
        try {
            return ResponseEntity.ok(devService.revokeKey(
                    getLong(body, "keyId"),
                    getLong(body, "ownerUserId"),
                    getString(body, "ownerConvoId")
            ));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // Note: Token pack crediting is strictly Admin-only via POST /admin/keys/credit (convo_admins FK check).

    // ==================== REAL-TIME WS TICKET (/api/v1/ws-ticket) ====================

    /**
     * Issues a short-lived (15 min) WebSocket ticket stored ONLY in memory so any website
     * (guest OR signed-in Convo ID user) can connect directly to the SAME Convo WebSocket
     * (`wss://convopro.softmax.in/ws/chat?wsTicket=...`) for live messages & audio/video calls!
     */
    @PostMapping("/api/v1/ws-ticket")
    public ResponseEntity<?> issueWsTicket(
            HttpServletRequest req,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();
        Map<String, Object> b = body == null ? Map.of() : body;

        Long workspaceId = resolveWorkspaceId(b, apiKey);
        User realUser = devService.resolveUser(getLong(b, "customerId"), getString(b, "customerConvoId"));
        String guestName = getString(b, "guestName");
        String guestSessionId = getString(b, "guestSessionId");

        WsTicketService.WsTicket t = wsTicketService.issueTicket(
                apiKey.getId(),
                workspaceId,
                realUser == null ? null : realUser.getId(),
                realUser == null ? null : realUser.getUsername(),
                realUser == null ? null : realUser.getFullName(),
                guestName,
                guestSessionId
        );

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("wsTicket", t.ticket());
        out.put("wsUrl", "wss://convopro.softmax.in/ws/chat?wsTicket=" + t.ticket());
        out.put("sessionUserId", t.virtualUserId());
        out.put("isGuest", t.isGuest());
        out.put("displayName", t.displayName());
        if (t.workspaceId() != null) out.put("workspaceId", t.workspaceId());
        if (t.guestSessionId() != null) out.put("guestSessionId", t.guestSessionId());
        out.put("expiresAt", t.expiresAt().toString());
        return ResponseEntity.ok(out);
    }

    // ==================== PUBLIC DEVELOPER API (/api/v1/**) ====================

    /** Direct User A -> User B message using exact same WS NEW_MESSAGE protocol (1 token). */
    @PostMapping("/api/v1/messages/send")
    public ResponseEntity<?> sendDirectMessage(
            HttpServletRequest req,
            @RequestBody Map<String, Object> body
    ) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();

        User sender = devService.resolveUser(getLong(body, "fromUserId"), getString(body, "fromConvoId"));
        if (sender == null) sender = devService.resolveUser(apiKey.getOwnerUserId(), null);
        User receiver = devService.resolveUser(getLong(body, "toUserId"), getString(body, "toConvoId"));
        String text = getString(body, "text");

        if (sender == null || receiver == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Valid sender (fromConvoId/fromUserId) and receiver (toConvoId/toUserId) are required."
            ));
        }
        if (text == null || text.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Message text is required."));
        }

        String msgId = "api_" + UUID.randomUUID();
        long remaining;
        try {
            remaining = devService.consumeTokens(
                    apiKey,
                    DeveloperApiService.COST_MESSAGE,
                    "Direct message to @" + receiver.getUsername(),
                    msgId
            );
        } catch (DeveloperApiService.InsufficientTokensException e) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(Map.of("error", e.getMessage()));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("messageId", msgId);
        payload.put("senderId", sender.getId());
        payload.put("senderName", sender.getFullName() != null ? sender.getFullName() : sender.getUsername());
        payload.put("senderUsername", sender.getUsername());
        payload.put("receiverId", receiver.getId());
        payload.put("text", text.trim());
        payload.put("timestamp", Instant.now().toString());
        if (body.get("metadata") != null) payload.put("metadata", body.get("metadata"));

        boolean delivered = wsHandler.processExternalMessage(Map.of(
                "action", WsActionType.NEW_MESSAGE.name(),
                "payload", payload
        ));

        return ResponseEntity.ok(Map.of(
                "ok", delivered,
                "messageId", msgId,
                "from", sender.getUsername(),
                "to", receiver.getUsername(),
                "tokensCharged", DeveloperApiService.COST_MESSAGE,
                "tokenBalance", remaining
        ));
    }

    /**
     * Exact same WORKSPACE_MESSAGE WS protocol:
     * - direction="from_workspace": Workspace -> User Convo ID (shows under Workspace name!)
     * - direction="to_workspace": Website Visitor (GUEST with NO Convo account OR Convo ID user) -> Workspace inbox!
     */
    @PostMapping("/api/v1/workspaces/message")
    public ResponseEntity<?> sendWorkspaceMessage(
            HttpServletRequest req,
            @RequestBody Map<String, Object> body
    ) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();

        Long workspaceId = resolveWorkspaceId(body, apiKey);
        if (workspaceId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "workspaceId or workspaceCode is required."));
        }

        Map<String, Object> wsDto;
        try {
            wsDto = workspaceService.getWorkspaceById(workspaceId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Workspace not found."));
        }

        String direction = Optional.ofNullable(getString(body, "direction")).orElse("to_workspace").toLowerCase();
        String text = getString(body, "text");
        if (text == null || text.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Message text is required."));
        }

        User customer = devService.resolveUser(getLong(body, "customerId"), getString(body, "customerConvoId"));
        String guestName = getString(body, "guestName");
        if (guestName == null || guestName.isBlank()) guestName = getString(body, "visitorName");
        String guestSessionId = getString(body, "guestSessionId");
        boolean isGuest = (customer == null) && "to_workspace".equals(direction);

        if ("from_workspace".equals(direction) && customer == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "customerConvoId or customerId is required for from_workspace messages."));
        }

        Long customerId;
        String senderDisplayName;
        if (isGuest) {
            String sid = (guestSessionId == null || guestSessionId.isBlank())
                    ? ("g_" + UUID.randomUUID().toString().substring(0, 8))
                    : guestSessionId.trim();
            customerId = wsTicketService.computeGuestSyntheticId(apiKey.getId(), workspaceId, sid);
            senderDisplayName = "Guest • " + ((guestName == null || guestName.isBlank()) ? "Visitor" : guestName.trim());
        } else {
            customerId = customer.getId();
            senderDisplayName = "from_workspace".equals(direction)
                    ? String.valueOf(wsDto.getOrDefault("name", "Workspace"))
                    : (customer.getFullName() != null && !customer.getFullName().isBlank()
                            ? customer.getFullName()
                            : customer.getUsername());
        }

        List<Long> admins = workspaceService.getAdminIds(workspaceId);
        Long senderId = "from_workspace".equals(direction)
                ? (admins.isEmpty() ? apiKey.getOwnerUserId() : admins.get(0))
                : customerId;

        String msgId = "wapi_" + UUID.randomUUID();
        long remaining;
        try {
            remaining = devService.consumeTokens(
                    apiKey,
                    DeveloperApiService.COST_WORKSPACE_MESSAGE,
                    "Workspace message (" + direction + (isGuest ? ", guest" : "") + ") WS#" + workspaceId,
                    msgId
            );
        } catch (DeveloperApiService.InsufficientTokensException e) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(Map.of("error", e.getMessage()));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("messageId", msgId);
        payload.put("senderId", senderId);
        payload.put("senderName", senderDisplayName);
        payload.put("workspaceId", workspaceId);
        payload.put("workspaceName", wsDto.getOrDefault("name", "Workspace"));
        payload.put("workspacePhotoUrl", wsDto.getOrDefault("avatarUrl", ""));
        payload.put("customerId", customerId);
        payload.put("fromAdmin", "from_workspace".equals(direction));
        payload.put("isGuest", isGuest);
        if (isGuest) payload.put("guestName", senderDisplayName);
        if (!isGuest && customer != null) payload.put("senderUsername", customer.getUsername());
        payload.put("text", text.trim());
        payload.put("timestamp", Instant.now().toString());

        boolean delivered = wsHandler.processExternalMessage(Map.of(
                "action", WsActionType.WORKSPACE_MESSAGE.name(),
                "payload", payload
        ));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", delivered);
        resp.put("messageId", msgId);
        resp.put("workspaceId", workspaceId);
        resp.put("direction", direction);
        resp.put("isGuest", isGuest);
        resp.put("senderLabel", senderDisplayName);
        resp.put("customerId", customerId);
        resp.put("tokensCharged", DeveloperApiService.COST_WORKSPACE_MESSAGE);
        resp.put("tokenBalance", remaining);
        return ResponseEntity.ok(resp);
    }

    /**
     * Initiates a WebRTC audio/video call from a Website Guest, Convo ID user, or platform
     * to a Workspace or target user using the EXACT same `CALL_OFFER` WebSocket + FCM protocol! (5 tokens)
     */
    @PostMapping("/api/v1/calls/initiate")
    public ResponseEntity<?> initiateCall(
            HttpServletRequest req,
            @RequestBody Map<String, Object> body
    ) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();

        String callType = "video".equalsIgnoreCase(getString(body, "callType")) ? "video" : "audio";
        User realCaller = devService.resolveUser(getLong(body, "fromUserId"), getString(body, "fromConvoId"));
        String guestName = getString(body, "guestName");
        String guestSessionId = getString(body, "guestSessionId");
        Long workspaceId = resolveWorkspaceId(body, apiKey);

        boolean isGuestCaller = (realCaller == null);
        Long callerId;
        String callerName;
        String callerUsername;
        String callerPhoto = "";

        if (isGuestCaller) {
            String sid = (guestSessionId == null || guestSessionId.isBlank())
                    ? ("g_" + UUID.randomUUID().toString().substring(0, 8))
                    : guestSessionId.trim();
            callerId = wsTicketService.computeGuestSyntheticId(apiKey.getId(), workspaceId, sid);
            callerName = "Guest • " + ((guestName == null || guestName.isBlank()) ? "Visitor" : guestName.trim());
            callerUsername = "guest";
        } else {
            callerId = realCaller.getId();
            callerName = realCaller.getFullName() != null ? realCaller.getFullName() : realCaller.getUsername();
            callerUsername = realCaller.getUsername();
            callerPhoto = realCaller.getProfilePhoto() != null ? realCaller.getProfilePhoto() : "";
        }

        User receiver = devService.resolveUser(getLong(body, "toUserId"), getString(body, "toConvoId"));
        String workspaceName = null;
        String workspacePhoto = null;
        if (receiver == null && workspaceId != null) {
            try {
                Map<String, Object> wsDto = workspaceService.getWorkspaceById(workspaceId);
                workspaceName = String.valueOf(wsDto.getOrDefault("name", "Workspace"));
                workspacePhoto = String.valueOf(wsDto.getOrDefault("avatarUrl", ""));
                List<Long> admins = workspaceService.getAdminIds(workspaceId);
                if (!admins.isEmpty()) receiver = devService.resolveUser(admins.get(0), null);
            } catch (IllegalArgumentException ignored) {}
        }

        if (receiver == null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Provide either toConvoId/toUserId or a valid workspaceId/workspaceCode with an admin."
            ));
        }

        String callId = "call_" + UUID.randomUUID();
        long remaining;
        try {
            remaining = devService.consumeTokens(
                    apiKey,
                    DeveloperApiService.COST_CALL_INITIATE,
                    "Initiated " + callType + " call (" + (isGuestCaller ? "guest" : callerUsername) + ")",
                    callId
            );
        } catch (DeveloperApiService.InsufficientTokensException e) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(Map.of("error", e.getMessage()));
        }

        // Issue a short-lived WS ticket so browser can immediately complete SDP/ICE WebRTC negotiation!
        WsTicketService.WsTicket ticket = wsTicketService.issueTicket(
                apiKey.getId(),
                workspaceId,
                isGuestCaller ? null : realCaller.getId(),
                isGuestCaller ? null : realCaller.getUsername(),
                callerName,
                guestName,
                guestSessionId
        );

        Map<String, Object> callPayload = new LinkedHashMap<>();
        callPayload.put("callId", callId);
        callPayload.put("callType", callType);
        callPayload.put("senderId", callerId);
        callPayload.put("senderName", callerName);
        callPayload.put("senderUsername", callerUsername);
        callPayload.put("senderPhotoUrl", callerPhoto);
        callPayload.put("receiverId", receiver.getId());
        callPayload.put("isGuest", isGuestCaller);
        if (body.get("sdp") != null) callPayload.put("sdp", body.get("sdp"));
        if (workspaceId != null) callPayload.put("workspaceId", workspaceId);
        if (workspaceName != null) callPayload.put("workspaceName", workspaceName);
        if (workspacePhoto != null) callPayload.put("workspacePhotoUrl", workspacePhoto);
        callPayload.put("fromWorkspaceAdmin", false);

        wsHandler.processExternalCallSignal(WsActionType.CALL_OFFER, callPayload);

        Map<String, Object> callResp = new LinkedHashMap<>();
        callResp.put("ok", true);
        callResp.put("callId", callId);
        callResp.put("callType", callType);
        callResp.put("callerId", callerId);
        callResp.put("callerName", callerName);
        callResp.put("targetUserId", receiver.getId());
        callResp.put("targetConvoId", receiver.getUsername());
        callResp.put("wsTicket", ticket.ticket());
        callResp.put("wsUrl", "wss://convopro.softmax.in/ws/chat?wsTicket=" + ticket.ticket());
        callResp.put("tokensCharged", DeveloperApiService.COST_CALL_INITIATE);
        callResp.put("tokenBalance", remaining);
        return ResponseEntity.ok(callResp);
    }

    /** Routes WebRTC SDP/ICE/END signaling frames through the exact same WS handler (0 extra tokens). */
    @PostMapping("/api/v1/calls/signal")
    public ResponseEntity<?> signalCall(
            HttpServletRequest req,
            @RequestBody Map<String, Object> body
    ) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();
        String actionStr = getString(body, "action");
        if (actionStr == null || actionStr.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "action is required (CALL_ANSWER, ICE_CANDIDATE, CALL_END, CALL_REJECTED)."));
        }
        WsActionType action;
        try {
            action = WsActionType.valueOf(actionStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid call signal action."));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (body.get("payload") instanceof Map)
                ? new HashMap<>((Map<String, Object>) body.get("payload"))
                : new HashMap<>(body);
        boolean ok = wsHandler.processExternalCallSignal(action, payload);
        return ResponseEntity.ok(Map.of("ok", ok));
    }

    /** Free public workspace directory & map proximity search. */
    @GetMapping("/api/v1/workspaces/search")
    public ResponseEntity<?> searchWorkspacesPublic(
            HttpServletRequest req,
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double maxKm
    ) {
        String keyHeader = extractApiKey(req);
        if (keyHeader != null && !keyHeader.isBlank() && devService.authenticate(keyHeader) == null) {
            return unauthorized();
        }
        return ResponseEntity.ok(workspaceService.searchWorkspaces(keyword, lat, lng, maxKm));
    }

    /** Returns live token balance, total usage & recent token transactions. */
    @GetMapping("/api/v1/usage")
    public ResponseEntity<?> getUsage(HttpServletRequest req) {
        DeveloperApiKey apiKey = authenticateRequest(req);
        if (apiKey == null) return unauthorized();
        return ResponseEntity.ok(devService.getUsage(apiKey));
    }

    // ==================== HELPERS ====================

    private Long resolveWorkspaceId(Map<String, Object> body, DeveloperApiKey apiKey) {
        Long workspaceId = getLong(body, "workspaceId");
        if (workspaceId == null) workspaceId = apiKey.getWorkspaceId();
        if (workspaceId == null) {
            String workspaceCode = getString(body, "workspaceCode");
            if (workspaceCode != null && !workspaceCode.isBlank()) {
                List<Map<String, Object>> found = workspaceService.searchWorkspaces(workspaceCode);
                if (!found.isEmpty()) {
                    workspaceId = Long.valueOf(found.get(0).get("id").toString());
                }
            }
        }
        return workspaceId;
    }

    private DeveloperApiKey authenticateRequest(HttpServletRequest req) {
        return devService.authenticate(extractApiKey(req));
    }

    private String extractApiKey(HttpServletRequest req) {
        String xKey = req.getHeader("X-API-Key");
        if (xKey != null && !xKey.isBlank()) return xKey;
        String auth = req.getHeader("Authorization");
        if (auth != null && auth.toLowerCase().startsWith("bearer ")) return auth;
        return null;
    }

    private ResponseEntity<Map<String, Object>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                "error", "Invalid or missing Convo API key. Provide 'Authorization: Bearer ck_live_...' or 'X-API-Key'."
        ));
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
