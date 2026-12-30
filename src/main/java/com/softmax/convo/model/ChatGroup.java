package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "chat_groups",
        indexes = {
                @Index(name = "idx_chat_groups_admin", columnList = "adminId"),
                @Index(name = "idx_chat_groups_updated", columnList = "updatedAt"),
                @Index(name = "idx_chat_groups_invite", columnList = "inviteLink", unique = true)
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(columnDefinition = "TEXT")
    private String avatarUrl;

    /** JSON array string of up to 5 group profile photo URLs. */
    @Column(columnDefinition = "TEXT")
    private String avatarPhotosJson;

    /** Unique shareable group invite link / code. */
    @Column(unique = true, length = 96)
    private String inviteLink;

    /** Primary creator/admin ID (kept for backwards compatibility & index). */
    @Column(nullable = false)
    private Long adminId;

    /** JSON array string of all group admin user IDs (e.g. "[1,5,12]"). */
    @Column(columnDefinition = "TEXT")
    private String adminIdsJson;

    /** When false, join code is disabled and no new members can join via code. */
    private Boolean allowCodeJoin = true;

    /** When true, joining via code creates a pending request for admin approval first. */
    private Boolean requireAdminApproval = true;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
