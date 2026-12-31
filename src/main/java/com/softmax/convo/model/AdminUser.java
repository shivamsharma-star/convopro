package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Convo Platform Admin table.
 * Only users whose `user_id` FK exists in this table can access the website Admin Panel (/admin/**).
 */
@Entity
@Table(
        name = "convo_admins",
        indexes = {
                @Index(name = "idx_convo_admins_user_id", columnList = "user_id", unique = true)
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AdminUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Foreign key referencing users(id). */
    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            unique = true,
            foreignKey = @ForeignKey(name = "fk_convo_admins_user")
    )
    private User user;

    @Column(nullable = false, length = 32)
    private String role = "ADMIN";

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
