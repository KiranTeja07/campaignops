package com.campaignops.rule;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campaignops.common.NotFoundException;
import com.campaignops.common.ValidationFailedException;
import com.campaignops.form.FormTemplateRepository;
import com.campaignops.rule.ApprovalRuleDtos.ApprovalRuleRequest;

@Service
@Transactional(readOnly = true)
public class ApprovalRuleService {

    private final ApprovalRuleRepository rules;
    private final FormTemplateRepository templates;
    private final ApprovalRouter router;

    public ApprovalRuleService(ApprovalRuleRepository rules, FormTemplateRepository templates, ApprovalRouter router) {
        this.rules = rules;
        this.templates = templates;
        this.router = router;
    }

    public List<ApprovalRule> findAll() {
        return rules.findAllByOrderByStepOrderAscNameAsc();
    }

    public List<RouteStep> preview(RoutingInput input) {
        return router.route(rules.findByActiveTrue(), input);
    }

    @Transactional
    public ApprovalRule create(ApprovalRuleRequest request) {
        ApprovalRule rule = new ApprovalRule(request.name(), request.stepOrder(), request.approverGroup());
        return rules.save(apply(rule, request));
    }

    @Transactional
    public ApprovalRule update(Long id, ApprovalRuleRequest request) {
        return apply(get(id), request);
    }

    @Transactional
    public void delete(Long id) {
        rules.delete(get(id));
    }

    private ApprovalRule get(Long id) {
        return rules.findById(id).orElseThrow(() -> new NotFoundException("Approval rule", id));
    }

    private ApprovalRule apply(ApprovalRule rule, ApprovalRuleRequest r) {
        if (r.minBudget() != null && r.maxBudget() != null && r.minBudget().compareTo(r.maxBudget()) >= 0) {
            throw new ValidationFailedException("maxBudget", "Max budget must be greater than min budget");
        }
        Set<String> types = r.campaignTypes() == null ? Set.of() : r.campaignTypes();
        for (String type : types) {
            if (!templates.existsByCode(type)) {
                throw new ValidationFailedException("campaignTypes", "Unknown campaign type " + type);
            }
        }
        return rule.apply(r.name(), r.description(), r.stepOrder(), r.approverGroup(), types,
                names(r.regions()), names(r.priorities()), r.minBudget(), r.maxBudget(),
                r.active() == null || r.active());
    }

    private static Set<String> names(Set<? extends Enum<?>> values) {
        return values == null ? Set.of() : values.stream().map(Enum::name).collect(Collectors.toSet());
    }
}
