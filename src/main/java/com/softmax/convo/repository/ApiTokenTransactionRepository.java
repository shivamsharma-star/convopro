package com.softmax.convo.repository;

import com.softmax.convo.model.ApiTokenTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApiTokenTransactionRepository extends JpaRepository<ApiTokenTransaction, Long> {
    List<ApiTokenTransaction> findTop25ByApiKeyIdOrderByCreatedAtDesc(Long apiKeyId);
}
