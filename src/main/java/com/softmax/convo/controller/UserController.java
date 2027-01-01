package com.softmax.convo.controller;

import com.softmax.convo.model.User;
import com.softmax.convo.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserController(UserService userService) {
        this.userService = userService;
    }

    // Create or update user profile (safe merge by email; isVerified is strictly preserved)
    @PostMapping
    public User createUser(@RequestBody User incoming) {
        if (incoming.getEmail() != null && !incoming.getEmail().isBlank()) {
            Optional<User> existingOpt = userService.findByEmail(incoming.getEmail());
            if (existingOpt.isPresent()) {
                User existing = existingOpt.get();
                if (incoming.getFullName() != null && !incoming.getFullName().isBlank()) {
                    existing.setFullName(incoming.getFullName().trim());
                }
                if (incoming.getUsername() != null && !incoming.getUsername().isBlank()) {
                    existing.setUsername(incoming.getUsername().trim());
                }
                if (incoming.getProfilePhoto() != null) {
                    existing.setProfilePhoto(incoming.getProfilePhoto());
                }
                if (incoming.getProfilePhotosJson() != null) {
                    existing.setProfilePhotosJson(incoming.getProfilePhotosJson());
                }
                if (incoming.getBio() != null) {
                    existing.setBio(incoming.getBio().trim());
                }
                if (incoming.getSearchable() != null) {
                    existing.setSearchable(incoming.getSearchable());
                }
                // SECURITY: Do not allow clients to self-verify via POST /users.
                existing.setProfileCompleted(incoming.isProfileCompleted());
                return userService.save(existing);
            }
        }
        if (incoming.getSearchable() == null) {
            incoming.setSearchable(true);
        }
        if (incoming.getStatus() == null || incoming.getStatus().isBlank()) {
            incoming.setStatus("ACTIVE");
        }
        incoming.setIsVerified(false);
        return userService.save(incoming);
    }

    // ---------------- Hidden Chats Secret Password (stored in `users` table as BCrypt hash) ----------------

    @PostMapping("/{id:\\d+}/hidden-password/set")
    public ResponseEntity<?> setHiddenPassword(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body
    ) {
        User user = userService.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "User not found."));
        }
        String newPassword = body.get("newPassword") != null
                ? body.get("newPassword").toString().trim()
                : (body.get("password") != null ? body.get("password").toString().trim() : "");
        if (newPassword.length() < 2) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 2 characters."));
        }
        String existingHash = user.getHiddenChatPasswordHash();
        if (existingHash != null && !existingHash.isBlank()) {
            String current = body.get("currentPassword") == null ? "" : body.get("currentPassword").toString().trim();
            if (current.isEmpty() || !passwordEncoder.matches(current, existingHash)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Current password is incorrect."));
            }
        }
        user.setHiddenChatPasswordHash(passwordEncoder.encode(newPassword));
        userService.save(user);
        return ResponseEntity.ok(Map.of("ok", true, "hasHiddenPassword", true));
    }

    @PostMapping("/{id:\\d+}/hidden-password/verify")
    public ResponseEntity<?> verifyHiddenPassword(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body
    ) {
        User user = userService.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "User not found."));
        }
        String hash = user.getHiddenChatPasswordHash();
        if (hash == null || hash.isBlank()) {
            return ResponseEntity.ok(Map.of("valid", false, "hasHiddenPassword", false));
        }
        String password = body.get("password") == null ? "" : body.get("password").toString().trim();
        boolean valid = !password.isEmpty() && passwordEncoder.matches(password, hash);
        return ResponseEntity.ok(Map.of("valid", valid, "hasHiddenPassword", true));
    }

    @PostMapping("/{id:\\d+}/hidden-password/reset")
    public ResponseEntity<?> resetHiddenPassword(@PathVariable Long id) {
        User user = userService.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "User not found."));
        }
        user.setHiddenChatPasswordHash(null);
        userService.save(user);
        return ResponseEntity.ok(Map.of("ok", true, "hasHiddenPassword", false));
    }

    // Fetch single user profile by numeric ID (always returns latest DP, Convo ID, bio — even if searchable=false)
    @GetMapping("/{id:\\d+}")
    public ResponseEntity<User> getUserById(@PathVariable Long id) {
        return userService.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Batch fetch user profiles by IDs (comma-separated, e.g. /users/batch?ids=1,2,3)
    @GetMapping("/batch")
    public List<User> getUsersByIds(@RequestParam List<Long> ids) {
        return userService.findAllByIds(ids);
    }

    // Username availability
    @GetMapping("/check-username")
    public boolean isUsernameAvailable(@RequestParam String username) {
        return userService.findByUsername(username).isEmpty();
    }

    // Search users by keyword (username OR fullName), honoring privacy `searchable` flag
    @GetMapping("/search")
    public List<User> searchUsers(@RequestParam String keyword) {
        return userService.searchUsers(keyword);
    }

    // Check email already exists
    @GetMapping("/check-email")
    public ResponseEntity<Boolean> checkEmail(@RequestParam String email) {
        boolean exists = userService.existsByEmail(email);
        return ResponseEntity.ok(exists);
    }
}
