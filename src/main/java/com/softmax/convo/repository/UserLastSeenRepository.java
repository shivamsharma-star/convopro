package com.softmax.convo.repository;

import com.softmax.convo.model.UserLastSeen;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserLastSeenRepository extends JpaRepository<UserLastSeen, Long> {
}
