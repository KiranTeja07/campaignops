package com.campaignops.user;

public enum Role {
    /** Creates and drives campaign requests. */
    REQUESTER,
    /** Decides approval tasks routed to one of their approver groups. */
    APPROVER,
    /** Manages approval rules and form templates; can operate any campaign. */
    ADMIN
}
