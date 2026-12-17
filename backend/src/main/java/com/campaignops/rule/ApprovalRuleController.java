package com.campaignops.rule;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.campaignops.rule.ApprovalRuleDtos.ApprovalRuleRequest;
import com.campaignops.rule.ApprovalRuleDtos.ApprovalRuleView;
import com.campaignops.rule.ApprovalRuleDtos.RoutingPreviewRequest;
import com.campaignops.rule.ApprovalRuleDtos.RoutingPreviewResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/approval-rules")
public class ApprovalRuleController {

    private final ApprovalRuleService service;

    public ApprovalRuleController(ApprovalRuleService service) {
        this.service = service;
    }

    @GetMapping
    public List<ApprovalRuleView> list() {
        return service.findAll().stream().map(ApprovalRuleView::of).toList();
    }

    /** Shows which approvers a campaign with these attributes would be routed to, without saving anything. */
    @PostMapping("/preview")
    public RoutingPreviewResponse preview(@Valid @RequestBody RoutingPreviewRequest request) {
        return new RoutingPreviewResponse(service.preview(
                new RoutingInput(request.typeCode(), request.budget(), request.region(), request.priority())));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ApprovalRuleView create(@Valid @RequestBody ApprovalRuleRequest request) {
        return ApprovalRuleView.of(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApprovalRuleView update(@PathVariable Long id, @Valid @RequestBody ApprovalRuleRequest request) {
        return ApprovalRuleView.of(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
