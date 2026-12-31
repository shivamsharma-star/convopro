package com.softmax.convo.repository;

import com.softmax.convo.model.DeveloperApiKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeveloperApiKeyRepository extends JpaRepository<DeveloperApiKey, Long> {
    Optional<DeveloperApiKey> findByKeyHashAndActiveTrue(String keyHash);
    List<DeveloperApiKey> findByOwnerUserIdOrderByCreatedAtDesc(Long ownerUserId);
}
