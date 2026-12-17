package com.campaignops.audit;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.CampaignStatus;

@Service
public class AuditService {

    private final AuditRepository audits;

    public AuditService(AuditRepository audits) {
        this.audits = audits;
    }

    /** Joins the caller's transaction so an audit row exists if and only if the change it describes commits. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Campaign campaign, AuditAction action, CampaignStatus from, CampaignStatus to,
                       String actor, String comment, Map<String, Object> details) {
        audits.save(new AuditEvent(campaign.getId(), action, from, to, actor, blankToNull(comment), details));
    }

    @Transactional(readOnly = true)
    public List<AuditEntryView> history(Long campaignId) {
        return audits.findByCampaignIdOrderByOccurredAtAscIdAsc(campaignId).stream().map(AuditEntryView::of).toList();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public record AuditEntryView(Long id, AuditAction action, CampaignStatus fromStatus, CampaignStatus toStatus,
                                 String actor, String comment, Map<String, Object> details, Instant occurredAt) {

        static AuditEntryView of(AuditEvent e) {
            return new AuditEntryView(e.getId(), e.getAction(), e.getFromStatus(), e.getToStatus(), e.getActor(),
                    e.getComment(), e.getDetails(), e.getOccurredAt());
        }
    }
}
