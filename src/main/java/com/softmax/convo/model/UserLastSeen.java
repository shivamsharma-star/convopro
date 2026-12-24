package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_last_seen")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserLastSeen {

    @Id
    private Long userId;

    private LocalDateTime lastSeenAt;
}
