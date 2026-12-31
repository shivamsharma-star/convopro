package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "api_token_transactions",
        indexes = {
                @Index(name = "idx_api_tx_key", columnList = "apiKeyId"),
                @Index(name = "idx_api_tx_created", columnList = "createdAt")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApiTokenTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long apiKeyId;

    @Column(length = 64)
    private String packName;

    /** Positive for token pack credits, negative for API consumption. */
    @Column(nullable = false)
    private Long tokensDelta;

    @Column(nullable = false)
    private Long balanceAfter;

    @Column(length = 180)
    private String reason;

    @Column(length = 120)
    private String referenceId;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
