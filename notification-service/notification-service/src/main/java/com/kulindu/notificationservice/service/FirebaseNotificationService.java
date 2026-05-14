package com.kulindu.notificationservice.service;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * FirebaseNotificationService — sends push notifications via Firebase Cloud Messaging.
 *
 * Key design decisions:
 *
 * 1. sendMulticast() — one API call for all 500+ tokens, not 500 individual calls.
 *    Firebase handles the fan-out internally. This is both more efficient and
 *    avoids hitting FCM's per-app rate limits.
 *
 * 2. Batch size of 500 — Firebase sendMulticast() accepts maximum 500 tokens per call.
 *    If we have more than 500 subscribers, we split into batches automatically.
 *
 * 3. UNREGISTERED token handling — when Firebase returns UNREGISTERED for a token,
 *    it means the app was uninstalled or the token expired. In production these tokens
 *    should be removed from the subscriptions table to keep the list clean.
 *    This method returns them for the caller to handle.
 *
 * 4. Graceful degradation — if Firebase is not initialised (no credentials file),
 *    the method logs the notification instead of throwing. This allows the full
 *    pipeline to work in development without a Firebase project.
 */
@Slf4j
@Service
public class FirebaseNotificationService {

    private static final int FIREBASE_BATCH_LIMIT = 500;

    /**
     * Sends a push notification to all provided FCM tokens.
     *
     * @param title  notification title
     * @param body   notification body
     * @param tokens list of FCM tokens (all subscribers)
     * @return DeliveryResult with success count, failure count, and expired tokens
     */
    public DeliveryResult sendToAll(String title, String body, List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            log.warn("No FCM tokens to send to — subscriptions table may be empty");
            return new DeliveryResult(0, 0, new ArrayList<>());
        }

        // Firebase not initialised — simulate delivery (local dev mode)
        if (FirebaseApp.getApps().isEmpty()) {
            log.info("[SIMULATION MODE] Would send notification to {} tokens: title='{}', body='{}'",
                    tokens.size(), title, body);
            log.info("[SIMULATION MODE] Treating all {} sends as successful", tokens.size());
            return new DeliveryResult(tokens.size(), 0, new ArrayList<>());
        }

        int totalSuccess = 0;
        int totalFailure = 0;
        List<String> expiredTokens = new ArrayList<>();

        // Split into batches of 500 — Firebase sendMulticast limit
        for (int i = 0; i < tokens.size(); i += FIREBASE_BATCH_LIMIT) {
            List<String> batch = tokens.subList(i, Math.min(i + FIREBASE_BATCH_LIMIT, tokens.size()));
            DeliveryResult batchResult = sendBatch(title, body, batch);
            totalSuccess += batchResult.successCount();
            totalFailure += batchResult.failureCount();
            expiredTokens.addAll(batchResult.expiredTokens());
        }

        log.info("Notification delivery complete — success: {}/{}, failed: {}, expired tokens: {}",
                totalSuccess, tokens.size(), totalFailure, expiredTokens.size());

        return new DeliveryResult(totalSuccess, totalFailure, expiredTokens);
    }

    private DeliveryResult sendBatch(String title, String body, List<String> tokens) {
        MulticastMessage message = MulticastMessage.builder()
                .setNotification(Notification.builder()
                        .setTitle(title)
                        .setBody(body)
                        .build())
                .addAllTokens(tokens)
                .build();

        try {
            BatchResponse response = FirebaseMessaging.getInstance().sendEachForMulticast(message);

            int successCount = response.getSuccessCount();
            int failureCount = response.getFailureCount();
            List<String> expiredTokens = new ArrayList<>();

            // Inspect failures — log and collect UNREGISTERED tokens for cleanup
            if (failureCount > 0) {
                List<SendResponse> responses = response.getResponses();
                for (int i = 0; i < responses.size(); i++) {
                    if (!responses.get(i).isSuccessful()) {
                        FirebaseMessagingException exception = responses.get(i).getException();
                        if (exception != null) {
                            MessagingErrorCode errorCode = exception.getMessagingErrorCode();
                            log.warn("FCM delivery failed for token index {}: errorCode={}",
                                    i, errorCode);
                            // UNREGISTERED = app uninstalled or token expired
                            if (errorCode == MessagingErrorCode.UNREGISTERED) {
                                expiredTokens.add(tokens.get(i));
                            }
                        }
                    }
                }
            }

            log.info("Batch sent — success: {}/{}", successCount, tokens.size());
            return new DeliveryResult(successCount, failureCount, expiredTokens);

        } catch (FirebaseMessagingException e) {
            log.error("Firebase API call failed entirely: {}", e.getMessage(), e);
            // Throw so the listener does NOT ACK — message will be redelivered
            throw new RuntimeException("Firebase delivery failed: " + e.getMessage(), e);
        }
    }

    /**
     * Result of a notification delivery attempt.
     *
     * @param successCount   number of tokens successfully delivered to
     * @param failureCount   number of tokens that failed
     * @param expiredTokens  tokens that returned UNREGISTERED — should be removed from DB
     */
    public record DeliveryResult(int successCount, int failureCount, List<String> expiredTokens) {

        public double successRate() {
            int total = successCount + failureCount;
            return total == 0 ? 0.0 : (double) successCount / total * 100;
        }
    }
}
