package com.softmax.convo.service;

import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.repository.TempMessageRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class TempMessageService {

    private final TempMessageRepository repo;

    public TempMessageService(TempMessageRepository repo) {
        this.repo = repo;
    }

    /**
     * Persists a guaranteed event atomically. If an event with the same
     * (receiverId, action, messageId) already exists for NEW_MESSAGE,
     * returns the existing entity so sender retries never create duplicates.
     */
    @Transactional
    public TempMessageEntity saveOrGetExisting(TempMessageEntity msg) {
        if ("NEW_MESSAGE".equals(msg.getAction())
                && msg.getReceiverId() != null
                && msg.getMessageId() != null
                && !msg.getMessageId().isBlank()) {
            Optional<TempMessageEntity> existing =
                    repo.findFirstByReceiverIdAndActionAndMessageId(
                            msg.getReceiverId(),
                            msg.getAction(),
                            msg.getMessageId()
                    );
            if (existing.isPresent()) {
                return existing.get();
            }
        }
        return repo.save(msg);
    }

    public List<TempMessageEntity> getPendingForUser(Long userId) {
        return repo.findByReceiverIdOrderByCreatedAtAscIdAsc(userId);
    }

    public boolean isEventPending(Long receiverId, String eventId) {
        if (receiverId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        return repo.existsByReceiverIdAndEventId(receiverId, eventId);
    }

    @Transactional
    public void markAttempted(Long id) {
        if (id != null) {
            repo.markAttempted(id, LocalDateTime.now());
        }
    }

    /**
     * Deletes a single pending event ONLY after the owning receiver explicitly ACKs it.
     */
    @Transactional
    public boolean acknowledgeEvent(Long receiverId, String eventId) {
        if (receiverId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        return repo.deleteByReceiverIdAndEventId(receiverId, eventId) > 0;
    }

    /**
     * Also clears pending NEW_MESSAGE rows when the receiver sends ACK_DELIVERED
     * for that messageId (safe fallback even if ACK_EVENT was lost).
     */
    @Transactional
    public boolean acknowledgeNewMessageDelivered(Long receiverId, String messageId) {
        if (receiverId == null || messageId == null || messageId.isBlank()) {
            return false;
        }
        return repo.deleteByReceiverIdAndActionAndMessageId(
                receiverId,
                "NEW_MESSAGE",
                messageId
        ) > 0;
    }
}
