package com.softmax.convo.service;

import com.softmax.convo.repository.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class LastSeenService {

    private final UserRepository userRepository;

    public LastSeenService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional
    public LocalDateTime updateLastSeen(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        userRepository.updateLastSeenAt(userId, now);
        return now;
    }
}
