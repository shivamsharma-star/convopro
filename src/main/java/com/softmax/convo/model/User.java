package com.softmax.convo.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String userUuid = UUID.randomUUID().toString();

    @Column(unique = true, nullable = false)
    private String email;

    @Column(unique = true, nullable = false)
    private String username;

    private String fullName;

    @Column(columnDefinition = "TEXT")
    private String profilePhoto;

    /** JSON array string of up to 2 Media Wallet DP URLs. */
    @Column(columnDefinition = "TEXT")
    private String profilePhotosJson;

    /** Short user note / about line shown on profile. */
    @Column(length = 280)
    private String bio;

    /** Privacy: when false, user will NOT appear in name/number search results. */
    private Boolean searchable = true;

    /** Admin-controlled verification badge (blue tick). Never self-editable via API. */
    @JsonProperty("isVerified")
    private Boolean isVerified = false;

    /** Account moderation status controlled by admins: ACTIVE | PENDING | BANNED. */
    @Column(length = 24)
    private String status = "ACTIVE";

    /** BCrypt hash of user's secret Hidden Chats password. Never exposed via JSON. */
    @JsonIgnore
    @Column(length = 255)
    private String hiddenChatPasswordHash;

    @JsonProperty("hasHiddenPassword")
    public boolean isHasHiddenPassword() {
        return hiddenChatPasswordHash != null && !hiddenChatPasswordHash.isBlank();
    }

    private boolean profileCompleted = false;

    private LocalDateTime lastSeenAt;
}
