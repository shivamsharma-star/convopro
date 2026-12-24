package com.softmax.convo.service;

import com.softmax.convo.model.User;
import com.softmax.convo.model.UserDevice;
import com.softmax.convo.repository.UserDeviceRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class UserDeviceService {

    private final UserDeviceRepository deviceRepository;

    public UserDeviceService(UserDeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    // ================= LOGIN / DEVICE MANAGEMENT =================

    /**
     * 🔥 Logout from all devices of a user
     * (single-device rule support)
     */
    public void deactivateAllDevices(Long userId) {
        deviceRepository.deactivateAllByUserId(userId);
    }

    /**
     * 🔥 Register OR Update device
     * RULE:
     * - Same user → SAME ROW UPDATE
     * - First login → INSERT
     */
    public UserDevice registerOrUpdateDevice(
            User user,
            String fcmToken,
            String platform
    ) {

        // find existing device row (active OR inactive)
        UserDevice device = deviceRepository
                .findFirstByUser_Id(user.getId())
                .orElseGet(UserDevice::new);

        device.setUser(user);
        device.setFcmToken(fcmToken);
        device.setPlatform(platform);
        device.setActive(true);

        return deviceRepository.save(device);
    }

    // ================= READ =================

    /**
     * WS / Chat use-case
     */
    public List<UserDevice> getActiveDevices(User user) {
        return deviceRepository.findByUserAndActiveTrue(user);
    }

    /**
     * FCM use-case (userId only)
     */
    public List<UserDevice> getActiveDevices(Long userId) {
        return deviceRepository.findByUser_IdAndActiveTrue(userId);
    }

    public Optional<UserDevice> findByFcmToken(String fcmToken) {
        return deviceRepository.findByFcmToken(fcmToken);
    }

    // ================= GENERIC WRITE =================

    public UserDevice save(UserDevice device) {
        return deviceRepository.save(device);
    }

    public void deactivateDevice(UserDevice device) {
        device.setActive(false);
        deviceRepository.save(device);
    }
}
