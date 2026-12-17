package com.campaignops.rule;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Pure routing function: which approver groups must sign off on a campaign, and in what order.
 * When several matching rules target the same group, the group is asked once, at the earliest step.
 */
@Component
public class ApprovalRouter {

    private static final Comparator<ApprovalRule> RULE_ORDER = Comparator
            .comparingInt(ApprovalRule::getStepOrder)
            .thenComparing(ApprovalRule::getName);

    public List<RouteStep> route(Collection<ApprovalRule> rules, RoutingInput input) {
        Map<String, RouteStep> byGroup = new LinkedHashMap<>();
        rules.stream()
                .filter(rule -> rule.matches(input))
                .sorted(RULE_ORDER)
                .forEach(rule -> byGroup.putIfAbsent(rule.getApproverGroup(),
                        new RouteStep(rule.getStepOrder(), rule.getApproverGroup(), rule.getName())));
        return byGroup.values().stream()
                .sorted(Comparator.comparingInt(RouteStep::stepOrder).thenComparing(RouteStep::approverGroup))
                .toList();
    }
}
