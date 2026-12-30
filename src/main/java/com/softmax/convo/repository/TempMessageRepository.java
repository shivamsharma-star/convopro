package com.softmax.convo.repository;

import com.softmax.convo.model.TempMessageEntity;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TempMessageRepository
        extends JpaRepository<TempMessageEntity, Long> {

    List<TempMessageEntity> findByReceiverIdOrderByCreatedAtAscIdAsc(Long receiverId);

    List<TempMessageEntity> findByEventIdInOrderByCreatedAtAscIdAsc(Collection<String> eventIds);

    Optional<TempMessageEntity> findFirstByReceiverIdAndActionAndMessageId(
            Long receiverId,
            String action,
            String messageId
    );

    Optional<TempMessageEntity> findFirstByEventId(String eventId);

    Optional<TempMessageEntity> findFirstByGroupIdAndActionAndMessageId(
            Long groupId,
            String action,
            String messageId
    );

    boolean existsByReceiverIdAndEventId(Long receiverId, String eventId);

    boolean existsByEventId(String eventId);

    @Modifying
    @Transactional
    @Query("delete from TempMessageEntity t where t.receiverId = :rid and t.eventId = :eid")
    int deleteByReceiverIdAndEventId(
            @Param("rid") Long receiverId,
            @Param("eid") String eventId
    );

    @Modifying
    @Transactional
    @Query("delete from TempMessageEntity t where t.eventId = :eid")
    int deleteByEventId(@Param("eid") String eventId);

    @Modifying
    @Transactional
    @Query("delete from TempMessageEntity t where t.groupId = :gid")
    int deleteByGroupId(@Param("gid") Long groupId);

    @Modifying
    @Transactional
    @Query("delete from TempMessageEntity t where t.receiverId = :rid and t.action = :action and t.messageId = :mid")
    int deleteByReceiverIdAndActionAndMessageId(
            @Param("rid") Long receiverId,
            @Param("action") String action,
            @Param("mid") String messageId
    );

    @Modifying
    @Transactional
    @Query("update TempMessageEntity t set t.retryCount = t.retryCount + 1, t.lastAttemptAt = :now where t.id = :id")
    int markAttempted(
            @Param("id") Long id,
            @Param("now") LocalDateTime now
    );
}
