package com.campaignops.workflow;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.audit.AuditAction;
import com.campaignops.audit.AuditService;
import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.CampaignRepository;
import com.campaignops.campaign.CampaignStatus;
import com.campaignops.common.FieldViolation;
import com.campaignops.common.ForbiddenActionException;
import com.campaignops.common.NotFoundException;
import com.campaignops.common.ValidationFailedException;
import com.campaignops.events.OutboxService;
import com.campaignops.events.WorkflowEvent;
import com.campaignops.events.WorkflowEventType;
import com.campaignops.form.FormTemplateService;
import com.campaignops.form.FormValidator;
import com.campaignops.rule.ApprovalRouter;
import com.campaignops.rule.ApprovalRuleRepository;
import com.campaignops.rule.RouteStep;
import com.campaignops.rule.RoutingInput;
import com.campaignops.user.User;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * The only place campaign status changes. Each transition locks the campaign row, checks the state
 * machine and the caller's permission, applies the change, and writes the audit entry and outbox
 * event in the same transaction.
 */
@Service
@Transactional
public class WorkflowService {

    private final CampaignRepository campaigns;
    private final ApprovalTaskRepository tasks;
    private final ApprovalRuleRepository rules;
    private final ApprovalRouter router;
    private final CampaignStateMachine stateMachine;
    private final WorkflowPolicy policy;
    private final FormTemplateService templates;
    private final FormValidator formValidator;
    private final AuditService audit;
    private final OutboxService outbox;
    private final MeterRegistry meters;

    public WorkflowService(CampaignRepository campaigns, ApprovalTaskRepository tasks, ApprovalRuleRepository rules,
                           ApprovalRouter router, CampaignStateMachine stateMachine, WorkflowPolicy policy,
                           FormTemplateService templates, FormValidator formValidator, AuditService audit,
                           OutboxService outbox, MeterRegistry meters) {
        this.campaigns = campaigns;
        this.tasks = tasks;
        this.rules = rules;
        this.router = router;
        this.stateMachine = stateMachine;
        this.policy = policy;
        this.templates = templates;
        this.formValidator = formValidator;
        this.audit = audit;
        this.outbox = outbox;
        this.meters = meters;
    }

    public Campaign transition(Long campaignId, WorkflowAction action, String comment, Integer progress, User actor) {
        Campaign campaign = campaigns.findForUpdate(campaignId)
                .orElseThrow(() -> new NotFoundException("Campaign", campaignId));
        stateMachine.assertCanApply(campaign.getStatus(), action);

        List<ApprovalTask> roundTasks = tasks.findByCampaignIdAndRoundOrderByStepOrderAscIdAsc(
                campaign.getId(), campaign.getSubmissionRound());
        List<ApprovalTask> active = ApprovalTasks.active(roundTasks);
        String denial = policy.denialReason(action, campaign, actor, active);
        if (denial != null) {
            throw new ForbiddenActionException(denial);
        }

        switch (action) {
            case SUBMIT -> submit(campaign, actor, comment);
            case APPROVE -> approve(campaign, roundTasks, active, actor, comment);
            case REJECT -> reject(campaign, roundTasks, active, actor, comment);
            case REOPEN -> simple(campaign, actor, comment, Campaign::markReopened, AuditAction.REOPENED,
                    WorkflowEventType.REOPENED, roundTasks);
            case START -> simple(campaign, actor, comment, Campaign::markStarted, AuditAction.STARTED,
                    WorkflowEventType.STARTED, roundTasks);
            case UPDATE_PROGRESS -> updateProgress(campaign, actor, comment, progress);
            case COMPLETE -> simple(campaign, actor, comment, Campaign::markCompleted, AuditAction.COMPLETED,
                    WorkflowEventType.COMPLETED, roundTasks);
            case CANCEL -> cancel(campaign, roundTasks, actor, comment);
        }
        meters.counter("campaignops.workflow.transitions", "action", action.name()).increment();
        return campaign;
    }

    private void submit(Campaign campaign, User actor, String comment) {
        assertReadyForSubmission(campaign);
        CampaignStatus from = campaign.getStatus();
        campaign.markSubmitted();

        List<RouteStep> route = router.route(rules.findByActiveTrue(), RoutingInput.of(campaign));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("round", campaign.getSubmissionRound());
        details.put("route", route.stream().map(s -> s.stepOrder() + ":" + s.approverGroup()).toList());
        audit.record(campaign, AuditAction.SUBMITTED, from, CampaignStatus.SUBMITTED, actor.getUsername(), comment, details);

        if (route.isEmpty()) {
            campaign.markApproved();
            audit.record(campaign, AuditAction.AUTO_APPROVED, CampaignStatus.SUBMITTED, CampaignStatus.APPROVED,
                    "system", "No approval rule matched this campaign", null);
            publish(campaign, WorkflowEventType.APPROVED, from, actor, List.of(), List.of(), null);
            return;
        }

        List<ApprovalTask> created = route.stream()
                .map(s -> new ApprovalTask(campaign, campaign.getSubmissionRound(), s.stepOrder(),
                        s.approverGroup(), s.ruleName()))
                .toList();
        tasks.saveAll(created);
        publish(campaign, WorkflowEventType.SUBMITTED, from, actor,
                ApprovalTasks.groups(ApprovalTasks.active(created)), List.of(), comment);
    }

