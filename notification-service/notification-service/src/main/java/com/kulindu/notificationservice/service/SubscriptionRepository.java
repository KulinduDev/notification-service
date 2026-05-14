package com.kulindu.notificationservice.service;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Subscription entity and repository in one file for simplicity.
 *
 * The subscriptions table holds FCM tokens for all registered users.
 * The Notification Service queries this table on every event to get
 * the list of tokens to fan-out to.
 *
 * 500+ rows seeded by init.sql.
 *
 * In a production system:
 *   - Cache the token list in Redis with a short TTL
 *   - Tokens change infrequently (only on app reinstall or token refresh)
 *   - Caching eliminates the DB query on every event at scale
 */
@Entity
@Table(name = "subscriptions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
class Subscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sub_id")
    private Long subId;

    @Column(name = "user_email", unique = true, length = 100)
    private String userEmail;

    @Column(name = "fcm_token", length = 500)
    private String fcmToken;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}

@Repository
interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    /**
     * Fetches only the FCM tokens — we don't need the full entity for sending.
     * Reduces the amount of data transferred from MySQL.
     *
     * This is the query that runs on every single event processing.
     * At scale this is the first thing to cache in Redis.
     */
    @Query("SELECT s.fcmToken FROM Subscription s")
    List<String> findAllFcmTokens();
}
