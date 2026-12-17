package com.campaignops.campaign;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.audit.AuditAction;
import com.campaignops.audit.AuditService;
import com.campaignops.campaign.CampaignDtos.ApprovalTaskView;
import com.campaignops.campaign.CampaignDtos.CampaignDetail;
import com.campaignops.campaign.CampaignDtos.CampaignRequest;
import com.campaignops.campaign.CampaignDtos.CampaignSummary;
import com.campaignops.campaign.CampaignDtos.DashboardSummary;
import com.campaignops.campaign.CampaignDtos.InboxItem;
import com.campaignops.campaign.CampaignSpecifications.CampaignFilter;
import com.campaignops.common.FieldViolation;
import com.campaignops.common.ForbiddenActionException;
import com.campaignops.common.InvalidTransitionException;
import com.campaignops.common.NotFoundException;
import com.campaignops.common.PageResponse;
import com.campaignops.common.ValidationFailedException;
import com.campaignops.form.FormTemplate;
import com.campaignops.form.FormTemplateService;
import com.campaignops.form.FormValidator;
import com.campaignops.user.User;
import com.campaignops.workflow.ApprovalTask;
import com.campaignops.workflow.ApprovalTaskRepository;
import com.campaignops.workflow.ApprovalTasks;
import com.campaignops.workflow.WorkflowPolicy;

@Service
@Transactional(readOnly = true)
public class CampaignService {

    private static final Set<CampaignStatus> ACTIVE = Set.of(
            CampaignStatus.DRAFT, CampaignStatus.SUBMITTED, CampaignStatus.APPROVED,
            CampaignStatus.IN_PROGRESS, CampaignStatus.REJECTED);

    private final CampaignRepository campaigns;
    private final ApprovalTaskRepository tasks;
    private final FormTemplateService templates;
    private final FormValidator formValidator;
    private final WorkflowPolicy policy;
    private final AuditService audit;

    public CampaignService(CampaignRepository campaigns, ApprovalTaskRepository tasks, FormTemplateService templates,
                           FormValidator formValidator, WorkflowPolicy policy, AuditService audit) {
        this.campaigns = campaigns;
        this.tasks = tasks;
        this.templates = templates;
        this.formValidator = formValidator;
        this.policy = policy;
        this.audit = audit;
    }

    public PageResponse<CampaignSummary> search(CampaignFilter filter, Pageable pageable) {
        Page<Campaign> page = campaigns.findAll(CampaignSpecifications.matching(filter), pageable);
        List<Long> ids = page.getContent().stream().map(Campaign::getId).toList();
        Map<Long, List<ApprovalTask>> pending = ids.isEmpty() ? Map.of()
                : tasks.findPendingForCampaigns(ids).stream()
                .collect(Collectors.groupingBy(t -> t.getCampaign().getId()));
        Map<String, FormTemplate> types = templates.byCode();
        return PageResponse.of(page, page.getContent().stream()
                .map(c -> summary(c, types, ApprovalTasks.groups(ApprovalTasks.active(pending.getOrDefault(c.getId(), List.of())))))
                .toList());
    }

    public CampaignDetail detail(Long id, User viewer) {
        return toDetail(campaigns.findWithOwnerById(id).orElseThrow(() -> new NotFoundException("Campaign", id)), viewer);
    }

    public CampaignDetail toDetail(Campaign c, User viewer) {
        List<ApprovalTask> all = tasks.findByCampaignIdOrderByRoundAscStepOrderAscIdAsc(c.getId());
        List<ApprovalTask> round = all.stream().filter(t -> t.getRound() == c.getSubmissionRound()).toList();
        List<ApprovalTask> active = ApprovalTasks.active(round);
        Set<Long> activeIds = active.stream().map(ApprovalTask::getId).collect(Collectors.toSet());
        List<ApprovalTaskView> approvals = all.stream()
                .map(t -> new ApprovalTaskView(t.getId(), t.getRound(), t.getStepOrder(), t.getApproverGroup(),
                        t.getRuleName(), t.getStatus(), t.getDecidedBy(), t.getDecidedAt(), t.getComment(),
                        activeIds.contains(t.getId())))
                .toList();
        return new CampaignDetail(c.getId(), c.getReference(), c.getTitle(), c.getDescription(), c.getTypeCode(),
                typeName(c.getTypeCode()), c.getStatus(), c.getOwner().getUsername(), c.getOwner().getDisplayName(),
                c.getBudget(), c.getRegion(), c.getPriority(), c.getStartDate(), c.getEndDate(), c.getProgress(),
                c.getFormData(), c.getSubmissionRound(), c.getVersion(), c.getCreatedAt(), c.getUpdatedAt(),
                c.getSubmittedAt(), c.getApprovedAt(), c.getCompletedAt(), approvals,
                policy.availableActions(c, viewer, active), policy.canEdit(c, viewer));
    }

    @Transactional
    public Campaign create(CampaignRequest request, User owner) {
        validate(request);
        Campaign campaign = new Campaign(owner);
        apply(campaign, request);
        campaigns.saveAndFlush(campaign);
        campaign.assignReference();
        audit.record(campaign, AuditAction.CREATED, null, CampaignStatus.DRAFT, owner.getUsername(), null,
                Map.of("typeCode", campaign.getTypeCode()));
        return campaign;
    }