    private void approve(Campaign campaign, List<ApprovalTask> roundTasks, List<ApprovalTask> active,
                         User actor, String comment) {
        ApprovalTask task = active.stream()
                .filter(t -> actor.isApproverFor(t.getApproverGroup()))
                .findFirst()
                .orElseThrow(() -> new ForbiddenActionException("No active approval for your groups"));
        task.approve(actor.getUsername(), comment);

        Map<String, Object> details = Map.of("approverGroup", task.getApproverGroup(), "step", task.getStepOrder());
        audit.record(campaign, AuditAction.APPROVAL_GRANTED, CampaignStatus.SUBMITTED, CampaignStatus.SUBMITTED,
                actor.getUsername(), comment, details);

        List<ApprovalTask> nowActive = ApprovalTasks.active(roundTasks);
        if (nowActive.isEmpty()) {
            campaign.markApproved();
            audit.record(campaign, AuditAction.APPROVED, CampaignStatus.SUBMITTED, CampaignStatus.APPROVED,
                    actor.getUsername(), null, Map.of("round", campaign.getSubmissionRound()));
            publish(campaign, WorkflowEventType.APPROVED, CampaignStatus.SUBMITTED, actor, List.of(),
                    approvedGroups(roundTasks), comment);
            return;
        }
        boolean nextStepOpened = nowActive.get(0).getStepOrder() > task.getStepOrder();
        publish(campaign, WorkflowEventType.APPROVAL_GRANTED, CampaignStatus.SUBMITTED, actor,
                nextStepOpened ? ApprovalTasks.groups(nowActive) : List.of(), approvedGroups(roundTasks), comment);
    }

    private void reject(Campaign campaign, List<ApprovalTask> roundTasks, List<ApprovalTask> active,
                        User actor, String comment) {
        if (comment == null || comment.isBlank()) {
            throw new ValidationFailedException("comment", "A comment is required when rejecting a campaign");
        }
        ApprovalTask task = active.stream()
                .filter(t -> actor.isApproverFor(t.getApproverGroup()))
                .findFirst()
                .orElseThrow(() -> new ForbiddenActionException("No active approval for your groups"));
        task.reject(actor.getUsername(), comment);
        roundTasks.forEach(ApprovalTask::skip);
        campaign.markRejected();
        audit.record(campaign, AuditAction.REJECTED, CampaignStatus.SUBMITTED, CampaignStatus.REJECTED,
                actor.getUsername(), comment, Map.of("approverGroup", task.getApproverGroup()));
        publish(campaign, WorkflowEventType.REJECTED, CampaignStatus.SUBMITTED, actor, List.of(),
                approvedGroups(roundTasks), comment);
    }

    private void updateProgress(Campaign campaign, User actor, String comment, Integer progress) {
        if (progress == null || progress < 0 || progress > 100) {
            throw new ValidationFailedException("progress", "Progress must be between 0 and 100");
        }
        int previous = campaign.getProgress();
        campaign.updateProgress(progress);
        audit.record(campaign, AuditAction.PROGRESS_UPDATED, CampaignStatus.IN_PROGRESS, CampaignStatus.IN_PROGRESS,
                actor.getUsername(), comment, Map.of("from", previous, "to", progress));
    }

    private void cancel(Campaign campaign, List<ApprovalTask> roundTasks, User actor, String comment) {
        CampaignStatus from = campaign.getStatus();
        List<String> pendingGroups = from == CampaignStatus.SUBMITTED
                ? ApprovalTasks.groups(ApprovalTasks.active(roundTasks)) : List.of();
        roundTasks.forEach(ApprovalTask::skip);
        campaign.markCancelled();
        audit.record(campaign, AuditAction.CANCELLED, from, CampaignStatus.CANCELLED, actor.getUsername(), comment, null);
        publish(campaign, WorkflowEventType.CANCELLED, from, actor, pendingGroups, approvedGroups(roundTasks), comment);
    }

    private void simple(Campaign campaign, User actor, String comment, Consumer<Campaign> change,
                        AuditAction auditAction, WorkflowEventType eventType, List<ApprovalTask> roundTasks) {
        CampaignStatus from = campaign.getStatus();
        change.accept(campaign);
        audit.record(campaign, auditAction, from, campaign.getStatus(), actor.getUsername(), comment, null);
        publish(campaign, eventType, from, actor, List.of(), approvedGroups(roundTasks), comment);
    }

    private void assertReadyForSubmission(Campaign campaign) {
        List<FieldViolation> violations = new ArrayList<>(
                formValidator.validate(templates.get(campaign.getTypeCode()), campaign.getFormData(), true));
        if (campaign.getStartDate() == null) {
            violations.add(new FieldViolation("startDate", "Start date is required to submit"));
        }
        if (campaign.getEndDate() == null) {
            violations.add(new FieldViolation("endDate", "End date is required to submit"));
        }
        if (!violations.isEmpty()) {
            throw new ValidationFailedException("Campaign is not ready for submission", violations);
        }
    }

    private static List<String> approvedGroups(List<ApprovalTask> roundTasks) {
        return ApprovalTasks.groups(roundTasks.stream().filter(t -> t.getStatus() == TaskStatus.APPROVED).toList());
    }

    private void publish(Campaign c, WorkflowEventType type, CampaignStatus from, User actor,
                         List<String> targetGroups, List<String> stakeholderGroups, String comment) {
        outbox.enqueue(new WorkflowEvent(UUID.randomUUID(), type, c.getId(), c.getReference(), c.getTitle(),
                from, c.getStatus(), actor.getUsername(), c.getOwner().getUsername(), targetGroups,
                stakeholderGroups, comment == null || comment.isBlank() ? null : comment.trim(), Instant.now()));
    }
}
