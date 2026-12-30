package com.softmax.convo.repository;

import com.softmax.convo.model.GroupJoinRequest;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;

import java.util.List;
import java.util.Optional;

public interface GroupJoinRequestRepository extends JpaRepository<GroupJoinRequest, Long> {

    List<GroupJoinRequest> findByGroupIdAndStatusOrderByRequestedAtAsc(Long groupId, String status);

    Optional<GroupJoinRequest> findByGroupIdAndUserId(Long groupId, Long userId);

    long countByGroupIdAndStatus(Long groupId, String status);

    @Modifying
    @Transactional
    int deleteByGroupId(Long groupId);

    @Modifying
    @Transactional
    int deleteByGroupIdAndUserId(Long groupId, Long userId);
}