    @Transactional
    public Campaign update(Long id, CampaignRequest request, User editor) {
        Campaign campaign = campaigns.findForUpdate(id).orElseThrow(() -> new NotFoundException("Campaign", id));
        if (!campaign.isOwnedBy(editor.getUsername())) {
            throw new ForbiddenActionException("Only the campaign owner can edit it");
        }
        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new InvalidTransitionException("Only DRAFT campaigns can be edited (current: " + campaign.getStatus() + ")");
        }
        if (request.version() != null && request.version() != campaign.getVersion()) {
            throw new ObjectOptimisticLockingFailureException(Campaign.class, id);
        }
        validate(request);
        List<String> changed = changedFields(campaign, request);
        apply(campaign, request);
        if (!changed.isEmpty()) {
            audit.record(campaign, AuditAction.UPDATED, CampaignStatus.DRAFT, CampaignStatus.DRAFT,
                    editor.getUsername(), null, Map.of("changedFields", changed));
        }
        return campaign;
    }

    public List<InboxItem> inbox(User approver) {
        if (approver.getApproverGroups().isEmpty()) {
            return List.of();
        }
        List<ApprovalTask> open = tasks.findOpenForGroups(approver.getApproverGroups());
        Map<Long, List<ApprovalTask>> byCampaign = open.stream()
                .collect(Collectors.groupingBy(t -> t.getCampaign().getId()));
        List<InboxItem> items = new ArrayList<>();
        for (List<ApprovalTask> campaignTasks : byCampaign.values()) {
            Campaign c = campaignTasks.get(0).getCampaign();
            if (c.isOwnedBy(approver.getUsername())) {
                continue;
            }
            List<ApprovalTask> roundTasks = tasks.findByCampaignIdAndRoundOrderByStepOrderAscIdAsc(
                    c.getId(), c.getSubmissionRound());
            ApprovalTasks.active(roundTasks).stream()
                    .filter(t -> approver.isApproverFor(t.getApproverGroup()))
                    .findFirst()
                    .ifPresent(t -> items.add(new InboxItem(t.getId(), c.getId(), c.getReference(), c.getTitle(),
                            c.getTypeCode(), c.getOwner().getDisplayName(), c.getBudget(), c.getRegion(),
                            c.getPriority(), c.getStartDate(), t.getStepOrder(), t.getApproverGroup(),
                            t.getRuleName(), c.getSubmittedAt())));
        }
        items.sort(Comparator.comparing(InboxItem::submittedAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return items;
    }

    public DashboardSummary dashboard(User user) {
        Map<CampaignStatus, Long> byStatus = new EnumMap<>(CampaignStatus.class);
        for (CampaignStatus s : CampaignStatus.values()) {
            byStatus.put(s, 0L);
        }
        campaigns.countByStatus().forEach(sc -> byStatus.put(sc.getStatus(), sc.getTotal()));
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long mine = campaigns.count(CampaignSpecifications.matching(
                new CampaignFilter(List.copyOf(ACTIVE), null, null, user.getUsername(), null)));
        return new DashboardSummary(byStatus, total, inbox(user).size(), mine);
    }

    private void validate(CampaignRequest r) {
        FormTemplate template = templates.get(r.typeCode());
        List<FieldViolation> violations = new ArrayList<>();
        if (!template.isActive()) {
            violations.add(new FieldViolation("typeCode", "Campaign type " + r.typeCode() + " is no longer offered"));
        }
        if (r.startDate() != null && r.endDate() != null && r.endDate().isBefore(r.startDate())) {
            violations.add(new FieldViolation("endDate", "End date must be on or after the start date"));
        }
        violations.addAll(formValidator.validate(template, r.formData(), false));
        if (!violations.isEmpty()) {
            throw new ValidationFailedException("Campaign request is invalid", violations);
        }
    }

    private static void apply(Campaign c, CampaignRequest r) {
        c.updateDetails(r.title().trim(), r.description(), r.typeCode(), r.budget(), r.region(), r.priority(),
                r.startDate(), r.endDate(), r.formData());
    }

    private static List<String> changedFields(Campaign c, CampaignRequest r) {
        List<String> changed = new ArrayList<>();
        diff(changed, "title", c.getTitle(), r.title().trim());
        diff(changed, "description", c.getDescription(), r.description());
        diff(changed, "typeCode", c.getTypeCode(), r.typeCode());
        if (c.getBudget().compareTo(r.budget()) != 0) {
            changed.add("budget");
        }
        diff(changed, "region", c.getRegion(), r.region());
        diff(changed, "priority", c.getPriority(), r.priority());
        diff(changed, "startDate", c.getStartDate(), r.startDate());
        diff(changed, "endDate", c.getEndDate(), r.endDate());
        diff(changed, "formData", c.getFormData(), r.formData() == null ? Map.of() : r.formData());
        return changed;
    }

    private static void diff(List<String> changed, String name, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changed.add(name);
        }
    }

    private String typeName(String code) {
        FormTemplate t = templates.byCode().get(code);
        return t == null ? code : t.getName();
    }

    private static CampaignSummary summary(Campaign c, Map<String, FormTemplate> types, List<String> pendingGroups) {
        FormTemplate t = types.get(c.getTypeCode());
        return new CampaignSummary(c.getId(), c.getReference(), c.getTitle(), c.getTypeCode(),
                t == null ? c.getTypeCode() : t.getName(), c.getStatus(), c.getOwner().getUsername(),
                c.getOwner().getDisplayName(), c.getBudget(), c.getRegion(), c.getPriority(), c.getStartDate(),
                c.getEndDate(), c.getProgress(), pendingGroups, c.getUpdatedAt());
    }
}
