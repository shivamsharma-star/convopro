package com.softmax.convo.model;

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

    /** JSON array string of up to 5 Google Drive DP URLs (Telegram-style gallery). */
    @Column(columnDefinition = "TEXT")
    private String profilePhotosJson;

    private boolean profileCompleted = false;

    private LocalDateTime lastSeenAt;
}
