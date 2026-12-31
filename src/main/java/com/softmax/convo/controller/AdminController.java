package com.softmax.convo.controller;

import com.softmax.convo.model.AdminUser;
import com.softmax.convo.model.DeveloperApiKey;
import com.softmax.convo.model.User;
import com.softmax.convo.repository.AdminUserRepository;
import com.softmax.convo.repository.DeveloperApiKeyRepository;
import com.softmax.convo.repository.UserRepository;
import com.softmax.convo.repository.WorkspaceRepository;
import com.softmax.convo.service.DeveloperApiService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
    private final DeveloperApiKeyRepository apiKeyRepo;
    private final DeveloperApiService devService;

    public AdminController(
            AdminUserRepository adminRepo,
            UserRepository userRepo,
            WorkspaceRepository workspaceRepo,
            DeveloperApiKeyRepository apiKeyRepo,
            DeveloperApiService devService
    ) {
        this.adminRepo = adminRepo;
        this.userRepo = userRepo;
        this.workspaceRepo = workspaceRepo;
        this.apiKeyRepo = apiKeyRepo;
        this.devService = devService;
    }

    /**
     * Verifies if the given Convo account is listed in `convo_admins` (FK to `users.id`).
     */
    @PostMapping("/verify")
    public ResponseEntity<?> verify(@RequestBody Map<String, Object> body) {
        String convoId = getString(body, "convoId");
        String userUuid = getString(body, "userUuid");
        String email = getString(body, "email");

        User u = devService.resolveUser(getLong(body, "userId"), convoId);
        if (u == null && email != null && !email.isBlank()) {
            u = userRepo.findByEmailIgnoreCase(email.trim()).orElse(null);
        }
        if (u == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Admin account not found."));
        }
        // Require userUuid or matching email to prove identity (never username alone).
        boolean matched = (userUuid != null && !userUuid.isBlank() && userUuid.trim().equals(u.getUserUuid()))
                || (email != null && !email.isBlank() && email.trim().equalsIgnoreCase(u.getEmail()));
        if (!matched) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Invalid admin credentials."));
        }

        Optional<AdminUser> adminOpt = adminRepo.findByUser_Id(u.getId());
        if (adminOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied. User is not in convo_admins."));
        }

        AdminUser admin = adminOpt.get();
        return ResponseEntity.ok(Map.of(
                "ok", true,
                "adminId", admin.getId(),
                "userId", u.getId(),
                "userUuid", u.getUserUuid(),
                "convoId", u.getUsername(),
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
                        "admins", adminRepo.count(),
                        "activeApiKeys", activeKeys,
                        "totalTokensRemaining", totalTokensRemaining,
                        "totalTokensUsed", totalTokensUsed
                ),
                "admins", admins,
                "apiKeys", keys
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
