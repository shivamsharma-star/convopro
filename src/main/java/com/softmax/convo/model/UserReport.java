package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_reports")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long reporterId;

    private String reporterName;

    @Column(nullable = false)
    private Long reportedUserId;

    private String reportedUserName;

    private Long groupId;

    private Long workspaceId;

    @Column(length = 120)
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String note;

    /** JSON array of up to 4 forwarded recent messages attached as evidence. */
    @Column(columnDefinition = "TEXT")
    private String recentMessagesJson;

    /** OPEN | ACTION_TAKEN | DISMISSED */
    @Column(length = 32)
    private String status = "OPEN";

    /** NONE | WARN | SET_PENDING | BAN | ACTIVATE | DISMISS */
    @Column(length = 32)
    private String adminAction = "NONE";

    @Column(columnDefinition = "TEXT")
    private String adminNote;

    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime resolvedAt;
}
