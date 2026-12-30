package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "group_join_requests",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_group_join_req_group_user", columnNames = {"groupId", "userId"})
        },
        indexes = {
                @Index(name = "idx_group_join_req_group_status", columnList = "groupId,status"),
                @Index(name = "idx_group_join_req_user", columnList = "userId")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GroupJoinRequest {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long groupId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, length = 20)
    private String status = STATUS_PENDING;

    @Column(nullable = false)
    private LocalDateTime requestedAt = LocalDateTime.now();
}
