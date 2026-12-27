package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Tracks per-member delivery of a single group event stored in `temp_messages`
 * under `groupId`. When the last member ACKs `eventId`, both this tracking row
 * AND the parent `temp_messages` row are atomically deleted.
 */
@Entity
@Table(
        name = "group_temp_deliveries",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_group_temp_event_recipient", columnNames = {"eventId", "recipientId"})
        },
        indexes = {
                @Index(name = "idx_group_temp_recipient", columnList = "recipientId,createdAt"),
                @Index(name = "idx_group_temp_event", columnList = "eventId"),
                @Index(name = "idx_group_temp_group", columnList = "groupId")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GroupTempDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String eventId;

    @Column(nullable = false)
    private Long groupId;

    @Column(nullable = false)
    private Long recipientId;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
