package com.campaignops.workflow;

public enum TaskStatus {
    PENDING,
    APPROVED,
    REJECTED,
    /** No longer needed because the round ended (rejection or cancellation). */
    SKIPPED
}
