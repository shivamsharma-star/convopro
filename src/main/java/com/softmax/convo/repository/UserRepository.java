package com.softmax.convo.repository;

import com.softmax.convo.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    // Firebase login primary lookup
    Optional<User> findByEmailIgnoreCase(String email);

    // Username availability
    Optional<User> findByUsername(String username);

    // UUID public id lookup
    Optional<User> findByUserUuid(String userUuid);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUsername(String username);

    Optional<User> findByEmail(String email);

    // Search by username OR fullName (case-insensitive)
    List<User> findByUsernameContainingIgnoreCaseOrFullNameContainingIgnoreCase(
            String username,
            String fullName
    );

    @Modifying
    @Query("update User u set u.lastSeenAt = :lastSeenAt where u.id = :userId")
    int updateLastSeenAt(
            @Param("userId") Long userId,
            @Param("lastSeenAt") LocalDateTime lastSeenAt
    );
}
