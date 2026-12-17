package com.campaignops.notification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.common.NotFoundException;
import com.campaignops.common.ForbiddenActionException;
import com.campaignops.events.WorkflowEvent;
import com.campaignops.user.User;
import com.campaignops.user.UserRepository;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Turns workflow events into in-app notifications. Idempotent per (eventId, recipient), so
 * redelivered events (outbox retries, Kafka rebalances) never notify anyone twice.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final UserRepository users;
    private final MeterRegistry meters;

    public NotificationService(NotificationRepository notifications, UserRepository users, MeterRegistry meters) {
        this.notifications = notifications;
        this.users = users;
        this.meters = meters;
    }

    @Transactional
    public int handle(WorkflowEvent event) {
        Map<String, Message> outgoing = new LinkedHashMap<>();
        String subject = event.reference() + " · " + event.title();
        String by = " by " + event.actor();
        String note = event.comment() == null ? "" : " Comment: \"" + event.comment() + "\"";

        switch (event.type()) {
            case SUBMITTED -> approvers(event.targetGroups()).forEach(u -> outgoing.put(u,
                    new Message("APPROVAL_REQUESTED", "Approval needed: " + subject,
                            "Submitted" + by + " and routed to " + String.join(", ", event.targetGroups()) + ".")));
            case APPROVAL_GRANTED -> {
                outgoing.put(event.owner(), new Message("APPROVAL_PROGRESS", "Approval step completed: " + subject,
                        "Approved" + by + "." + nextStep(event) + note));
                approvers(event.targetGroups()).forEach(u -> outgoing.putIfAbsent(u,
                        new Message("APPROVAL_REQUESTED", "Approval needed: " + subject,
                                "Earlier approval steps are complete; your group is next.")));
            }
            case APPROVED -> outgoing.put(event.owner(), new Message("CAMPAIGN_APPROVED", "Approved: " + subject,
                    "All required approvals are in. You can start the campaign." + note));
            case REJECTED -> outgoing.put(event.owner(), new Message("CAMPAIGN_REJECTED", "Rejected: " + subject,
                    "Rejected" + by + "." + note + " Reopen it to revise and resubmit."));
            case STARTED, COMPLETED -> {
                String verb = event.type().name().charAt(0) + event.type().name().substring(1).toLowerCase();
                Message m = new Message("CAMPAIGN_" + event.type(), verb + ": " + subject, verb + by + ".");
                outgoing.put(event.owner(), m);
                approvers(event.stakeholderGroups()).forEach(u -> outgoing.putIfAbsent(u, m));
            }
            case CANCELLED -> {
                Message m = new Message("CAMPAIGN_CANCELLED", "Cancelled: " + subject, "Cancelled" + by + "." + note);
                outgoing.put(event.owner(), m);
                approvers(Stream.concat(event.targetGroups().stream(), event.stakeholderGroups().stream()).toList())
                        .forEach(u -> outgoing.putIfAbsent(u, m));
            }
            case REOPENED -> {
                // The owner reopened their own campaign; nobody else needs to know until it is resubmitted.
            }
        }

        outgoing.remove(event.actor());
        int created = 0;
        for (Map.Entry<String, Message> entry : outgoing.entrySet()) {
            if (notifications.existsByEventIdAndRecipient(event.eventId(), entry.getKey())) {
                continue;
            }
            Message m = entry.getValue();
            notifications.save(new Notification(event.eventId(), entry.getKey(), event.campaignId(),
                    m.type(), m.title(), m.body()));
            created++;
        }
        meters.counter("campaignops.notifications.created", "eventType", event.type().name()).increment(created);
        log.debug("Event {} {} -> {} notification(s)", event.type(), event.eventId(), created);
        return created;
    }

    @Transactional(readOnly = true)
    public List<Notification> forUser(String username, boolean unreadOnly, int limit) {
        PageRequest page = PageRequest.of(0, Math.max(1, Math.min(limit, 100)));
        return unreadOnly
                ? notifications.findByRecipientAndReadFalseOrderByCreatedAtDescIdDesc(username, page)
                : notifications.findByRecipientOrderByCreatedAtDescIdDesc(username, page);
    }

    @Transactional(readOnly = true)
    public long unreadCount(String username) {
        return notifications.countByRecipientAndReadFalse(username);
    }

    @Transactional
    public void markRead(Long id, String username) {
        Notification n = notifications.findById(id).orElseThrow(() -> new NotFoundException("Notification", id));
        if (!n.getRecipient().equals(username)) {
            throw new ForbiddenActionException("This notification belongs to another user");
        }
        n.markRead();
    }

    @Transactional
    public int markAllRead(String username) {
        return notifications.markAllRead(username);
    }

    private List<String> approvers(List<String> groups) {
        return users.findApproversInGroups(groups).stream().map(User::getUsername).toList();
    }

    private static String nextStep(WorkflowEvent event) {
        return event.targetGroups().isEmpty()
                ? " Waiting on the remaining approvals in this step."
                : " Next: " + String.join(", ", event.targetGroups()) + ".";
    }

    private record Message(String type, String title, String body) {
    }
}
