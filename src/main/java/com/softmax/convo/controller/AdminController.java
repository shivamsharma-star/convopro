package com.softmax.convo.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.AdminUser;
import com.softmax.convo.model.DeveloperApiKey;
import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.model.User;
import com.softmax.convo.model.UserReport;
import com.softmax.convo.repository.AdminUserRepository;
import com.softmax.convo.repository.ChatGroupRepository;
import com.softmax.convo.repository.DeveloperApiKeyRepository;
import com.softmax.convo.repository.GroupTempDeliveryRepository;
import com.softmax.convo.repository.TempMessageRepository;
import com.softmax.convo.repository.UserReportRepository;
import com.softmax.convo.repository.UserRepository;
import com.softmax.convo.repository.WorkspaceRepository;
import com.softmax.convo.service.DeveloperApiService;
import com.softmax.convo.websocket.ChatWebSocketHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Convo Admin Panel Controller (`/admin/**`).
 * Access is strictly restricted to users whose `user_id` FK exists in the `convo_admins` table.
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminUserRepository adminRepo;
    private final UserRepository userRepo;
    private final WorkspaceRepository workspaceRepo;
    private final ChatGroupRepository groupRepo;
    private final TempMessageRepository tempMessageRepo;
    private final GroupTempDeliveryRepository groupTempDeliveryRepo;
    private final UserReportRepository reportRepo;
    private final DeveloperApiKeyRepository apiKeyRepo;
    private final DeveloperApiService devService;
    private final ChatWebSocketHandler wsHandler;
    private final ObjectMapper mapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public AdminController(
            AdminUserRepository adminRepo,
            UserRepository userRepo,
            WorkspaceRepository workspaceRepo,
            ChatGroupRepository groupRepo,
            TempMessageRepository tempMessageRepo,
            GroupTempDeliveryRepository groupTempDeliveryRepo,
            UserReportRepository reportRepo,
            DeveloperApiKeyRepository apiKeyRepo,
            DeveloperApiService devService,
            ChatWebSocketHandler wsHandler,
            ObjectMapper mapper
    ) {
        this.adminRepo = adminRepo;
        this.userRepo = userRepo;
        this.workspaceRepo = workspaceRepo;
        this.groupRepo = groupRepo;
        this.tempMessageRepo = tempMessageRepo;
        this.groupTempDeliveryRepo = groupTempDeliveryRepo;
        this.reportRepo = reportRepo;
        this.apiKeyRepo = apiKeyRepo;
        this.devService = devService;
        this.wsHandler = wsHandler;
        this.mapper = mapper;
    }

    /** Verifies a Google One-Tap / Sign-In ID token server-side via Google tokeninfo. */
    private String verifyGoogleTokenAndGetEmail(String idToken) {
        if (idToken == null || idToken.isBlank()) return null;
        try {
            String encoded = URLEncoder.encode(idToken.trim(), StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://oauth2.googleapis.com/tokeninfo?id_token=" + encoded))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return null;
            Map<?, ?> json = mapper.readValue(res.body(), Map.class);
            Object emailObj = json.get("email");
            Object verifiedObj = json.get("email_verified");
            if (emailObj == null) return null;
            if (verifiedObj != null && !"true".equalsIgnoreCase(verifiedObj.toString())) return null;
            return emailObj.toString().trim().toLowerCase();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Lightweight check called by `convo-web` right after Google Sign-In / One-Tap
     * so the "Admin" button ONLY shows for verified `convo_admins` members!
     */
    @PostMapping("/check")
    public ResponseEntity<?> checkAdmin(@RequestBody Map<String, Object> body) {
        String googleCredential = getString(body, "googleCredential");
        String email = null;
        if (googleCredential != null && !googleCredential.isBlank()) {
            email = verifyGoogleTokenAndGetEmail(googleCredential);
        }
        if (email == null || email.isBlank()) {
            return ResponseEntity.ok(Map.of("isAdmin", false));
        }
        User u = userRepo.findByEmailIgnoreCase(email).orElse(null);
        if (u == null) {
            return ResponseEntity.ok(Map.of("isAdmin", false));
        }
        Optional<AdminUser> adminOpt = adminRepo.findByUser_Id(u.getId());
        if (adminOpt.isEmpty()) {
            return ResponseEntity.ok(Map.of("isAdmin", false));
        }
        AdminUser admin = adminOpt.get();
        return ResponseEntity.ok(Map.of(
                "isAdmin", true,
                "role", admin.getRole(),
                "convoId", u.getUsername(),
                "fullName", u.getFullName() == null ? u.getUsername() : u.getFullName(),
                "email", u.getEmail(),
                "hasHiddenPassword", u.isHasHiddenPassword()
        ));
    }

    /**
     * Verifies BOTH:
     * 1. Verified Google Sign-In / One-Tap account (or Convo UUID/email) listed in `convo_admins`
     * 2. The exact chat-lock secret password stored in `users.hidden_chat_password_hash`!
     */
    @PostMapping("/verify")
    public ResponseEntity<?> verify(@RequestBody Map<String, Object> body) {
        String googleCredential = getString(body, "googleCredential");
        String convoId = getString(body, "convoId");
        String userUuid = getString(body, "userUuid");
        String email = getString(body, "email");
        String secretPassword = getString(body, "secretPassword");

        User u = null;
        boolean identityVerified = false;

        if (googleCredential != null && !googleCredential.isBlank()) {
            String verifiedGoogleEmail = verifyGoogleTokenAndGetEmail(googleCredential);
            if (verifiedGoogleEmail == null || verifiedGoogleEmail.isBlank()) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Invalid or expired Google sign-in token. Please sign in again."));
            }
            u = userRepo.findByEmailIgnoreCase(verifiedGoogleEmail).orElse(null);
            identityVerified = (u != null);
        } else {
            u = devService.resolveUser(getLong(body, "userId"), convoId);
            if (u == null && email != null && !email.isBlank()) {
                u = userRepo.findByEmailIgnoreCase(email.trim()).orElse(null);
            }
            if (u != null) {
                identityVerified = (userUuid != null && !userUuid.isBlank() && userUuid.trim().equals(u.getUserUuid()))
                        || (email != null && !email.isBlank() && email.trim().equalsIgnoreCase(u.getEmail()));
            }
        }

        if (u == null || !identityVerified) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Admin account not found or invalid credentials."));
        }

        Optional<AdminUser> adminOpt = adminRepo.findByUser_Id(u.getId());
        if (adminOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied. This account is not in convo_admins."));
        }

        // Require the exact secret chat-lock password from `users.hidden_chat_password_hash`!
        String lockHash = u.getHiddenChatPasswordHash();
        if (lockHash == null || lockHash.isBlank()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "error", "No secret chat-lock password is set for this account yet. Set your Hidden Chat password in the Convo mobile app first, then enter it here."
            ));
        }
        if (secretPassword == null || secretPassword.trim().isEmpty()
                || !passwordEncoder.matches(secretPassword.trim(), lockHash)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "error", "Incorrect secret chat-lock password."
            ));
        }

        AdminUser admin = adminOpt.get();
        return ResponseEntity.ok(Map.of(
                "ok", true,
                "adminId", admin.getId(),
                "userId", u.getId(),
                "userUuid", u.getUserUuid(),
                "convoId", u.getUsername(),
                "email", u.getEmail(),
                "fullName", u.getFullName() == null ? u.getUsername() : u.getFullName(),
                "role", admin.getRole()
        ));
    }

    /** Full admin dashboard summary — strictly verified against `convo_admins`. */
    @GetMapping("/overview")
    public ResponseEntity<?> overview(HttpServletRequest req) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        List<DeveloperApiKey> allKeys = apiKeyRepo.findAll();
        long totalTokensRemaining = allKeys.stream().mapToLong(DeveloperApiKey::getTokenBalance).sum();
        long totalTokensUsed = allKeys.stream().mapToLong(DeveloperApiKey::getTotalUsedTokens).sum();
        long activeKeys = allKeys.stream().filter(k -> Boolean.TRUE.equals(k.getActive())).count();

        List<Map<String, Object>> admins = adminRepo.findAll().stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("adminId", a.getId());
            m.put("userId", a.getUser().getId());
            m.put("convoId", a.getUser().getUsername());
            m.put("fullName", a.getUser().getFullName());
            m.put("role", a.getRole());
            m.put("createdAt", a.getCreatedAt() == null ? null : a.getCreatedAt().toString());
            return m;
        }).toList();

        List<Map<String, Object>> keys = allKeys.stream().map(k -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", k.getId());
            m.put("keyPrefix", k.getKeyPrefix() + "...");
            m.put("label", k.getLabel());
            m.put("ownerUserId", k.getOwnerUserId());
            m.put("workspaceId", k.getWorkspaceId());
            m.put("tokenBalance", k.getTokenBalance());
            m.put("totalUsedTokens", k.getTotalUsedTokens());
            m.put("active", Boolean.TRUE.equals(k.getActive()));
            return m;
        }).toList();

        return ResponseEntity.ok(Map.of(
                "stats", Map.of(
                        "users", userRepo.count(),
                        "workspaces", workspaceRepo.count(),
                        "groups", groupRepo.count(),
                        "admins", adminRepo.count(),
                        "openReports", reportRepo.countByStatus("OPEN"),
                        "onlineWs", ChatWebSocketHandler.getOnlineForegroundCount(),
                        "tempMessages", tempMessageRepo.count(),
                        "activeApiKeys", activeKeys,
                        "totalTokensRemaining", totalTokensRemaining,
                        "totalTokensUsed", totalTokensUsed
                ),
                "admins", admins,
                "apiKeys", keys
        ));
    }

    /** Real-time WebSocket, Temp Chat table & system telemetry for live Admin graphs. */
    @GetMapping("/live")
    public ResponseEntity<?> live(HttpServletRequest req) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        List<Map<String, Object>> rawSessions = ChatWebSocketHandler.getActiveSessionsSnapshot();
        Set<Long> sessionUserIds = new LinkedHashSet<>();
        for (Map<String, Object> s : rawSessions) {
            Long uid = getLong(s, "userId");
            if (uid != null && uid > 0) sessionUserIds.add(uid);
        }
        Map<Long, User> userById = new HashMap<>();
        if (!sessionUserIds.isEmpty()) {
            for (User u : userRepo.findAllById(sessionUserIds)) {
                userById.put(u.getId(), u);
            }
        }
        List<Map<String, Object>> sessions = new ArrayList<>();
        for (Map<String, Object> s : rawSessions) {
            Long uid = getLong(s, "userId");
            User u = uid != null ? userById.get(uid) : null;
            Map<String, Object> enriched = new LinkedHashMap<>(s);
            enriched.put("convoId", u != null ? u.getUsername() : (uid != null && uid < 0 ? "web_guest" : "user_" + uid));
            enriched.put("fullName", u != null && u.getFullName() != null ? u.getFullName() : (u != null ? u.getUsername() : "Guest #" + uid));
            enriched.put("status", u != null && u.getStatus() != null ? u.getStatus() : "ACTIVE");
            enriched.put("email", u != null ? u.getEmail() : "");
            sessions.add(enriched);
        }

        // Temp messages breakdown
        List<TempMessageEntity> temps = tempMessageRepo.findAll();
        Map<String, Long> tempByAction = new LinkedHashMap<>();
        List<Map<String, Object>> tempSample = new ArrayList<>();
        for (int i = 0; i < temps.size(); i++) {
            TempMessageEntity t = temps.get(i);
            String act = t.getAction() == null ? "UNKNOWN" : t.getAction();
            tempByAction.put(act, tempByAction.getOrDefault(act, 0L) + 1L);
            if (i < 50) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", t.getId());
                row.put("eventId", t.getEventId());
                row.put("action", act);
                row.put("senderId", t.getSenderId());
                row.put("receiverId", t.getReceiverId());
                row.put("groupId", t.getGroupId());
                row.put("retryCount", t.getRetryCount());
                row.put("createdAt", t.getCreatedAt() == null ? null : t.getCreatedAt().toString());
                tempSample.add(row);
            }
        }

        long activeUsers = 0, pendingUsers = 0, bannedUsers = 0;
        for (User u : userRepo.findAll()) {
            String st = u.getStatus() == null ? "ACTIVE" : u.getStatus().toUpperCase();
            if ("BANNED".equals(st)) bannedUsers++;
            else if ("PENDING".equals(st)) pendingUsers++;
            else activeUsers++;
        }

        Runtime rt = Runtime.getRuntime();
        long memUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long memMaxMb = rt.maxMemory() / (1024 * 1024);
        long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("timestamp", Instant.now().toString());
        out.put("onlineForeground", ChatWebSocketHandler.getOnlineForegroundCount());
        out.put("onlineBackground", ChatWebSocketHandler.getBackgroundSessionCount());
        out.put("totalSessions", sessions.size());
        out.put("sessions", sessions);
        out.put("tempMessagesCount", temps.size());
        out.put("groupTempDeliveriesCount", groupTempDeliveryRepo.count());
        out.put("tempByAction", tempByAction);
        out.put("tempSample", tempSample);
        out.put("usersActive", activeUsers);
        out.put("usersPending", pendingUsers);
        out.put("usersBanned", bannedUsers);
        out.put("totalUsers", activeUsers + pendingUsers + bannedUsers);
        out.put("totalGroups", groupRepo.count());
        out.put("totalWorkspaces", workspaceRepo.count());
        out.put("openReports", reportRepo.countByStatus("OPEN"));
        out.put("memoryUsedMb", memUsedMb);
        out.put("memoryMaxMb", memMaxMb);
        out.put("uptimeSeconds", uptimeSec);
        return ResponseEntity.ok(out);
    }

    /** List/search users with live WS online state and moderation status. */
    @GetMapping("/users")
    public ResponseEntity<?> listUsers(
            HttpServletRequest req,
            @RequestParam(required = false) String q
    ) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        Set<Long> onlineIds = ChatWebSocketHandler.getOnlineForegroundUserIds();
        String query = q == null ? "" : q.trim().toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (User u : userRepo.findAll()) {
            if (!query.isEmpty()) {
                boolean match = (u.getUsername() != null && u.getUsername().toLowerCase().contains(query))
                        || (u.getFullName() != null && u.getFullName().toLowerCase().contains(query))
                        || (u.getEmail() != null && u.getEmail().toLowerCase().contains(query))
                        || String.valueOf(u.getId()).equals(query);
                if (!match) continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("convoId", u.getUsername());
            m.put("fullName", u.getFullName() == null ? u.getUsername() : u.getFullName());
            m.put("email", u.getEmail());
            m.put("status", u.getStatus() == null || u.getStatus().isBlank() ? "ACTIVE" : u.getStatus().toUpperCase());
            m.put("isVerified", Boolean.TRUE.equals(u.getIsVerified()));
            m.put("hasHiddenPassword", u.isHasHiddenPassword());
            m.put("online", onlineIds.contains(u.getId()));
            m.put("lastSeenAt", u.getLastSeenAt() == null ? null : u.getLastSeenAt().toString());
            rows.add(m);
        }
        return ResponseEntity.ok(Map.of("users", rows));
    }

    /** Directly update a user's status (ACTIVE | PENDING | BANNED). Kicks live WS on BAN. */
    @PostMapping("/users/status")
    @Transactional
    public ResponseEntity<?> updateUserStatus(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        Long userId = getLong(body, "userId");
        String status = getString(body, "status");
        if (userId == null || status == null || status.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "userId and status are required."));
        }
        String norm = status.trim().toUpperCase();
        if (!Set.of("ACTIVE", "PENDING", "BANNED").contains(norm)) {
            return ResponseEntity.badRequest().body(Map.of("error", "status must be ACTIVE, PENDING, or BANNED."));
        }
        User target = userRepo.findById(userId).orElse(null);
        if (target == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "User not found."));
        }
        target.setStatus(norm);
        userRepo.save(target);
        if ("BANNED".equals(norm)) {
            wsHandler.kickUser(userId, getString(body, "reason"));
        }
        return ResponseEntity.ok(Map.of(
                "ok", true,
                "userId", target.getId(),
                "status", norm
        ));
    }

    /** List all user reports newest-first with forwarded message evidence. */
    @GetMapping("/reports")
    public ResponseEntity<?> listReports(HttpServletRequest req) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        List<Map<String, Object>> out = new ArrayList<>();
        for (UserReport r : reportRepo.findAllByOrderByCreatedAtDesc()) {
            User reported = userRepo.findById(r.getReportedUserId()).orElse(null);
            Object parsedMsgs = List.of();
            try {
                if (r.getRecentMessagesJson() != null && !r.getRecentMessagesJson().isBlank()) {
                    parsedMsgs = mapper.readValue(r.getRecentMessagesJson(), List.class);
                }
            } catch (Exception ignored) {
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("reporterId", r.getReporterId());
            m.put("reporterName", r.getReporterName());
            m.put("reportedUserId", r.getReportedUserId());
            m.put("reportedUserName", r.getReportedUserName());
            m.put("reportedUserStatus", reported != null && reported.getStatus() != null ? reported.getStatus() : "ACTIVE");
            m.put("groupId", r.getGroupId());
            m.put("workspaceId", r.getWorkspaceId());
            m.put("reason", r.getReason());
            m.put("note", r.getNote());
            m.put("recentMessages", parsedMsgs);
            m.put("status", r.getStatus());
            m.put("adminAction", r.getAdminAction());
            m.put("adminNote", r.getAdminNote());
            m.put("createdAt", r.getCreatedAt() == null ? null : r.getCreatedAt().toString());
            m.put("resolvedAt", r.getResolvedAt() == null ? null : r.getResolvedAt().toString());
            out.add(m);
        }
        return ResponseEntity.ok(Map.of("reports", out));
    }

    /** Take moderation action on a report (BAN | SET_PENDING | ACTIVATE | DISMISS). */
    @PostMapping("/reports/action")
    @Transactional
    public ResponseEntity<?> takeReportAction(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        Long reportId = getLong(body, "reportId");
        String action = getString(body, "action");
        String adminNote = getString(body, "adminNote");
        if (reportId == null || action == null || action.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "reportId and action are required."));
        }
        UserReport report = reportRepo.findById(reportId).orElse(null);
        if (report == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Report not found."));
        }
        String norm = action.trim().toUpperCase();
        User reported = userRepo.findById(report.getReportedUserId()).orElse(null);
        if (reported != null) {
            switch (norm) {
                case "BAN" -> {
                    reported.setStatus("BANNED");
                    userRepo.save(reported);
                    wsHandler.kickUser(reported.getId(), adminNote);
                }
                case "SET_PENDING" -> {
                    reported.setStatus("PENDING");
                    userRepo.save(reported);
                }
                case "ACTIVATE" -> {
                    reported.setStatus("ACTIVE");
                    userRepo.save(reported);
                }
                default -> {}
            }
        }
        report.setAdminAction(norm);
        report.setAdminNote(adminNote);
        report.setStatus("DISMISS".equals(norm) ? "DISMISSED" : "ACTION_TAKEN");
        report.setResolvedAt(LocalDateTime.now());
        reportRepo.save(report);

        return ResponseEntity.ok(Map.of(
                "ok", true,
                "reportId", report.getId(),
                "status", report.getStatus(),
                "adminAction", norm
        ));
    }

    @PostMapping("/admins/add")
    @Transactional
    public ResponseEntity<?> addAdmin(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        User target = devService.resolveUser(getLong(body, "userId"), getString(body, "convoId"));
        if (target == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "User not found."));
        }
        if (adminRepo.existsByUser_Id(target.getId())) {
            return ResponseEntity.badRequest().body(Map.of("error", "User is already an admin."));
        }
        String role = getString(body, "role");
        AdminUser saved = adminRepo.save(new AdminUser(
                null,
                target,
                (role == null || role.isBlank()) ? "ADMIN" : role.trim().toUpperCase(),
                LocalDateTime.now()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "adminId", saved.getId(),
                "userId", target.getId(),
                "convoId", target.getUsername(),
                "role", saved.getRole()
        ));
    }

    @PostMapping("/admins/remove")
    @Transactional
    public ResponseEntity<?> removeAdmin(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();

        Long targetUserId = getLong(body, "userId");
        if (targetUserId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "userId is required."));
        }
        if (adminRepo.count() <= 1 && adminRepo.existsByUser_Id(targetUserId)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cannot remove the last Convo admin."));
        }
        adminRepo.deleteByUser_Id(targetUserId);
        return ResponseEntity.ok(Map.of("removed", true, "userId", targetUserId));
    }

    /** Credit a paid token pack to any API key (Admin-only). */
    @PostMapping("/keys/credit")
    public ResponseEntity<?> creditKeyPack(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();
        try {
            return ResponseEntity.ok(devService.creditPack(
                    getLong(body, "keyId"),
                    getString(body, "packId"),
                    getString(body, "paymentRef")
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/keys/revoke")
    public ResponseEntity<?> revokeKey(HttpServletRequest req, @RequestBody Map<String, Object> body) {
        AdminUser actor = authenticateAdmin(req);
        if (actor == null) return forbidden();
        Long keyId = getLong(body, "keyId");
        if (keyId == null) return ResponseEntity.badRequest().body(Map.of("error", "keyId is required."));
        DeveloperApiKey key = apiKeyRepo.findById(keyId).orElse(null);
        if (key == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "API key not found."));
        key.setActive(false);
        apiKeyRepo.save(key);
        return ResponseEntity.ok(Map.of("revoked", true, "keyId", keyId));
    }

    private AdminUser authenticateAdmin(HttpServletRequest req) {
        String uidHeader = req.getHeader("X-Admin-User-Id");
        String uuidHeader = req.getHeader("X-Admin-User-Uuid");
        if (uidHeader == null || uuidHeader == null || uuidHeader.isBlank()) return null;
        try {
            long uid = Long.parseLong(uidHeader.trim());
            AdminUser admin = adminRepo.findByUser_Id(uid).orElse(null);
            if (admin == null || admin.getUser() == null) return null;
            return uuidHeader.trim().equals(admin.getUser().getUserUuid()) ? admin : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private ResponseEntity<Map<String, Object>> forbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                "error", "Admin access required. Only users in convo_admins are permitted."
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
