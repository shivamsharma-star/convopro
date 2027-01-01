package com.softmax.convo.controller;

import com.softmax.convo.model.User;
import com.softmax.convo.model.UserDevice;
import com.softmax.convo.service.UserDeviceService;
import com.softmax.convo.service.UserService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final UserService userService;
    private final UserDeviceService deviceService;

    public AuthController(UserService userService,
                          UserDeviceService deviceService) {
        this.userService = userService;
        this.deviceService = deviceService;
    }

    /**
     * 🔥 Firebase Login (FINAL)
     * - JSON body
     * - username JSON se aayega (fallback auto-generate)
     * - single-device enforced
     * - same user → same device row UPDATE
     */
    @PostMapping("/firebase-login")
    public UserDevice firebaseLogin(@RequestBody Map<String, Object> body) {

        String email = (String) body.get("email");
        String username = (String) body.get("username");
        String name = (String) body.get("name");
        String photoUrl = (String) body.get("photoUrl");
        String firebaseUid = (String) body.get("firebaseUid");
        String fcmToken = (String) body.get("fcmToken");
        String platform = (String) body.get("platform");

        // 🔒 basic validation
        if (email == null || fcmToken == null || platform == null) {
            throw new RuntimeException("email, fcmToken and platform are required");
        }

        // 1️⃣ find or create user
        User user = userService.findByEmail(email)
                .orElseGet(() -> {
                    User u = new User();
                    u.setEmail(email);
                    u.setFullName(name);
                    u.setProfilePhoto(photoUrl);
                    u.setUserUuid(firebaseUid);

                    // username JSON se OR auto-generate
                    if (username != null && !username.trim().isEmpty()) {
                        u.setUsername(username.trim());
                    } else {
                        String autoUsername =
                                email.split("@")[0] + "_" + (System.currentTimeMillis() % 10000);
                        u.setUsername(autoUsername);
                    }

                    u.setStatus("ACTIVE");
                    u.setProfileCompleted(false);
                    return userService.save(u);
                });

        if ("BANNED".equalsIgnoreCase(user.getStatus())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Your account has been banned by an administrator."
            );
        }

        // 2️⃣ logout all old devices (single-device rule)
        deviceService.deactivateAllDevices(user.getId());

        // 3️⃣ register / update current device (NO new row)
        return deviceService.registerOrUpdateDevice(
                user,
                fcmToken,
                platform
        );
    }

    /**
     * 🔥 Logout API (JSON)
     * - user ke sab devices inactive
     * - manual logout / session expire ke liye
     */
    @PostMapping("/logout")
    public void logout(@RequestBody Map<String, Object> body) {

        String email = (String) body.get("email");

        if (email == null) {
            throw new RuntimeException("email is required");
        }

        User user = userService.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        deviceService.deactivateAllDevices(user.getId());
    }

    /**
     * 🧪 Test-only email login (KEEP AS-IS)
     */
    @PostMapping("/login")
    public User login(@RequestParam String email) {
        Optional<User> user = userService.findByEmail(email);
        return user.orElseThrow(() -> new RuntimeException("User not found"));
    }
}
