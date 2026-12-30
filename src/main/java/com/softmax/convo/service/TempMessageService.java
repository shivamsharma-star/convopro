package com.softmax.convo.service;

import com.softmax.convo.model.GroupTempDelivery;
import com.softmax.convo.model.TempMessageEntity;
import com.softmax.convo.repository.GroupTempDeliveryRepository;
import com.softmax.convo.repository.TempMessageRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class TempMessageService {

    private final TempMessageRepository repo;
    private final GroupTempDeliveryRepository groupDeliveryRepo;

    public TempMessageService(
            TempMessageRepository repo,
            GroupTempDeliveryRepository groupDeliveryRepo
    ) {
        this.repo = repo;
        this.groupDeliveryRepo = groupDeliveryRepo;
    }

    /**
     * Persists a guaranteed 1-to-1 event atomically. If an event with the same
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

    /**
     * Persists ONE group event row in `temp_messages` under `groupId` and creates
     * lightweight delivery tracking rows for each recipient. The parent row stays
     * in `temp_messages` until EVERY recipient has explicitly ACKed it.
     */
    @Transactional
    public TempMessageEntity saveGroupEvent(
            TempMessageEntity msg,
            Collection<Long> recipientIds
    ) {
        if (recipientIds == null || recipientIds.isEmpty()) {
            return msg;
        }
        if ("GROUP_MESSAGE".equals(msg.getAction())
                && msg.getGroupId() != null
                && msg.getMessageId() != null
                && !msg.getMessageId().isBlank()) {
            Optional<TempMessageEntity> existing =
                    repo.findFirstByGroupIdAndActionAndMessageId(
                            msg.getGroupId(),
                            msg.getAction(),
                            msg.getMessageId()
                    );
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        TempMessageEntity saved = repo.save(msg);
        LocalDateTime now = LocalDateTime.now();
        Set<Long> uniqueRecipients = new LinkedHashSet<>(recipientIds);
        List<GroupTempDelivery> rows = new ArrayList<>(uniqueRecipients.size());
        for (Long rid : uniqueRecipients) {
            if (rid == null) continue;
            GroupTempDelivery d = new GroupTempDelivery();
            d.setEventId(saved.getEventId());
            d.setGroupId(saved.getGroupId());
            d.setRecipientId(rid);
            d.setCreatedAt(now);
            rows.add(d);
        }
        if (!rows.isEmpty()) {
            groupDeliveryRepo.saveAll(rows);
        }
        return saved;
    }

    public List<TempMessageEntity> getPendingForUser(Long userId) {
        return repo.findByReceiverIdOrderByCreatedAtAscIdAsc(userId);
    }

    public List<TempMessageEntity> getPendingGroupEventsForUser(Long userId) {
        List<String> eventIds = groupDeliveryRepo.findPendingEventIdsByRecipientId(userId);
        if (eventIds == null || eventIds.isEmpty()) {
            return List.of();
        }
        return repo.findByEventIdInOrderByCreatedAtAscIdAsc(eventIds);
    }

    public boolean isEventPending(Long receiverId, String eventId) {
        if (receiverId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        return repo.existsByReceiverIdAndEventId(receiverId, eventId);
    }

    public boolean isGroupEventPendingForUser(Long recipientId, String eventId) {
        if (recipientId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        return groupDeliveryRepo.existsByEventIdAndRecipientId(eventId, recipientId);
    }

    @Transactional
    public void markAttempted(Long id) {
        if (id != null) {
            repo.markAttempted(id, LocalDateTime.now());
        }
    }

    /**
     * Deletes a single pending 1-to-1 event ONLY after the owning receiver explicitly ACKs it.
     */
    @Transactional
    public boolean acknowledgeEvent(Long receiverId, String eventId) {
        if (receiverId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        return repo.deleteByReceiverIdAndEventId(receiverId, eventId) > 0;
    }

    /**
     * Records a group member's ACK. Deletes the parent `temp_messages` row ONLY
     * once EVERY pending recipient in `group_temp_deliveries` has received it.
     */
    @Transactional
    public boolean acknowledgeGroupEvent(Long recipientId, String eventId) {
        if (recipientId == null || eventId == null || eventId.isBlank()) {
            return false;
        }
        int deleted = groupDeliveryRepo.deleteByEventIdAndRecipientId(eventId, recipientId);
        long remaining = groupDeliveryRepo.countByEventId(eventId);
        if (remaining == 0L) {
            repo.deleteByEventId(eventId);
        }
        return deleted > 0;
    }

    /**
     * Removes ALL undelivered pending group deliveries for a user who left/was removed
     * from a group, and cleans up any parent `temp_messages` rows that now have zero
     * remaining recipients. Also cleans up direct rows targeting that group if any.
     */
    @Transactional
    public void cleanupRemovedGroupMember(Long groupId, Long userId) {
        if (groupId == null || userId == null) return;
        List<String> eventIds = groupDeliveryRepo.findDistinctEventIdsByGroupId(groupId);
        groupDeliveryRepo.deleteByGroupIdAndRecipientId(groupId, userId);
        for (String eid : eventIds) {
            if (groupDeliveryRepo.countByEventId(eid) == 0L) {
                repo.deleteByEventId(eid);
            }
        }
    }

    /**
     * Deletes all pending rows for a deleted group.
     */
    @Transactional
    public void cleanupDeletedGroup(Long groupId) {
        if (groupId == null) return;
        groupDeliveryRepo.deleteByGroupId(groupId);
        repo.deleteByGroupId(groupId);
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

    /**
     * Looks up the original sender of a group message before clearing the recipient's
     * pending delivery row (safe fallback if receiverId is omitted on ACK_DELIVERED / ACK_SEEN).
     */
    public Long findGroupMessageSenderId(String eventId, Long groupId, String messageId) {
        if (eventId != null && !eventId.isBlank()) {
            Optional<TempMessageEntity> byEvent = repo.findFirstByEventId(eventId);
            if (byEvent.isPresent() && byEvent.get().getSenderId() != null) {
                return byEvent.get().getSenderId();
            }
        }
        if (groupId != null && messageId != null && !messageId.isBlank()) {
            Optional<TempMessageEntity> byMsg =
                    repo.findFirstByGroupIdAndActionAndMessageId(groupId, "GROUP_MESSAGE", messageId);
            if (byMsg.isPresent() && byMsg.get().getSenderId() != null) {
                return byMsg.get().getSenderId();
            }
        }
        return null;
    }

    /**
     * Fallback ACK for a group message using (groupId, messageId).
     */
    @Transactional
    public boolean acknowledgeGroupMessageDelivered(
            Long recipientId,
            Long groupId,
            String messageId
    ) {
        if (recipientId == null || groupId == null || messageId == null || messageId.isBlank()) {
            return false;
        }
        Optional<TempMessageEntity> existing =
                repo.findFirstByGroupIdAndActionAndMessageId(groupId, "GROUP_MESSAGE", messageId);
        if (existing.isEmpty()) return false;
        return acknowledgeGroupEvent(recipientId, existing.get().getEventId());
    }
}
