package com.softmax.convo.repository;

import com.softmax.convo.model.ChatGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChatGroupRepository extends JpaRepository<ChatGroup, Long> {
    List<ChatGroup> findByIdInOrderByUpdatedAtDesc(Collection<Long> ids);

    Optional<ChatGroup> findByInviteLink(String inviteLink);
}
