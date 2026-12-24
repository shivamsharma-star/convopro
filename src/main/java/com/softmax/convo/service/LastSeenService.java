package com.softmax.convo.service;

import com.softmax.convo.model.UserLastSeen;
import com.softmax.convo.repository.UserLastSeenRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class LastSeenService {

    private final UserLastSeenRepository repository;

    public LastSeenService(UserLastSeenRepository repository) {
        this.repository = repository;
    }

    public void updateLastSeen(Long userId) {
        UserLastSeen lastSeen = new UserLastSeen(userId, LocalDateTime.now());
        repository.save(lastSeen);
    }
}
