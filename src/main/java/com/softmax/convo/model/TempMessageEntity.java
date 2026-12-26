package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "temp_messages",
        indexes = {
                @Index(name = "idx_temp_msg_receiver", columnList = "receiverId"),
                @Index(name = "idx_temp_msg_event_id", columnList = "eventId", unique = true),
                @Index(name = "idx_temp_msg_lookup", columnList = "receiverId,action,messageId")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TempMessageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, length = 64)
    private String eventId;       // Unique server delivery envelope ID (deleted ONLY after client ACK)

    @Column(length = 40)
    private String action;        // NEW_MESSAGE / EDIT_MESSAGE / DELETE_MESSAGE / REACTION / ACK_DELIVERED / ACK_SEEN / CALL_MISSED

    @Column(length = 128)
    private String messageId;

    private Long senderId;
    private Long receiverId;

    @Column(columnDefinition = "TEXT")
    private String payloadJson;   // Full WsPayload JSON string (includes payload.eventId)

    private int retryCount = 0;

    private LocalDateTime lastAttemptAt;

    private LocalDateTime createdAt = LocalDateTime.now();
}
