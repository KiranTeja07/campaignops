package com.campaignops.campaign;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.campaignops.workflow.TaskStatus;
import com.campaignops.workflow.WorkflowAction;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class CampaignDtos {

    private CampaignDtos() {
    }

    public record CampaignRequest(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 4000) String description,
            @NotBlank String typeCode,
            @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal budget,
            @NotNull Region region,
            @NotNull Priority priority,
            LocalDate startDate,
            LocalDate endDate,
            Map<String, Object> formData,
            /** Optional optimistic-concurrency check for edits. */
            Long version) {
    }

    public record TransitionRequest(
            @NotNull WorkflowAction action,
            @Size(max = 2000) String comment,
            @Min(0) @Max(100) Integer progress) {
    }

    public record CampaignSummary(
            Long id, String reference, String title, String typeCode, String typeName, CampaignStatus status,
            String ownerUsername, String ownerName, BigDecimal budget, Region region, Priority priority,
            LocalDate startDate, LocalDate endDate, int progress, List<String> pendingApprovalGroups,
            Instant updatedAt) {
    }

    public record ApprovalTaskView(
            Long id, int round, int stepOrder, String approverGroup, String ruleName, TaskStatus status,
            String decidedBy, Instant decidedAt, String comment, boolean active) {
    }

    public record CampaignDetail(
            Long id, String reference, String title, String description, String typeCode, String typeName,
            CampaignStatus status, String ownerUsername, String ownerName, BigDecimal budget, Region region,
            Priority priority, LocalDate startDate, LocalDate endDate, int progress, Map<String, Object> formData,
            int submissionRound, long version, Instant createdAt, Instant updatedAt, Instant submittedAt,
            Instant approvedAt, Instant completedAt, List<ApprovalTaskView> approvals,
            Set<WorkflowAction> availableActions, boolean editable) {
    }

    public record InboxItem(
            Long taskId, Long campaignId, String reference, String title, String typeCode, String ownerName,
            BigDecimal budget, Region region, Priority priority, LocalDate startDate, int stepOrder,
            String approverGroup, String ruleName, Instant submittedAt) {
    }

    public record DashboardSummary(Map<CampaignStatus, Long> byStatus, long total, long awaitingMyApproval,
                                   long myActiveCampaigns) {
    }
}
