package com.campaignops.campaign;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.campaignops.user.User;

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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A campaign request. Status changes go through {@code WorkflowService}; the mutators here only
 * keep the entity internally consistent and never decide whether a transition is allowed.
 */
@Entity
@Table(name = "campaigns")
public class Campaign {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, length = 30)
    private String reference;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 4000)
    private String description;

    @Column(name = "type_code", nullable = false, length = 40)
    private String typeCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CampaignStatus status = CampaignStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal budget = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Region region;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priority priority;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(nullable = false)
    private int progress;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "form_data", nullable = false)
    private Map<String, Object> formData = new LinkedHashMap<>();

    @Column(name = "submission_round", nullable = false)
    private int submissionRound;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Campaign() {
    }

    public Campaign(User owner) {
        this.owner = owner;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public void assignReference() {
        if (reference == null && id != null) {
            reference = String.format("CMP-%05d", id);
        }
    }

    public void updateDetails(String title, String description, String typeCode, BigDecimal budget, Region region,
                              Priority priority, LocalDate startDate, LocalDate endDate, Map<String, Object> formData) {
        this.title = title;
        this.description = description;
        this.typeCode = typeCode;
        this.budget = budget == null ? BigDecimal.ZERO : budget;
        this.region = region;
        this.priority = priority;
        this.startDate = startDate;
        this.endDate = endDate;
        this.formData = formData == null ? new LinkedHashMap<>() : new LinkedHashMap<>(formData);
    }

    public void markSubmitted() {
        status = CampaignStatus.SUBMITTED;
        submissionRound++;
        submittedAt = Instant.now();
        approvedAt = null;
    }

    public void markApproved() {
        status = CampaignStatus.APPROVED;
        approvedAt = Instant.now();
    }

    public void markRejected() {
        status = CampaignStatus.REJECTED;
    }

    public void markReopened() {
        status = CampaignStatus.DRAFT;
    }

    public void markStarted() {
        status = CampaignStatus.IN_PROGRESS;
    }

    public void updateProgress(int progress) {
        this.progress = progress;
    }

    public void markCompleted() {
        status = CampaignStatus.COMPLETED;
        progress = 100;
        completedAt = Instant.now();
    }

    public void markCancelled() {
        status = CampaignStatus.CANCELLED;
    }

    public boolean isOwnedBy(String username) {
        return owner.getUsername().equals(username);
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public CampaignStatus getStatus() {
        return status;
    }

    public User getOwner() {
        return owner;
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public Region getRegion() {
        return region;
    }

    public Priority getPriority() {
        return priority;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public int getProgress() {
        return progress;
    }

    public Map<String, Object> getFormData() {
        return Collections.unmodifiableMap(formData);
    }

    public int getSubmissionRound() {
        return submissionRound;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
