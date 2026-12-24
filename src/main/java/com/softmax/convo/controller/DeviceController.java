package com.softmax.convo.controller;

import com.softmax.convo.model.User;
import com.softmax.convo.model.UserDevice;
import com.softmax.convo.service.UserDeviceService;
import com.softmax.convo.service.UserService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/devices")
public class DeviceController {

    private final UserDeviceService deviceService;
    private final UserService userService;

    public DeviceController(UserDeviceService deviceService,
                            UserService userService) {
        this.deviceService = deviceService;
        this.userService = userService;
    }

    /**
     * Register / Update device FCM token
     */
    @PostMapping("/register")
    public UserDevice registerDevice(
            @RequestParam String email,
            @RequestParam String fcmToken,
            @RequestParam String platform
    ) {

        User user = userService.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // 🔥 same token already exists → update
        UserDevice device = deviceService.findByFcmToken(fcmToken)
                .orElse(new UserDevice());

        device.setUser(user);
        device.setFcmToken(fcmToken);
        device.setPlatform(platform);
        device.setActive(true);

        return deviceService.save(device);
    }

    /**
     * Deactivate device on logout / uninstall
     */
    @PostMapping("/deactivate")
    public void deactivateDevice(@RequestParam String fcmToken) {
        deviceService.findByFcmToken(fcmToken)
                .ifPresent(deviceService::deactivateDevice);
    }
}
