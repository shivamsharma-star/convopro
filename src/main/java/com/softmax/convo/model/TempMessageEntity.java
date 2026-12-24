package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "temp_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TempMessageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String action;        // SEND / EDIT / DELETE
    private String messageId;

    private Long senderId;
    private Long receiverId;

    @Column(columnDefinition = "TEXT")
    private String payloadJson;   // JSON string

    private LocalDateTime createdAt = LocalDateTime.now();
}



//package com.softmax.convo.model;
//
//import jakarta.persistence.*;
//import lombok.*;
//
//import java.time.LocalDateTime;
//
//@Entity
//@Table(name = "temp_messages")
//@Getter
//@Setter
//@NoArgsConstructor
//@AllArgsConstructor
//public class TempMessageEntity {
//
//    @Id
//    @GeneratedValue(strategy = GenerationType.IDENTITY)
//    private Long id;
//
//    private String action;          // NEW_MESSAGE / EDIT / DELETE / REACTION
//    private String messageId;
//
//    private Long senderId;
//    private Long receiverId;
//
//    @Column(columnDefinition = "TEXT")
//    private String payloadJson;     // PURE JSON (no parsing issue)
//
//    private LocalDateTime createdAt = LocalDateTime.now();
//}
