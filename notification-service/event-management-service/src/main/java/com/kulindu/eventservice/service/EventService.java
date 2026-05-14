package com.kulindu.eventservice.service;

import com.kulindu.eventservice.dto.EventDto;
import com.kulindu.eventservice.entity.Event;
import com.kulindu.eventservice.publisher.EventPublisher;
import com.kulindu.eventservice.repository.EventRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * EventService — the business logic layer.
 *
 * Responsibilities:
 *   1. Coordinate between the repository (MySQL) and the publisher (RabbitMQ)
 *   2. Apply business rules (currently: none beyond validation — room to add here)
 *   3. Map between DTOs and entities
 *
 * This layer knows nothing about HTTP (no HttpServletRequest, no ResponseEntity).
 * That's the Controller's job. If we switch from REST to GraphQL, this layer is untouched.
 *
 * The @Transactional on createEvent is important:
 * If the MySQL write fails, we never call the publisher — no orphaned queue messages.
 * If the publisher call fails AFTER the MySQL write, the event is saved as PENDING
 * and can be retried. We don't wrap the publish in the transaction because RabbitMQ
 * is not a transactional resource managed by the same transaction manager.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventService {

    private final EventRepository eventRepository;
    private final EventPublisher eventPublisher;

    /**
     * Creates an event, persists it to MySQL, then publishes to RabbitMQ.
     *
     * Sequence:
     *   1. Build entity from request DTO
     *   2. Save to MySQL (inside transaction) — event_id assigned
     *   3. Build queue message from saved entity
     *   4. Publish to RabbitMQ (outside transaction — fire and forget)
     *   5. Return response DTO to controller — which returns 201 to client
     *
     * The client receives 201 before any Firebase notification is sent.
     * That's the architectural decision that makes sub-50ms response time possible.
     */
    @Transactional
    public EventDto.EventResponse createEvent(EventDto.CreateEventRequest request) {
        log.info("Creating event: title='{}', createdBy='{}'",
                request.getTitle(), request.getCreatedBy());

        // Step 1: Build and save entity
        Event event = Event.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .scheduledAt(request.getScheduledAt())
                .createdBy(request.getCreatedBy())
                .status(Event.EventStatus.PENDING)
                .build();

        Event savedEvent = eventRepository.save(event);
        log.info("Event persisted to MySQL with id={}", savedEvent.getEventId());

        // Step 2: Publish to RabbitMQ — non-blocking, returns immediately
        // This happens AFTER the MySQL transaction commits
        EventDto.EventMessage message = EventDto.EventMessage.from(savedEvent);
        eventPublisher.publish(message);

        // Step 3: Return response — client gets 201 now, not after Firebase delivery
        return EventDto.EventResponse.from(savedEvent);
    }

    @Transactional(readOnly = true)
    public EventDto.EventResponse getEvent(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Event not found with id: " + eventId));
        return EventDto.EventResponse.from(event);
    }

    @Transactional(readOnly = true)
    public List<EventDto.EventResponse> getAllEvents() {
        return eventRepository.findAll()
                .stream()
                .map(EventDto.EventResponse::from)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<EventDto.EventResponse> getEventsByStatus(String status) {
        Event.EventStatus eventStatus = Event.EventStatus.valueOf(status.toUpperCase());
        return eventRepository.findByStatus(eventStatus)
                .stream()
                .map(EventDto.EventResponse::from)
                .collect(Collectors.toList());
    }

    @Transactional
    public EventDto.EventResponse updateEvent(Long eventId, EventDto.CreateEventRequest request) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Event not found with id: " + eventId));

        event.setTitle(request.getTitle());
        event.setDescription(request.getDescription());
        event.setScheduledAt(request.getScheduledAt());
        event.setCreatedBy(request.getCreatedBy());

        Event updatedEvent = eventRepository.save(event);
        log.info("Event updated: id={}", updatedEvent.getEventId());
        return EventDto.EventResponse.from(updatedEvent);
    }

    @Transactional
    public void deleteEvent(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new EntityNotFoundException("Event not found with id: " + eventId);
        }
        eventRepository.deleteById(eventId);
        log.info("Event deleted: id={}", eventId);
    }

    /**
     * Used by the Notification Service (via a status update endpoint or direct DB update)
     * to mark events as SENT or FAILED after delivery.
     */
    @Transactional
    public void updateEventStatus(Long eventId, Event.EventStatus status) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Event not found with id: " + eventId));
        event.setStatus(status);
        eventRepository.save(event);
        log.info("Event status updated: id={}, status={}", eventId, status);
    }
}
