package com.campaignops.workflow;

import java.time.Instant;

import com.campaignops.campaign.Campaign;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** An approval a campaign needs from one approver group during one submission round. */
@Entity
@Table(name = "approval_tasks")
public class ApprovalTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "campaign_id", nullable = false)
    private Campaign campaign;

    @Column(nullable = false)
    private int round;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Column(name = "approver_group", nullable = false, length = 40)
    private String approverGroup;

    @Column(name = "rule_name", nullable = false, length = 120)
    private String ruleName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.PENDING;

    @Column(name = "decided_by", length = 50)
    private String decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(length = 2000)
    private String comment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ApprovalTask() {
    }

    public ApprovalTask(Campaign campaign, int round, int stepOrder, String approverGroup, String ruleName) {
        this.campaign = campaign;
        this.round = round;
        this.stepOrder = stepOrder;
        this.approverGroup = approverGroup;
        this.ruleName = ruleName;
    }

    public void approve(String username, String comment) {
        decide(TaskStatus.APPROVED, username, comment);
    }

    public void reject(String username, String comment) {
        decide(TaskStatus.REJECTED, username, comment);
    }

    public void skip() {
        if (status == TaskStatus.PENDING) {
            status = TaskStatus.SKIPPED;
            decidedAt = Instant.now();
        }
    }

    private void decide(TaskStatus outcome, String username, String comment) {
        if (status != TaskStatus.PENDING) {
            throw new IllegalStateException("Task " + id + " was already " + status);
        }
        this.status = outcome;
        this.decidedBy = username;
        this.comment = comment;
        this.decidedAt = Instant.now();
    }

    public boolean isPending() {
        return status == TaskStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public Campaign getCampaign() {
        return campaign;
    }

    public int getRound() {
        return round;
    }

    public int getStepOrder() {
        return stepOrder;
    }

    public String getApproverGroup() {
        return approverGroup;
    }

    public String getRuleName() {
        return ruleName;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
