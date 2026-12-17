package com.campaignops.campaign;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campaignops.audit.AuditService;
import com.campaignops.audit.AuditService.AuditEntryView;
import com.campaignops.campaign.CampaignDtos.CampaignDetail;
import com.campaignops.campaign.CampaignDtos.CampaignRequest;
import com.campaignops.campaign.CampaignDtos.CampaignSummary;
import com.campaignops.campaign.CampaignDtos.DashboardSummary;
import com.campaignops.campaign.CampaignDtos.InboxItem;
import com.campaignops.campaign.CampaignDtos.TransitionRequest;
import com.campaignops.campaign.CampaignSpecifications.CampaignFilter;
import com.campaignops.common.NotFoundException;
import com.campaignops.common.PageResponse;
import com.campaignops.security.CurrentUser;
import com.campaignops.user.User;
import com.campaignops.workflow.WorkflowService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
public class CampaignController {

    private static final List<String> SORTABLE = List.of(
            "updatedAt", "createdAt", "title", "reference", "status", "budget", "startDate", "endDate", "priority");

    private final CampaignService campaigns;
    private final WorkflowService workflow;
    private final AuditService audit;
    private final CampaignRepository repository;
    private final CurrentUser currentUser;

    public CampaignController(CampaignService campaigns, WorkflowService workflow, AuditService audit,
                              CampaignRepository repository, CurrentUser currentUser) {
        this.campaigns = campaigns;
        this.workflow = workflow;
        this.audit = audit;
        this.repository = repository;
        this.currentUser = currentUser;
    }

    @GetMapping("/campaigns")
    public PageResponse<CampaignSummary> search(
            @RequestParam(required = false) List<CampaignStatus> status,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Region region,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "updatedAt") String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        String sortField = SORTABLE.contains(sort) ? sort : "updatedAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(dir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField).and(Sort.by(Sort.Direction.DESC, "id")));
        return campaigns.search(new CampaignFilter(status, type, region, owner, q), pageable);
    }

    @GetMapping("/campaigns/{id}")
    public CampaignDetail get(@PathVariable Long id) {
        return campaigns.detail(id, currentUser.get());
    }

    @PostMapping("/campaigns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('REQUESTER','ADMIN')")
    public CampaignDetail create(@Valid @RequestBody CampaignRequest request) {
        User user = currentUser.get();
        Campaign created = campaigns.create(request, user);
        return campaigns.detail(created.getId(), user);
    }

    @PutMapping("/campaigns/{id}")
    public CampaignDetail update(@PathVariable Long id, @Valid @RequestBody CampaignRequest request) {
        User user = currentUser.get();
        campaigns.update(id, request, user);
        return campaigns.detail(id, user);
    }

    @PostMapping("/campaigns/{id}/transitions")
    public CampaignDetail transition(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
        User user = currentUser.get();
        workflow.transition(id, request.action(), request.comment(), request.progress(), user);
        return campaigns.detail(id, user);
    }

    @GetMapping("/campaigns/{id}/audit")
    public List<AuditEntryView> auditTrail(@PathVariable Long id) {
        if (!repository.existsById(id)) {
            throw new NotFoundException("Campaign", id);
        }
        return audit.history(id);
    }

    @GetMapping("/approvals/inbox")
    public List<InboxItem> inbox() {
        return campaigns.inbox(currentUser.get());
    }

    @GetMapping("/dashboard/summary")
    public DashboardSummary dashboard() {
        return campaigns.dashboard(currentUser.get());
    }
}
