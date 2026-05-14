package com.kulindu.eventservice.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.kulindu.eventservice.entity.Event;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Data Transfer Objects — separates the API contract from the JPA entity.
 *
 * Why separate DTOs from entities?
 * - Entity fields change for DB reasons (indexes, constraints).
 *   API contract should be stable independently.
 * - Prevents accidental exposure of internal fields (e.g. status, timestamps).
 * - Validation annotations belong on the request DTO, not the entity.
 */
public class EventDto {

    // ── Request DTO (client → Event Management Service) ───────────────────

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateEventRequest {

        @NotBlank(message = "Title is required")
        @Size(max = 255, message = "Title must not exceed 255 characters")
        private String title;

        private String description;

        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        private LocalDateTime scheduledAt;

        @NotBlank(message = "createdBy is required")
        private String createdBy;
    }

    // ── Response DTO (Event Management Service → client) ──────────────────

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EventResponse {

        private Long eventId;
        private String title;
        private String description;

        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        private LocalDateTime scheduledAt;

        private String createdBy;
        private String status;

        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        private LocalDateTime createdAt;

        // Factory method — converts entity to response DTO
        public static EventResponse from(Event event) {
            return EventResponse.builder()
                    .eventId(event.getEventId())
                    .title(event.getTitle())
                    .description(event.getDescription())
                    .scheduledAt(event.getScheduledAt())
                    .createdBy(event.getCreatedBy())
                    .status(event.getStatus().name())
                    .createdAt(event.getCreatedAt())
                    .build();
        }
    }

    // ── Queue Message DTO (Event Management Service → RabbitMQ → Notification Service) ──

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EventMessage {

        private Long eventId;
        private String title;
        private String description;
        private String createdBy;

        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        private LocalDateTime scheduledAt;

        // Factory method — builds queue message from entity
        public static EventMessage from(Event event) {
            return EventMessage.builder()
                    .eventId(event.getEventId())
                    .title(event.getTitle())
                    .description(event.getDescription())
                    .createdBy(event.getCreatedBy())
                    .scheduledAt(event.getScheduledAt())
                    .build();
        }
    }
}
