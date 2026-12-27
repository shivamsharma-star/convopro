package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "group_members",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_group_member", columnNames = {"groupId", "userId"})
        },
        indexes = {
                @Index(name = "idx_group_members_group", columnList = "groupId"),
                @Index(name = "idx_group_members_user", columnList = "userId")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GroupMember {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_MEMBER = "MEMBER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long groupId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, length = 16)
    private String role = ROLE_MEMBER;

    @Column(nullable = false)
    private LocalDateTime joinedAt = LocalDateTime.now();
}
