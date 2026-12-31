package com.softmax.convo.repository;

import com.softmax.convo.model.AdminUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AdminUserRepository extends JpaRepository<AdminUser, Long> {
    Optional<AdminUser> findByUser_Id(Long userId);
    boolean existsByUser_Id(Long userId);
    void deleteByUser_Id(Long userId);
}
