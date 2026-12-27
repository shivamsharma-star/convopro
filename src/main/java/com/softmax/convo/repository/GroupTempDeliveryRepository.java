package com.softmax.convo.repository;

import com.softmax.convo.model.GroupTempDelivery;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GroupTempDeliveryRepository extends JpaRepository<GroupTempDelivery, Long> {

    @Query("select d.eventId from GroupTempDelivery d where d.recipientId = :uid order by d.createdAt asc, d.id asc")
    List<String> findPendingEventIdsByRecipientId(@Param("uid") Long recipientId);

    boolean existsByEventIdAndRecipientId(String eventId, Long recipientId);

    long countByEventId(String eventId);

    @Modifying
    @Transactional
    @Query("delete from GroupTempDelivery d where d.eventId = :eid and d.recipientId = :uid")
    int deleteByEventIdAndRecipientId(
            @Param("eid") String eventId,
            @Param("uid") Long recipientId
    );

    @Modifying
    @Transactional
    @Query("delete from GroupTempDelivery d where d.groupId = :gid and d.recipientId = :uid")
    int deleteByGroupIdAndRecipientId(
            @Param("gid") Long groupId,
            @Param("uid") Long recipientId
    );

    @Modifying
    @Transactional
    @Query("delete from GroupTempDelivery d where d.groupId = :gid")
    int deleteByGroupId(@Param("gid") Long groupId);

    @Query("select distinct d.eventId from GroupTempDelivery d where d.groupId = :gid")
    List<String> findDistinctEventIdsByGroupId(@Param("gid") Long groupId);
}
