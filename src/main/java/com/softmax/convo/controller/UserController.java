package com.softmax.convo.controller;

import com.softmax.convo.model.User;
import com.softmax.convo.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;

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
        incoming.setIsVerified(false);
        return userService.save(incoming);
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
