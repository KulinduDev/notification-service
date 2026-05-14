package com.kulindu.notificationservice;

import com.kulindu.notificationservice.listener.EventMessageListener;
import com.kulindu.notificationservice.service.FirebaseNotificationService;
import com.kulindu.notificationservice.service.SubscriptionRepository;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for EventMessageListener.
 *
 * The most important test: verify that ACK is only sent after Firebase confirms.
 * If Firebase fails, verify NACK is sent so the message is requeued.
 */
@ExtendWith(MockitoExtension.class)
class EventMessageListenerTest {

    @Mock
    private SubscriptionRepository subscriptionRepository;

    @Mock
    private FirebaseNotificationService firebaseNotificationService;

    @Mock
    private Channel channel;

    @InjectMocks
    private EventMessageListener listener;

    private Map<String, Object> buildMessage(Long eventId, String title) {
        Map<String, Object> message = new HashMap<>();
        message.put("eventId", eventId);
        message.put("title", title);
        message.put("description", "Test description");
        return message;
    }

    @Test
    void onEventReceived_successfulDelivery_acksMessage() throws IOException {
        // Given
        List<String> tokens = List.of("token1", "token2", "token3");
        when(subscriptionRepository.findAllFcmTokens()).thenReturn(tokens);
        when(firebaseNotificationService.sendToAll(any(), any(), any()))
                .thenReturn(new FirebaseNotificationService.DeliveryResult(3, 0, new ArrayList<>()));

        // When
        listener.onEventReceived(buildMessage(1L, "Test Event"), channel, 1L);

        // Then — ACK must be sent
        verify(channel, times(1)).basicAck(1L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    void onEventReceived_firebaseThrows_nacksMessage() throws IOException {
        // Given
        List<String> tokens = List.of("token1");
        when(subscriptionRepository.findAllFcmTokens()).thenReturn(tokens);
        when(firebaseNotificationService.sendToAll(any(), any(), any()))
                .thenThrow(new RuntimeException("Firebase API unavailable"));

        // When
        listener.onEventReceived(buildMessage(1L, "Test Event"), channel, 1L);

        // Then — NACK with requeue=true — message stays in queue for redelivery
        // This is the zero message loss guarantee in test form
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, times(1)).basicNack(1L, false, true);
    }

    @Test
    void onEventReceived_noSubscribers_acksWithoutSending() throws IOException {
        // Given — empty subscriptions table
        when(subscriptionRepository.findAllFcmTokens()).thenReturn(new ArrayList<>());

        // When
        listener.onEventReceived(buildMessage(1L, "Test Event"), channel, 1L);

        // Then — message is ACKed (processed correctly) but Firebase not called
        verify(channel, times(1)).basicAck(1L, false);
        verify(firebaseNotificationService, never()).sendToAll(any(), any(), any());
    }
}
