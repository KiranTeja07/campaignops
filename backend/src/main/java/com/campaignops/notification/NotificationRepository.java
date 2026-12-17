package com.campaignops.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByEventIdAndRecipient(UUID eventId, String recipient);

    List<Notification> findByRecipientOrderByCreatedAtDescIdDesc(String recipient, Pageable pageable);

    List<Notification> findByRecipientAndReadFalseOrderByCreatedAtDescIdDesc(String recipient, Pageable pageable);

    List<Notification> findByCampaignIdOrderByIdAsc(Long campaignId);

    long countByRecipientAndReadFalse(String recipient);

    @Modifying
    @Query("update Notification n set n.read = true where n.recipient = :recipient and n.read = false")
    int markAllRead(@Param("recipient") String recipient);
}
