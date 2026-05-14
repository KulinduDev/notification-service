package com.kulindu.eventservice.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Event entity — maps directly to the events table in MySQL.
 *
 * Status lifecycle:
 *   PENDING     → event created, message not yet acknowledged by Notification Service
 *   PROCESSING  → Notification Service has picked up the message
 *   SENT        → Firebase confirmed delivery
 *   FAILED      → Firebase returned errors for all tokens
 */
@Entity
@Table(name = "events")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    /**
     * Enum stored as string in DB for readability.
     * Never store enums as ordinal — adding a value mid-list breaks all existing rows.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    @Builder.Default
    private EventStatus status = EventStatus.PENDING;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum EventStatus {
        PENDING, PROCESSING, SENT, FAILED
    }
}
