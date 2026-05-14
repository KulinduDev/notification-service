package com.kulindu.eventservice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.kulindu.eventservice.controller.EventController;
import com.kulindu.eventservice.dto.EventDto;
import com.kulindu.eventservice.service.EventService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Controller integration tests using MockMvc.
 *
 * @WebMvcTest loads only the web layer:
 *   - EventController
 *   - GlobalExceptionHandler
 *   - Jackson serialisation / deserialisation
 *
 * EventService is mocked — we're testing the HTTP contract, not business logic.
 * Tests verify: correct status codes, correct response body structure, correct error handling.
 *
 * These tests prove the API contract is correct without needing MySQL or RabbitMQ.
 */
@WebMvcTest(EventController.class)
class EventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EventService eventService;

    private ObjectMapper objectMapper;
    private EventDto.EventResponse sampleResponse;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        sampleResponse = EventDto.EventResponse.builder()
                .eventId(1L)
                .title("Team Standup")
                .description("Daily sync")
                .createdBy("kulindu@example.com")
                .status("PENDING")
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    void postEvent_withValidBody_returns201() throws Exception {
        when(eventService.createEvent(any())).thenReturn(sampleResponse);

        EventDto.CreateEventRequest request = EventDto.CreateEventRequest.builder()
                .title("Team Standup")
                .description("Daily sync")
                .createdBy("kulindu@example.com")
                .build();

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eventId").value(1))
                .andExpect(jsonPath("$.title").value("Team Standup"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void postEvent_withMissingTitle_returns400() throws Exception {
        EventDto.CreateEventRequest request = EventDto.CreateEventRequest.builder()
                .description("No title provided")
                .createdBy("kulindu@example.com")
                .build();

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.title").exists());
    }

    @Test
    void postEvent_withMissingCreatedBy_returns400() throws Exception {
        EventDto.CreateEventRequest request = EventDto.CreateEventRequest.builder()
                .title("Team Standup")
                .build();

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.createdBy").exists());
    }

    @Test
    void getEvent_withValidId_returns200() throws Exception {
        when(eventService.getEvent(1L)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/events/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value(1))
                .andExpect(jsonPath("$.title").value("Team Standup"));
    }

    @Test
    void getEvent_withInvalidId_returns404() throws Exception {
        when(eventService.getEvent(999L))
                .thenThrow(new EntityNotFoundException("Event not found with id: 999"));

        mockMvc.perform(get("/api/events/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Event not found with id: 999"));
    }

    @Test
    void deleteEvent_withValidId_returns204() throws Exception {
        mockMvc.perform(delete("/api/events/1"))
                .andExpect(status().isNoContent());
    }
}
