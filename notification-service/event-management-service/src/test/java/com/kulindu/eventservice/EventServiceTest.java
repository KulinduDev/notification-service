package com.kulindu.eventservice;

import com.kulindu.eventservice.dto.EventDto;
import com.kulindu.eventservice.entity.Event;
import com.kulindu.eventservice.publisher.EventPublisher;
import com.kulindu.eventservice.repository.EventRepository;
import com.kulindu.eventservice.service.EventService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for EventService.
 *
 * Uses Mockito to mock EventRepository and EventPublisher.
 * Tests business logic in complete isolation — no Spring context, no database, no RabbitMQ.
 * Each test runs in milliseconds.
 *
 * Test naming convention: methodName_condition_expectedBehaviour
 */
@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventPublisher eventPublisher;

    @InjectMocks
    private EventService eventService;

    private EventDto.CreateEventRequest validRequest;
    private Event savedEvent;

    @BeforeEach
    void setUp() {
        validRequest = EventDto.CreateEventRequest.builder()
                .title("Team Standup")
                .description("Daily sync meeting")
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .createdBy("kulindu@example.com")
                .build();

        savedEvent = Event.builder()
                .eventId(1L)
                .title("Team Standup")
                .description("Daily sync meeting")
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .createdBy("kulindu@example.com")
                .status(Event.EventStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    void createEvent_withValidRequest_returnsCreatedEvent() {
        // Given
        when(eventRepository.save(any(Event.class))).thenReturn(savedEvent);
        doNothing().when(eventPublisher).publish(any(EventDto.EventMessage.class));

        // When
        EventDto.EventResponse response = eventService.createEvent(validRequest);

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getEventId()).isEqualTo(1L);
        assertThat(response.getTitle()).isEqualTo("Team Standup");
        assertThat(response.getStatus()).isEqualTo("PENDING");

        // Verify MySQL was written to
        verify(eventRepository, times(1)).save(any(Event.class));
        // Verify queue was published to — critical: must happen after save
        verify(eventPublisher, times(1)).publish(any(EventDto.EventMessage.class));
    }

    @Test
    void createEvent_publisherCalledAfterRepositorySave() {
        // This test verifies the ordering guarantee:
        // MySQL write MUST succeed before queue publish
        // If repository throws, publisher should NOT be called
        when(eventRepository.save(any(Event.class)))
                .thenThrow(new RuntimeException("DB connection lost"));

        assertThatThrownBy(() -> eventService.createEvent(validRequest))
                .isInstanceOf(RuntimeException.class);

        // Publisher must NOT have been called — no orphaned queue messages
        verify(eventPublisher, never()).publish(any());
    }

    @Test
    void getEvent_withValidId_returnsEvent() {
        when(eventRepository.findById(1L)).thenReturn(Optional.of(savedEvent));

        EventDto.EventResponse response = eventService.getEvent(1L);

        assertThat(response.getEventId()).isEqualTo(1L);
        assertThat(response.getTitle()).isEqualTo("Team Standup");
    }

    @Test
    void getEvent_withInvalidId_throwsEntityNotFoundException() {
        when(eventRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.getEvent(999L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    void deleteEvent_withValidId_deletesSuccessfully() {
        when(eventRepository.existsById(1L)).thenReturn(true);
        doNothing().when(eventRepository).deleteById(1L);

        assertThatCode(() -> eventService.deleteEvent(1L))
                .doesNotThrowAnyException();

        verify(eventRepository, times(1)).deleteById(1L);
    }

    @Test
    void deleteEvent_withInvalidId_throwsEntityNotFoundException() {
        when(eventRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> eventService.deleteEvent(999L))
                .isInstanceOf(EntityNotFoundException.class);

        verify(eventRepository, never()).deleteById(any());
    }
}
