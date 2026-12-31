package com.softmax.convo.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Business / Team Workspace entity.
 * Admins are stored as a JSON array string in `adminIdsJson` (e.g. "[1,5,12]").
 * Customers search a workspace by `workspaceCode` / `name` / `category` / `location`
 * and message it directly; admins see the inbox list of all customers who messaged it.
 */
@Entity
@Table(
        name = "workspaces",
        indexes = {
                @Index(name = "idx_workspaces_code", columnList = "workspaceCode", unique = true),
                @Index(name = "idx_workspaces_updated", columnList = "updatedAt")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Workspace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Unique searchable Workspace ID (e.g. "acme_store" or "WS-482190"). */
    @Column(nullable = false, unique = true, length = 64)
    private String workspaceCode;

    /** Workspace / Business display name. */
    @Column(nullable = false, length = 120)
    private String name;

    /** Optional business category (e.g. Store, Support, Clinic, Agency). */
    @Column(length = 80)
    private String category;

    /** Business location / address. */
    @Column(length = 240)
    private String location;

    /** Optional map pin latitude (WGS84). */
    @Column
    private Double latitude;

    /** Optional map pin longitude (WGS84). */
    @Column
    private Double longitude;

    /** When true, this workspace appears in public search results. When false, hidden from both search and public map. */
    @Column
    private Boolean isPublic = true;

    /** When true (and isPublic is true), this workspace is publicly visible on the Convo Map discovery screen. */
    @Column
    private Boolean showOnMap = false;

    /** About / description. */
    @Column(length = 600)
    private String about;

    /** Additional business info (hours, contact, website, etc.). */
    @Column(length = 600)
    private String extraInfo;

    /** Primary profile photo URL. */
    @Column(columnDefinition = "TEXT")
    private String avatarUrl;

    /** JSON array string of up to 5 workspace profile photo URLs. */
    @Column(columnDefinition = "TEXT")
    private String avatarPhotosJson;

    /** JSON array string of ALL admin user IDs (e.g. "[1,5,12]"). */
    @Column(columnDefinition = "TEXT", nullable = false)
    private String adminIdsJson = "[]";

    @Column(nullable = false)
    private Long createdBy;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
