package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Paid Developer API Key for external platforms using Convo API & @softmax/convo-sdk.
 * Raw API keys ("ck_live_...") are shown ONLY once at creation; only SHA-256 hash is stored.
 */
@Entity
@Table(
        name = "developer_api_keys",
        indexes = {
                @Index(name = "idx_dev_key_hash", columnList = "keyHash", unique = true),
                @Index(name = "idx_dev_key_owner", columnList = "ownerUserId")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DeveloperApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Visible prefix for UI identification, e.g. "ck_live_9f2a1b4c". */
    @Column(nullable = false, length = 32)
    private String keyPrefix;

    /** SHA-256 hex digest of the full secret key. */
    @Column(nullable = false, unique = true, length = 64)
    private String keyHash;

    @Column(nullable = false, length = 120)
    private String label;

    /** Owner Convo User ID (account holder who bought token packs). */
    @Column(nullable = false)
    private Long ownerUserId;

    /** Optional default Workspace ID bound to this key for website -> workspace chat/calls. */
    @Column
    private Long workspaceId;

    /** Remaining API tokens available on this key. */
    @Column(nullable = false)
    private Long tokenBalance = 0L;

    /** Cumulative tokens consumed across all API calls. */
    @Column(nullable = false)
    private Long totalUsedTokens = 0L;

    @Column(nullable = false)
    private Boolean active = true;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column
    private LocalDateTime lastUsedAt;
}
