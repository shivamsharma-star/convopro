package com.softmax.convo.repository;

import com.softmax.convo.model.User;
import com.softmax.convo.model.UserDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserDeviceRepository extends JpaRepository<UserDevice, Long> {

    // 🔹 EXISTING (as-is)
    List<UserDevice> findByUserAndActiveTrue(User user);

    Optional<UserDevice> findByFcmToken(String fcmToken);

    // 🔹 EXISTING (FCM use-case)
    List<UserDevice> findByUser_IdAndActiveTrue(Long userId);

    // 🔥🔥 FIXED: single-device logout (IMPORTANT)
    @Modifying
    @Transactional
    @Query(
            "UPDATE UserDevice d " +
                    "SET d.active = false " +
                    "WHERE d.user.id = :userId"
    )
    void deactivateAllByUserId(@Param("userId") Long userId);

    // 🔥🔥🔥 device UPDATE instead of INSERT
    Optional<UserDevice> findFirstByUser_Id(Long userId);
}
