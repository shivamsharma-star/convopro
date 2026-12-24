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

    // Create user (first time)
    @PostMapping
    public User createUser(@RequestBody User user) {
        return userService.save(user);
    }

    // Username availability
    @GetMapping("/check-username")
    public boolean isUsernameAvailable(@RequestParam String username) {
        return userService.findByUsername(username).isEmpty();
    }

    // ===================== 🔥 SEARCH FEATURE =====================
    // Search users by keyword (username OR fullName)
    @GetMapping("/search")
    public List<User> searchUsers(@RequestParam String keyword) {
        return userService.searchUsers(keyword);
    }

    //check user already exsist or not

    @GetMapping("/check-email")
    public ResponseEntity<Boolean> checkEmail(
            @RequestParam String email
    ) {
        boolean exists = userService.existsByEmail(email);
        return ResponseEntity.ok(exists);
    }

}



//package com.softmax.convo.controller;
//
//import com.softmax.convo.model.User;
//import com.softmax.convo.service.UserService;
//import org.springframework.web.bind.annotation.*;
//
//@RestController
//@RequestMapping("/users")
//public class UserController {
//
//    private final UserService userService;
//
//    public UserController(UserService userService) {
//        this.userService = userService;
//    }
//
//    //api for firebase login and device controll system...
//
//
//    // Create user (first time)
//    @PostMapping
//    public User createUser(@RequestBody User user) {
//        return userService.save(user);
//    }
//
//    // Username availability
//    @GetMapping("/check-username")
//    public boolean isUsernameAvailable(@RequestParam String username) {
//        return userService.findByUsername(username).isEmpty();
//    }
//}
