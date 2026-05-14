package com.kulindu.eventservice.repository;

import com.kulindu.eventservice.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository for Event.
 *
 * Spring generates all SQL at runtime from method names.
 * No raw SQL needed for standard CRUD.
 *
 * The primary key index on event_id (auto-created by MySQL for PRIMARY KEY)
 * is what makes findById O(1) — the basis for the under-50ms response time claim.
 */
@Repository
public interface EventRepository extends JpaRepository<Event, Long> {

    /**
     * Finds events by status — uses the idx_status index defined in init.sql.
     * Used for monitoring: how many events are still PENDING?
     */
    List<Event> findByStatus(Event.EventStatus status);

    /**
     * Finds events by creator — no index, low-volume admin query only.
     */
    List<Event> findByCreatedBy(String createdBy);
}
