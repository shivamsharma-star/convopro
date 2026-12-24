package com.softmax.convo.service;

import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.repository.TempMessageRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TempMessageService {

    private final TempMessageRepository repo;

    public TempMessageService(TempMessageRepository repo) {
        this.repo = repo;
    }

    public void save(TempMessageEntity msg) {
        repo.save(msg);
    }

    public List<TempMessageEntity> getForUser(Long userId) {
        return repo.findByReceiverId(userId);
    }

    @Transactional
    public void deleteForUser(Long userId) {
        repo.deleteByReceiverId(userId);
    }
}
