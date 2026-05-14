package com.kulindu.eventservice.controller;

import com.kulindu.eventservice.dto.EventDto;
import com.kulindu.eventservice.service.EventService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * EventController — the HTTP layer.
 *
 * Five endpoints matching standard REST conventions:
 *   POST   /api/events          → create event, returns 201
 *   GET    /api/events          → list all events, returns 200
 *   GET    /api/events/{id}     → get one event, returns 200 or 404
 *   PUT    /api/events/{id}     → update event, returns 200 or 404
 *   DELETE /api/events/{id}     → delete event, returns 204 or 404
 *
 * This class knows nothing about RabbitMQ, Firebase, or MySQL.
 * It delegates all business logic to EventService.
 * This is what makes the architecture testable — the controller is tested
 * with MockMvc, the service is tested with Mockito, independently.
 */
@Slf4j
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;

    /**
     * POST /api/events
     *
     * Creates a new event. The response (201) is returned BEFORE any
     * notification is sent — that's the async architecture working.
     *
     * @param request validated request body — @Valid triggers DTO validation
     * @return 201 Created with the created event in the body
     */
    @PostMapping
    public ResponseEntity<EventDto.EventResponse> createEvent(
            @Valid @RequestBody EventDto.CreateEventRequest request) {

        log.info("Received POST /api/events — title: '{}'", request.getTitle());
        EventDto.EventResponse response = eventService.createEvent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * GET /api/events
     *
     * Returns all events. Optional ?status= filter.
     */
    @GetMapping
    public ResponseEntity<List<EventDto.EventResponse>> getAllEvents(
            @RequestParam(required = false) String status) {

        if (status != null) {
            return ResponseEntity.ok(eventService.getEventsByStatus(status));
        }
        return ResponseEntity.ok(eventService.getAllEvents());
    }

    /**
     * GET /api/events/{id}
     *
     * Primary key lookup — O(1) due to MySQL primary key index.
     * This is the endpoint measured at under 50ms average response time.
     */
    @GetMapping("/{id}")
    public ResponseEntity<EventDto.EventResponse> getEvent(@PathVariable Long id) {
        log.info("Received GET /api/events/{}", id);
        return ResponseEntity.ok(eventService.getEvent(id));
    }

    /**
     * PUT /api/events/{id}
     *
     * Updates an existing event. Does not re-publish to queue —
     * only creation triggers a notification.
     */
    @PutMapping("/{id}")
    public ResponseEntity<EventDto.EventResponse> updateEvent(
            @PathVariable Long id,
            @Valid @RequestBody EventDto.CreateEventRequest request) {

        log.info("Received PUT /api/events/{}", id);
        return ResponseEntity.ok(eventService.updateEvent(id, request));
    }

    /**
     * DELETE /api/events/{id}
     *
     * Deletes an event. Returns 204 No Content on success.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteEvent(@PathVariable Long id) {
        log.info("Received DELETE /api/events/{}", id);
        eventService.deleteEvent(id);
        return ResponseEntity.noContent().build();
    }
}
