package com.campaignops.campaign;

public enum CampaignStatus {
    DRAFT,
    SUBMITTED,
    APPROVED,
    IN_PROGRESS,
    COMPLETED,
    REJECTED,
    CANCELLED;

    public boolean isTerminal() {
        return this == COMPLETED || this == CANCELLED;
    }
}
