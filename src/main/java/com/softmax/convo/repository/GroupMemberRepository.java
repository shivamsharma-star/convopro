package com.softmax.convo.repository;

import com.softmax.convo.model.GroupMember;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {

    List<GroupMember> findByGroupIdOrderByJoinedAtAsc(Long groupId);

    List<GroupMember> findByGroupIdInOrderByJoinedAtAsc(Collection<Long> groupIds);

    List<GroupMember> findByUserId(Long userId);

    Optional<GroupMember> findByGroupIdAndUserId(Long groupId, Long userId);

    boolean existsByGroupIdAndUserId(Long groupId, Long userId);

    @Query("select m.userId from GroupMember m where m.groupId = :gid")
    List<Long> findMemberUserIds(@Param("gid") Long groupId);

    @Query("select m.groupId from GroupMember m where m.userId = :uid")
    List<Long> findGroupIdsByUserId(@Param("uid") Long userId);

    @Modifying
    @Transactional
    int deleteByGroupIdAndUserId(Long groupId, Long userId);

    @Modifying
    @Transactional
    int deleteByGroupId(Long groupId);
}
